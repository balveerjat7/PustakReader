package com.pustak.reader.data.book

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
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
    val errorMessage: String? = null,
    val urls: List<String> = emptyList(),
    val expectedSha256: String? = null,
    val speedBytesPerSec: Long = 0L,
    val attempt: Int = 0
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null

    /** Tasks retained in the queue (including paused). Used for duplicate guard & clear-finished. */
    val isActive: Boolean
        get() = status == DownloadStatus.QUEUED ||
            status == DownloadStatus.DOWNLOADING ||
            status == DownloadStatus.IMPORTING ||
            status == DownloadStatus.PAUSED

    /** Actually consuming resources right now (for spinners / notification ongoing). */
    val isRunning: Boolean
        get() = status == DownloadStatus.QUEUED ||
            status == DownloadStatus.DOWNLOADING ||
            status == DownloadStatus.IMPORTING
}

/**
 * Resilient in-app download manager inspired by OpenlibExtended's download engine:
 *  - concurrent queue (max 2) with duplicate-task guard
 *  - pause / resume with HTTP Range + `.part` partial file continuation
 *  - transient-error retry with backoff on the same mirror, then mirror/fallback failover
 *  - optional SHA-256 checksum + ZIP/PDF integrity verification before import
 *  - live byte progress + speed, foreground-style progress notifications with actions
 *  - JSON state persistence: interrupted downloads are restored as PAUSED after app restart
 *
 * All sources are expected to be legal catalogs the app already supports
 * (Project Gutenberg / Standard Ebooks / Internet Archive public-domain / user OPDS servers).
 */
object BookDownloadManager {

    private const val MAX_CONCURRENT_DOWNLOADS = 2
    private const val MAX_FILE_BYTES = 300L * 1024L * 1024L
    private const val MAX_RETRIES_PER_URL = 3
    private const val NOTIFICATION_CHANNEL_ID = "book_downloads"
    private const val NOTIFICATION_CHANNEL_NAME = "Book downloads"
    private const val STATE_FILE_NAME = "downloads_state.json"
    private const val NOTIF_ID_BASE = 41_000

    const val ACTION_PAUSE = "com.pustak.reader.download.PAUSE"
    const val ACTION_RESUME = "com.pustak.reader.download.RESUME"
    const val ACTION_CANCEL = "com.pustak.reader.download.CANCEL"
    const val EXTRA_TASK_ID = "task_id"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pauseRequested = ConcurrentHashMap.newKeySet<String>()
    private val speedState = ConcurrentHashMap<String, LongArray>() // [lastMs, lastBytes]

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    @Volatile private var appContext: Context? = null
    @Volatile private var bookImporter: BookImporter? = null
    private var persistJob: Job? = null

    /** Called once from PustakApplication. Restores the persisted queue. */
    fun init(context: Context, importer: BookImporter) {
        appContext = context.applicationContext
        bookImporter = importer
        createNotificationChannel()
        restoreState()
    }

    fun enqueue(
        context: Context,
        option: DownloadSourceOption,
        bookImporter: BookImporter
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        this.bookImporter = bookImporter

        val existing = _tasks.value.firstOrNull { it.id == option.id }
        if (existing?.isRunning == true) return
        // Tapping Download/Get on a paused item continues the partial file.
        if (existing?.status == DownloadStatus.PAUSED) {
            resume(ctx, option.id)
            return
        }

        val allUrls = (listOf(option.downloadUrl) + option.fallbackUrls)
            .map { it.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://") }
            .distinct()

        val newTask = DownloadTask(
            id = option.id,
            title = option.title,
            author = option.author,
            sourceLabel = option.sourceLabel,
            formatLabel = option.formatLabel.uppercase(),
            url = allUrls.first(),
            urls = allUrls,
            expectedSha256 = option.expectedSha256,
            status = DownloadStatus.QUEUED
        )

        _tasks.update { list -> listOf(newTask) + list.filterNot { it.id == option.id } }
        schedulePersist()
        startTask(newTask)
    }

    fun pause(taskId: String) {
        pauseRequested.add(taskId)
        activeJobs[taskId]?.cancel()
        updateTask(taskId) {
            it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, errorMessage = "Paused — resume to continue")
        }
        _tasks.value.firstOrNull { it.id == taskId }?.let { notifyPaused(it) }
        schedulePersist()
    }

    fun resume(context: Context, taskId: String) {
        val ctx = context.applicationContext
        appContext = ctx
        if (bookImporter == null) {
            bookImporter = (ctx as? com.pustak.reader.PustakApplication)?.bookImporter
        }
        val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (task.isRunning) return
        pauseRequested.remove(taskId)
        val resumed = task.copy(
            status = DownloadStatus.QUEUED,
            errorMessage = null,
            speedBytesPerSec = 0L,
            urls = task.urls.ifEmpty { listOf(task.url) }
        )
        updateTask(taskId) { resumed }
        schedulePersist()
        startTask(resumed)
    }

    /** Retry after failure/cancellation — keeps the `.part` file so Range can continue it. */
    fun retry(context: Context, taskId: String, bookImporter: BookImporter) {
        this.bookImporter = bookImporter
        resume(context, taskId)
    }

    fun cancel(taskId: String) {
        pauseRequested.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        val task = _tasks.value.firstOrNull { it.id == taskId }
        val ctx = appContext
        if (task != null && ctx != null) {
            runCatching { taskFiles(ctx, task).part.delete() }
            cancelNotification(taskId)
        }
        updateTask(taskId) {
            it.copy(status = DownloadStatus.CANCELED, speedBytesPerSec = 0L, errorMessage = "Canceled")
        }
        schedulePersist()
    }

    fun clearFinished() {
        _tasks.value.filterNot { it.isActive }.forEach { cancelNotification(it.id) }
        _tasks.update { list -> list.filter { it.isActive } }
        schedulePersist()
    }

    private fun startTask(task: DownloadTask) {
        val ctx = appContext ?: return
        val imp = bookImporter ?: return
        activeJobs[task.id]?.cancel()
        val job = scope.launch {
            semaphore.withPermit {
                runDownload(ctx, task, imp)
            }
        }
        activeJobs[task.id] = job
    }

    private data class TaskFiles(val dest: File, val part: File)

    private fun taskFiles(context: Context, task: DownloadTask): TaskFiles {
        val ext = if (task.formatLabel.equals("PDF", ignoreCase = true)) "pdf" else "epub"
        val safeName = task.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40).ifBlank { "book" }
        val outDir = File(context.cacheDir, "downloads").apply { mkdirs() }
        val dest = File(outDir, "${task.id}_$safeName.$ext")
        val part = File(outDir, "${dest.name}.part")
        return TaskFiles(dest, part)
    }

    private suspend fun runDownload(
        context: Context,
        initialTask: DownloadTask,
        bookImporter: BookImporter
    ) {
        val taskId = initialTask.id
        val files = taskFiles(context, initialTask)
        val (destFile, partFile) = files
        val ext = if (initialTask.formatLabel.equals("PDF", ignoreCase = true)) "pdf" else "epub"

        updateTask(taskId) {
            it.copy(
                status = DownloadStatus.DOWNLOADING,
                totalBytes = if (it.totalBytes > 0) it.totalBytes else -1L,
                errorMessage = null,
                attempt = it.attempt + 1
            )
        }

        try {
            val urls = _tasks.value.firstOrNull { it.id == taskId }?.urls
                ?.takeIf { list -> list.isNotEmpty() }
                ?: initialTask.urls.ifEmpty { listOf(initialTask.url) }

            downloadWithFailover(urls, partFile) { absBytes, totalAbs ->
                val now = System.currentTimeMillis()
                val state = speedState.getOrPut(taskId) { longArrayOf(now, absBytes) }
                var speed = 0L
                val dt = now - state[0]
                if (dt >= 400L) {
                    val db = absBytes - state[1]
                    speed = if (dt > 0) (db * 1000L) / dt else 0L
                    state[0] = now
                    state[1] = absBytes
                }
                updateTask(taskId) {
                    it.copy(
                        downloadedBytes = absBytes,
                        totalBytes = totalAbs,
                        speedBytesPerSec = if (speed > 0) speed else it.speedBytesPerSec
                    )
                }
                val current = _tasks.value.firstOrNull { t -> t.id == taskId }
                if (current != null) notifyProgress(current)
            }

            // Optional checksum verification before treating the file as good.
            val expectedHash = _tasks.value.firstOrNull { it.id == taskId }?.expectedSha256
            if (!expectedHash.isNullOrBlank()) {
                val actual = sha256(partFile)
                if (!actual.equals(expectedHash.trim(), ignoreCase = true)) {
                    partFile.delete()
                    throw IllegalStateException("Checksum verification failed — file may be corrupt.")
                }
            }

            if (!isValidBookFile(partFile, ext)) {
                partFile.delete()
                throw IllegalStateException("Downloaded file is invalid or incomplete ($ext).")
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }

            updateTask(taskId) { it.copy(status = DownloadStatus.IMPORTING, speedBytesPerSec = 0L) }

            val taskSnapshot = _tasks.value.firstOrNull { it.id == taskId }
            when (
                val outcome = bookImporter.importFromUri(
                    uri = Uri.fromFile(destFile),
                    fallbackTitle = taskSnapshot?.title,
                    fallbackAuthor = taskSnapshot?.author
                )
            ) {
                is ImportOutcome.Added -> finishSuccess(taskId, outcome.book.id, false)
                is ImportOutcome.Duplicate -> finishSuccess(taskId, outcome.existing.id, true)
                is ImportOutcome.Failed -> {
                    updateTask(taskId) { it.copy(status = DownloadStatus.FAILED, errorMessage = outcome.error) }
                    notifyFailed(_tasks.value.firstOrNull { it.id == taskId })
                }
            }
        } catch (ce: CancellationException) {
            if (pauseRequested.remove(taskId)) {
                updateTask(taskId) {
                    it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, errorMessage = "Paused — resume to continue")
                }
                _tasks.value.firstOrNull { it.id == taskId }?.let { notifyPaused(it) }
                schedulePersist()
            } else {
                runCatching { partFile.delete() }
                updateTask(taskId) {
                    it.copy(status = DownloadStatus.CANCELED, speedBytesPerSec = 0L, errorMessage = "Canceled")
                }
                cancelNotification(taskId)
                schedulePersist()
            }
            throw ce
        } catch (e: Exception) {
            // Keep the `.part` file: Retry/Resume continues from the bytes already fetched.
            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    speedBytesPerSec = 0L,
                    errorMessage = e.message ?: "Download failed"
                )
            }
            notifyFailed(_tasks.value.firstOrNull { it.id == taskId })
            schedulePersist()
        } finally {
            activeJobs.remove(taskId)
            speedState.remove(taskId)
        }
    }

    private fun finishSuccess(taskId: String, bookId: Long, duplicate: Boolean) {
        updateTask(taskId) {
            it.copy(
                status = DownloadStatus.COMPLETED,
                importedBookId = bookId,
                alreadyInLibrary = duplicate,
                downloadedBytes = it.totalBytes.takeIf { t -> t > 0 } ?: it.downloadedBytes,
                speedBytesPerSec = 0L,
                errorMessage = null
            )
        }
        _tasks.value.firstOrNull { it.id == taskId }?.let { notifyCompleted(it) }
        schedulePersist()
    }

    // -------------------------------------------------------------------------
    // Download transport: mirror failover + per-URL retry/backoff + Range resume
    // -------------------------------------------------------------------------

    private class RetryableHttpException(val code: Int) : Exception("HTTP $code")

    private suspend fun downloadWithFailover(
        urls: List<String>,
        partFile: File,
        onProgress: (absBytes: Long, totalAbs: Long) -> Unit
    ) {
        var lastError: Exception? = null
        val candidates = urls.filter { it.isNotBlank() }.distinct()
        if (candidates.isEmpty()) throw IllegalStateException("No download source available")

        for (url in candidates) {
            var attempt = 0
            while (attempt < MAX_RETRIES_PER_URL) {
                attempt++
                try {
                    downloadOnce(url, partFile, onProgress)
                    return
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e
                    val retryable = e is RetryableHttpException ||
                        e is SocketTimeoutException ||
                        e is java.net.ConnectException ||
                        e is java.io.IOException
                    if (retryable && attempt < MAX_RETRIES_PER_URL) {
                        delay(1_200L * attempt) // 1.2s, 2.4s backoff
                        continue
                    }
                    break // non-retryable or retries exhausted -> next mirror
                }
            }
        }
        throw lastError ?: IllegalStateException("All download sources failed")
    }

    /** Blocking single-URL fetch. Appends with Range when a `.part` file already exists. */
    private fun downloadOnce(
        startUrl: String,
        partFile: File,
        onProgress: (absBytes: Long, totalAbs: Long) -> Unit
    ) {
        var currentUrl = startUrl
        repeat(6) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Refusing insecure non-HTTPS URL")
            }
            val resumeFrom = if (partFile.exists()) partFile.length() else 0L
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "*/*")
                setRequestProperty("User-Agent", "PustakReader-Android/1.16")
                if (resumeFrom > 0L) setRequestProperty("Range", "bytes=$resumeFrom-")
            }

            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location header")
                val next = URL(parsed, loc)
                if (!next.protocol.equals("https", ignoreCase = true)) {
                    throw IllegalStateException("Refusing insecure redirect to ${next.protocol}")
                }
                currentUrl = next.toString()
                return@repeat
            }

            try {
                when (code) {
                    416 -> return // Range not satisfiable => existing part is complete; validation follows
                    in 500..599, 429 -> throw RetryableHttpException(code)
                    !in 200..299 -> throw IllegalStateException("Download failed (HTTP $code)")
                }

                val append = code == 206 && resumeFrom > 0L
                val baseBytes = if (append) resumeFrom else 0L
                if (!append && partFile.exists()) partFile.delete()

                val contentLength = conn.contentLengthLong // length of THIS response body
                val totalAbs = when {
                    append && contentLength > 0 -> baseBytes + contentLength
                    contentLength > 0 -> contentLength
                    else -> -1L
                }
                if (totalAbs > MAX_FILE_BYTES) {
                    throw IllegalStateException("File exceeds 300 MB safety limit")
                }

                conn.inputStream.use { input ->
                    java.io.FileOutputStream(partFile, append).use { output ->
                        val buf = ByteArray(32 * 1024)
                        var sessionRead = 0L
                        var lastEmitMs = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            sessionRead += read
                            val abs = baseBytes + sessionRead
                            if (abs > MAX_FILE_BYTES) {
                                throw IllegalStateException("Download exceeded 300 MB safety limit")
                            }
                            output.write(buf, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 200L) {
                                lastEmitMs = now
                                onProgress(abs, totalAbs)
                            }
                        }
                        onProgress(baseBytes + sessionRead, totalAbs.takeIf { it > 0 } ?: (baseBytes + sessionRead))
                    }
                }
                return
            } finally {
                conn.disconnect()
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
            runCatching { ZipFile(file).use { it.size() > 0 } }.getOrDefault(false)
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    internal fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            else -> "${"%.1f".format(bytes / (1024f * 1024f))} MB"
        }
    }

    internal fun formatSpeed(bytesPerSec: Long): String =
        if (bytesPerSec <= 0L) "" else "${formatBytes(bytesPerSec)}/s"

    // -------------------------------------------------------------------------
    // State persistence (survives process death; running tasks become PAUSED)
    // -------------------------------------------------------------------------

    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(800L)
            writeState()
        }
    }

    private fun stateFile(): File? = appContext?.let { File(it.filesDir, STATE_FILE_NAME) }

    private fun writeState() {
        val file = stateFile() ?: return
        runCatching {
            val arr = JSONArray()
            _tasks.value
                .filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.IMPORTING || it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
                .takeLast(40)
                .forEach { t ->
                    arr.put(
                        org.json.JSONObject()
                            .put("id", t.id)
                            .put("title", t.title)
                            .put("author", t.author)
                            .put("sourceLabel", t.sourceLabel)
                            .put("formatLabel", t.formatLabel)
                            .put("url", t.url)
                            .put("urls", JSONArray(t.urls.ifEmpty { listOf(t.url) }))
                            .put("expectedSha256", t.expectedSha256 ?: JSONObject.NULL)
                            .put("downloadedBytes", t.downloadedBytes)
                            .put("totalBytes", t.totalBytes)
                            .put("status", t.status.name)
                            .put("error", t.errorMessage ?: JSONObject.NULL)
                            .put("importedBookId", t.importedBookId ?: JSONObject.NULL)
                            .put("alreadyInLibrary", t.alreadyInLibrary)
                    )
                }
            file.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    private fun restoreState() {
        val file = stateFile() ?: return
        if (!file.exists()) return
        runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val restored = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rawStatus = runCatching { DownloadStatus.valueOf(o.optString("status")) }.getOrNull()
                        ?: DownloadStatus.FAILED
                    val urlsArr = o.optJSONArray("urls")
                    val urls = if (urlsArr != null) buildList {
                        for (j in 0 until urlsArr.length()) urlsArr.optString(j).takeIf { it.isNotBlank() }?.let { add(it) }
                    } else listOf(o.optString("url"))
                    val interrupted = rawStatus == DownloadStatus.QUEUED ||
                        rawStatus == DownloadStatus.DOWNLOADING ||
                        rawStatus == DownloadStatus.IMPORTING
                    add(
                        DownloadTask(
                            id = o.getString("id"),
                            title = o.optString("title"),
                            author = o.optString("author"),
                            sourceLabel = o.optString("sourceLabel"),
                            formatLabel = o.optString("formatLabel", "EPUB"),
                            url = o.optString("url"),
                            status = if (interrupted) DownloadStatus.PAUSED else rawStatus,
                            downloadedBytes = o.optLong("downloadedBytes"),
                            totalBytes = o.optLong("totalBytes", -1L),
                            importedBookId = o.optLong("importedBookId").takeIf { it > 0L },
                            alreadyInLibrary = o.optBoolean("alreadyInLibrary"),
                            errorMessage = if (interrupted) "Interrupted — tap Resume to continue" else o.optString("error").ifBlank { null },
                            urls = urls,
                            expectedSha256 = if (o.isNull("expectedSha256")) null else o.optString("expectedSha256").ifBlank { null }
                        )
                    )
                }
            }
            if (restored.isNotEmpty()) _tasks.value = restored
        }
    }

    private fun updateTask(id: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    // -------------------------------------------------------------------------
    // Notifications with Pause / Resume / Cancel actions
    // -------------------------------------------------------------------------

    private fun notifId(taskId: String): Int = NOTIF_ID_BASE + (taskId.hashCode() and 0x0FFF_FFFF)

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ctx = appContext ?: return
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                NOTIFICATION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows book download progress and controls"
                setShowBadge(false)
            }
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun baseNotificationBuilder(task: DownloadTask): NotificationCompat.Builder {
        val ctx = appContext!!
        val openIntent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = openIntent?.let {
            PendingIntent.getActivity(ctx, notifId(task.id), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return NotificationCompat.Builder(ctx, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.title.take(60))
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPi)
    }

    private fun actionPendingIntent(taskId: String, action: String): PendingIntent? {
        val ctx = appContext ?: return null
        val intent = Intent(ctx, DownloadActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_TASK_ID, taskId)
        return PendingIntent.getBroadcast(
            ctx,
            ("$action:$taskId").hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun notifyProgress(task: DownloadTask) {
        val ctx = appContext ?: return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val last = notifThrottle[task.id] ?: 0L
        val terminal = task.status == DownloadStatus.COMPLETED ||
            task.status == DownloadStatus.FAILED ||
            task.status == DownloadStatus.PAUSED ||
            task.status == DownloadStatus.IMPORTING
        if (!terminal && now - last < 600L) return
        notifThrottle[task.id] = now

        val percent = task.progressFraction?.let { (it * 100).toInt() } ?: 0
        val speed = formatSpeed(task.speedBytesPerSec)
        val text = buildString {
            append(
                when (task.status) {
                    DownloadStatus.IMPORTING -> "Importing into library…"
                    DownloadStatus.QUEUED -> "Queued…"
                    DownloadStatus.PAUSED -> "Paused"
                    else -> "${formatBytes(task.downloadedBytes)}" +
                        (if (task.totalBytes > 0) " / ${formatBytes(task.totalBytes)}" else "") +
                        (if (speed.isNotBlank()) " · $speed" else "")
                }
            )
        }

        val builder = baseNotificationBuilder(task)
            .setContentText(text)
            .setOngoing(task.isRunning)
            .setProgress(if (task.totalBytes > 0) 100 else 0, percent, task.totalBytes <= 0 && task.status == DownloadStatus.DOWNLOADING)

        if (task.isRunning) {
            actionPendingIntent(task.id, ACTION_PAUSE)?.let { builder.addAction(0, "Pause", it) }
            actionPendingIntent(task.id, ACTION_CANCEL)?.let { builder.addAction(0, "Cancel", it) }
        } else if (task.status == DownloadStatus.PAUSED) {
            actionPendingIntent(task.id, ACTION_RESUME)?.let { builder.addAction(0, "Resume", it) }
            actionPendingIntent(task.id, ACTION_CANCEL)?.let { builder.addAction(0, "Cancel", it) }
        } else if (task.status == DownloadStatus.FAILED) {
            actionPendingIntent(task.id, ACTION_RESUME)?.let { builder.addAction(0, "Retry", it) }
        }

        runCatching { nm.notify(notifId(task.id), builder.build()) }
    }

    private fun notifyPaused(task: DownloadTask) = notifyProgress(task)

    private fun notifyFailed(task: DownloadTask?) {
        if (task == null) return
        val ctx = appContext ?: return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val builder = baseNotificationBuilder(task)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentText(task.errorMessage ?: "Download failed")
            .setOngoing(false)
            .setAutoCancel(true)
        actionPendingIntent(task.id, ACTION_RESUME)?.let { builder.addAction(0, "Retry", it) }
        runCatching { nm.notify(notifId(task.id), builder.build()) }
    }

    private fun notifyCompleted(task: DownloadTask) {
        val ctx = appContext ?: return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val builder = baseNotificationBuilder(task)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentText(if (task.alreadyInLibrary) "Already in your library" else "Added to your library")
            .setOngoing(false)
            .setAutoCancel(true)
        runCatching { nm.notify(notifId(task.id), builder.build()) }
    }

    private fun cancelNotification(taskId: String) {
        val ctx = appContext ?: return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(notifId(taskId)) }
        notifThrottle.remove(taskId)
    }

    private val notifThrottle = ConcurrentHashMap<String, Long>()
}

/** Handles Pause / Resume / Cancel actions from download notifications. */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(BookDownloadManager.EXTRA_TASK_ID) ?: return
        when (intent.action) {
            BookDownloadManager.ACTION_PAUSE -> BookDownloadManager.pause(taskId)
            BookDownloadManager.ACTION_RESUME -> BookDownloadManager.resume(context, taskId)
            BookDownloadManager.ACTION_CANCEL -> BookDownloadManager.cancel(taskId)
        }
    }
}
