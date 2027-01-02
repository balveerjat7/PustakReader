package com.pustak.reader.data.book

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    IMPORTING,
    COMPLETED,
    FAILED,
    CANCELED
}

data class DownloadTask(
    val id: String,
    val title: String,
    val author: String,
    val sourceLabel: String,
    val formatLabel: String, // "EPUB" or "PDF"
    val url: String,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val importedBookId: Long? = null,
    val alreadyInLibrary: Boolean = false,
    val errorMessage: String? = null
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null

    val isActive: Boolean
        get() = status == DownloadStatus.QUEUED || status == DownloadStatus.DOWNLOADING || status == DownloadStatus.IMPORTING
}

/**
 * Resilient in-app download manager with live byte progress, concurrent queue (max 2),
 * HTTPS + redirect validation, 50 MB safety cap, `.part` atomic writes, file integrity
 * checks (ZIP for EPUB, `%PDF` header for PDF), Cancel/Retry, and automatic Room import.
 */
object BookDownloadManager {

    private const val MAX_CONCURRENT_DOWNLOADS = 2
    private const val MAX_FILE_BYTES = 50L * 1024L * 1024L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    fun enqueue(
        context: Context,
        option: DownloadSourceOption,
        bookImporter: BookImporter
    ) {
        val existing = _tasks.value.firstOrNull { it.id == option.id }
        if (existing != null && existing.isActive) return

        val newTask = DownloadTask(
            id = option.id,
            title = option.title,
            author = option.author,
            sourceLabel = option.sourceLabel,
            formatLabel = option.formatLabel.uppercase(),
            url = option.downloadUrl.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://"),
            status = DownloadStatus.QUEUED
        )

        _tasks.update { list ->
            listOf(newTask) + list.filterNot { it.id == option.id }
        }

        val appContext = context.applicationContext
        val job = scope.launch {
            semaphore.withPermit {
                runDownload(appContext, newTask, bookImporter)
            }
        }
        activeJobs[option.id] = job
    }

    fun cancel(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        updateTask(taskId) {
            it.copy(status = DownloadStatus.CANCELED, errorMessage = "Canceled")
        }
    }

    fun retry(context: Context, taskId: String, bookImporter: BookImporter) {
        val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        enqueue(
            context = context,
            option = DownloadSourceOption(
                id = task.id,
                title = task.title,
                author = task.author,
                sourceLabel = task.sourceLabel,
                formatLabel = task.formatLabel,
                downloadUrl = task.url
            ),
            bookImporter = bookImporter
        )
    }

    fun clearFinished() {
        _tasks.update { list -> list.filter { it.isActive } }
    }

    private suspend fun runDownload(
        context: Context,
        task: DownloadTask,
        bookImporter: BookImporter
    ) {
        val ext = if (task.formatLabel.equals("PDF", ignoreCase = true)) "pdf" else "epub"
        val safeName = task.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40).ifBlank { "book" }
        val outDir = File(context.cacheDir, "downloads").apply { mkdirs() }
        val destFile = File(outDir, "${task.id}_$safeName.$ext")
        val partFile = File(outDir, "${destFile.name}.part")

        updateTask(task.id) {
            it.copy(status = DownloadStatus.DOWNLOADING, downloadedBytes = 0L, totalBytes = -1L, errorMessage = null)
        }

        try {
            downloadWithRedirects(task.url, partFile) { bytesRead, total ->
                updateTask(task.id) {
                    it.copy(downloadedBytes = bytesRead, totalBytes = total)
                }
            }

            if (!isValidBookFile(partFile, ext)) {
                throw IllegalStateException("Downloaded file is invalid or incomplete ($ext).")
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }

            updateTask(task.id) { it.copy(status = DownloadStatus.IMPORTING) }

            when (val outcome = bookImporter.importFromUri(Uri.fromFile(destFile))) {
                is ImportOutcome.Added -> {
                    updateTask(task.id) {
                        it.copy(
                            status = DownloadStatus.COMPLETED,
                            importedBookId = outcome.book.id,
                            alreadyInLibrary = false
                        )
                    }
                }
                is ImportOutcome.Duplicate -> {
                    updateTask(task.id) {
                        it.copy(
                            status = DownloadStatus.COMPLETED,
                            importedBookId = outcome.existing.id,
                            alreadyInLibrary = true
                        )
                    }
                }
                is ImportOutcome.Failed -> {
                    updateTask(task.id) {
                        it.copy(status = DownloadStatus.FAILED, errorMessage = outcome.error)
                    }
                }
            }
        } catch (_: CancellationException) {
            partFile.delete()
            updateTask(task.id) {
                it.copy(status = DownloadStatus.CANCELED, errorMessage = "Canceled")
            }
        } catch (e: Exception) {
            partFile.delete()
            updateTask(task.id) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = e.message ?: "Download failed"
                )
            }
        } finally {
            activeJobs.remove(task.id)
        }
    }

    private fun downloadWithRedirects(
        startUrl: String,
        targetPartFile: File,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ) {
        var currentUrl = startUrl
        repeat(6) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Refusing insecure non-HTTPS URL")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "*/*")
                setRequestProperty("User-Agent", "PustakReader-Android/1.12")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location header")
                val nextUrl = URL(parsed, loc)
                if (!nextUrl.protocol.equals("https", ignoreCase = true)) {
                    throw IllegalStateException("Refusing insecure redirect to ${nextUrl.protocol}")
                }
                currentUrl = nextUrl.toString()
            } else {
                try {
                    if (code !in 200..299) {
                        throw IllegalStateException("Download failed (HTTP $code)")
                    }
                    val total = conn.contentLengthLong
                    if (total > MAX_FILE_BYTES) {
                        throw IllegalStateException("File exceeds 50 MB safety limit")
                    }
                    conn.inputStream.use { input ->
                        targetPartFile.outputStream().use { output ->
                            val buf = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastEmitMs = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                downloaded += read
                                if (downloaded > MAX_FILE_BYTES) {
                                    throw IllegalStateException("Download exceeded 50 MB safety limit")
                                }
                                output.write(buf, 0, read)
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 120L) {
                                    lastEmitMs = now
                                    onProgress(downloaded, total)
                                }
                            }
                            onProgress(downloaded, total.takeIf { it > 0 } ?: downloaded)
                        }
                    }
                    return
                } finally {
                    conn.disconnect()
                }
            }
        }
        throw IllegalStateException("Too many redirects while downloading book")
    }

    internal fun isValidBookFile(file: File, ext: String): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        return if (ext.equals("pdf", ignoreCase = true)) {
            runCatching {
                file.inputStream().use { input ->
                    val header = ByteArray(5)
                    val read = input.read(header)
                    read == 5 && String(header, Charsets.US_ASCII) == "%PDF-"
                }
            }.getOrDefault(false)
        } else {
            runCatching {
                ZipFile(file).use { it.size() > 0 }
            }.getOrDefault(false)
        }
    }

    internal fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            else -> "${"%.1f".format(bytes / (1024f * 1024f))} MB"
        }
    }

    private fun updateTask(id: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
    }
}
