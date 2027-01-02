package com.pustak.reader.data.book

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.pustak.reader.data.local.BookDao
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.local.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

data class ScannedBookCandidate(
    val uri: Uri,
    val displayName: String,
    val format: String,
    val sizeBytes: Long
)

sealed class ImportOutcome {
    data class Added(val book: BookEntity) : ImportOutcome()
    data class Duplicate(val existing: BookEntity, val fileName: String) : ImportOutcome()
    data class Failed(val fileName: String, val error: String) : ImportOutcome()
}

data class BulkImportSummary(
    val added: Int = 0,
    val duplicates: Int = 0,
    val failed: Int = 0
)

class BookImporter(
    private val context: Context,
    private val bookDao: BookDao
) {
    private val booksDir: File
        get() = File(context.filesDir, "books").apply { if (!exists()) mkdirs() }

    private val coversDir: File
        get() = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }

    suspend fun ensureSampleBook(): Unit = withContext(Dispatchers.IO) {
        if (bookDao.getBookCount() == 0) {
            val sampleFile = File(booksDir, "lanterns_of_curiosity.epub")
            SampleBookGenerator.createSampleEpub(sampleFile)
            val meta = EpubParser.parseMetadata(sampleFile, coversDir)
            bookDao.insertBook(
                BookEntity(
                    title = meta.title,
                    author = meta.author,
                    format = BookFormat.EPUB.name,
                    filePath = sampleFile.absolutePath,
                    coverPath = meta.coverPath,
                    totalUnits = meta.chapters.size.coerceAtLeast(1),
                    fileSizeBytes = sampleFile.length(),
                    fileHash = computeSha256(sampleFile)
                )
            )
        }
    }

    /**
     * Generates cover thumbnails for previously imported PDFs that were saved without a coverPath.
     */
    suspend fun backfillMissingPdfCovers(books: List<BookEntity>): Unit = withContext(Dispatchers.IO) {
        books.filter {
            it.format.equals(BookFormat.PDF.name, ignoreCase = true) &&
                (it.coverPath.isNullOrBlank() || !File(it.coverPath).exists())
        }.forEach { book ->
            val pdfFile = File(book.filePath)
            if (pdfFile.exists()) {
                val (pageCount, coverPath) = renderPdfCoverAndCount(pdfFile)
                if (coverPath != null) {
                    bookDao.updateCoverPath(
                        bookId = book.id,
                        coverPath = coverPath,
                        totalUnits = pageCount
                    )
                }
            }
        }
    }

    /**
     * Recursively scans a SAF folder URI for EPUB and PDF files.
     */
    suspend fun scanFolderForBooks(treeUri: Uri): List<ScannedBookCandidate> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val found = mutableListOf<ScannedBookCandidate>()

        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > 5 || found.size >= 300) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            children.forEach { doc ->
                if (doc.isDirectory) {
                    walk(doc, depth + 1)
                } else if (doc.isFile) {
                    val name = doc.name ?: return@forEach
                    val lower = name.lowercase()
                    val format = when {
                        lower.endsWith(".epub") -> BookFormat.EPUB.name
                        lower.endsWith(".pdf") -> BookFormat.PDF.name
                        else -> null
                    }
                    if (format != null) {
                        found.add(
                            ScannedBookCandidate(
                                uri = doc.uri,
                                displayName = name,
                                format = format,
                                sizeBytes = doc.length()
                            )
                        )
                    }
                }
            }
        }

        walk(root, 0)
        found.sortedBy { it.displayName.lowercase() }
    }

    /**
     * Imports a single EPUB/PDF URI with SHA-256 duplicate detection.
     */
    suspend fun importFromUri(
        uri: Uri,
        allowDuplicate: Boolean = false,
        fallbackTitle: String? = null,
        fallbackAuthor: String? = null
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "imported_book_${System.currentTimeMillis()}"
        var destFile: File? = null
        try {
            val mimeType = runCatching { context.contentResolver.getType(uri).orEmpty().lowercase() }.getOrDefault("")
            val lowerName = displayName.lowercase()
            val lowerPath = uri.lastPathSegment.orEmpty().lowercase()
            val isPdf = mimeType.contains("pdf") || lowerName.endsWith(".pdf") || lowerPath.endsWith(".pdf")
            val isEpub = mimeType.contains("epub") || lowerName.endsWith(".epub") || lowerPath.endsWith(".epub")

            if (!isPdf && !isEpub) {
                return@withContext ImportOutcome.Failed(displayName, "Only EPUB (.epub) and PDF (.pdf) files are supported.")
            }

            val ext = if (isPdf) "pdf" else "epub"
            val safeBase = displayName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(48)
                .ifBlank { "book" }
            val outFile = File(booksDir, "${safeBase}_${System.currentTimeMillis()}.$ext")
            destFile = outFile

            val inputStream = if (uri.scheme == "file" && uri.path != null) {
                FileInputStream(File(uri.path!!))
            } else {
                context.contentResolver.openInputStream(uri)
            }
            inputStream?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            } ?: return@withContext ImportOutcome.Failed(displayName, "Could not open the selected file.")

            val hash = computeSha256(outFile)
            if (!allowDuplicate && hash.isNotBlank()) {
                val existingByHash = bookDao.findByHash(hash)
                if (existingByHash != null && File(existingByHash.filePath).exists()) {
                    outFile.delete()
                    return@withContext ImportOutcome.Duplicate(existingByHash, displayName)
                }
            }

            val cleanFallbackTitle = fallbackTitle?.trim()?.takeIf { it.isNotBlank() }
            val cleanFallbackAuthor = fallbackAuthor?.trim()?.takeIf {
                it.isNotBlank() && !it.equals("Unknown Author", ignoreCase = true)
            }

            val entity = if (isEpub) {
                val meta = EpubParser.parseMetadata(outFile, coversDir)
                val looksLikeRawFilename = meta.title.isBlank() ||
                    meta.title.lowercase().startsWith("ia epub") ||
                    meta.title.lowercase().startsWith("ia_epub") ||
                    meta.title.lowercase().startsWith("gutenberg_")
                val finalTitle = if (looksLikeRawFilename && cleanFallbackTitle != null) {
                    cleanFallbackTitle
                } else {
                    meta.title.ifBlank { cleanFallbackTitle ?: "Untitled Book" }
                }
                val finalAuthor = if (
                    (meta.author.isBlank() || meta.author.equals("Unknown Author", ignoreCase = true)) &&
                    cleanFallbackAuthor != null
                ) {
                    cleanFallbackAuthor
                } else {
                    meta.author.ifBlank { cleanFallbackAuthor ?: "Unknown Author" }
                }
                if (!allowDuplicate) {
                    val existing = bookDao.findBySizeAndTitle(outFile.length(), finalTitle)
                    if (existing != null && File(existing.filePath).exists()) {
                        outFile.delete()
                        return@withContext ImportOutcome.Duplicate(existing, displayName)
                    }
                }
                BookEntity(
                    title = finalTitle,
                    author = finalAuthor,
                    format = BookFormat.EPUB.name,
                    filePath = outFile.absolutePath,
                    coverPath = meta.coverPath,
                    totalUnits = meta.chapters.size.coerceAtLeast(1),
                    fileSizeBytes = outFile.length(),
                    fileHash = hash
                )
            } else {
                val cleanTitle = cleanFallbackTitle
                    ?: displayName.substringBeforeLast('.').replace('_', ' ').ifBlank { "PDF Document" }
                if (!allowDuplicate) {
                    val existing = bookDao.findBySizeAndTitle(outFile.length(), cleanTitle)
                    if (existing != null && File(existing.filePath).exists()) {
                        outFile.delete()
                        return@withContext ImportOutcome.Duplicate(existing, displayName)
                    }
                }
                val (pageCount, coverPath) = renderPdfCoverAndCount(outFile)
                BookEntity(
                    title = cleanTitle,
                    author = cleanFallbackAuthor ?: "PDF Document",
                    format = BookFormat.PDF.name,
                    filePath = outFile.absolutePath,
                    coverPath = coverPath,
                    totalUnits = pageCount.coerceAtLeast(1),
                    fileSizeBytes = outFile.length(),
                    fileHash = hash
                )
            }

            val id = bookDao.insertBook(entity)
            ImportOutcome.Added(entity.copy(id = id))
        } catch (e: Exception) {
            runCatching { destFile?.delete() }
            ImportOutcome.Failed(displayName, e.message ?: "Import failed")
        }
    }

    /**
     * Bulk imports multiple URIs with progress reporting and duplicate skipping.
     */
    suspend fun importBulk(
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): BulkImportSummary {
        var added = 0
        var duplicates = 0
        var failed = 0
        val total = uris.size
        uris.forEachIndexed { index, uri ->
            when (importFromUri(uri, allowDuplicate = false)) {
                is ImportOutcome.Added -> added++
                is ImportOutcome.Duplicate -> duplicates++
                is ImportOutcome.Failed -> failed++
            }
            onProgress(index + 1, total)
        }
        return BulkImportSummary(added = added, duplicates = duplicates, failed = failed)
    }

    /**
     * Relinks a missing book file while keeping reading progress, bookmarks, highlights, and stats intact.
     */
    suspend fun relinkBook(book: BookEntity, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val isPdf = book.format.equals(BookFormat.PDF.name, ignoreCase = true)
            val ext = if (isPdf) "pdf" else "epub"
            val safeBase = book.title
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(40)
                .ifBlank { "book" }
            val destFile = File(booksDir, "${safeBase}_relink_${System.currentTimeMillis()}.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Could not open the selected file.")

            val hash = computeSha256(destFile)
            val (totalUnits, coverPath) = if (isPdf) {
                renderPdfCoverAndCount(destFile)
            } else {
                val meta = EpubParser.parseMetadata(destFile, coversDir)
                meta.chapters.size.coerceAtLeast(1) to (meta.coverPath ?: book.coverPath)
            }

            bookDao.relinkBookFile(
                bookId = book.id,
                filePath = destFile.absolutePath,
                coverPath = coverPath,
                fileSizeBytes = destFile.length(),
                fileHash = hash,
                totalUnits = totalUnits
            )
        }
    }

    suspend fun deleteBookFile(book: BookEntity) = withContext(Dispatchers.IO) {
        runCatching { File(book.filePath).delete() }
        book.coverPath?.let { path -> runCatching { File(path).delete() } }
    }

    private fun renderPdfCoverAndCount(file: File): Pair<Int, String?> {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount.coerceAtLeast(1)
                    val coverPath = if (renderer.pageCount > 0) {
                        renderer.openPage(0).use { page ->
                            val targetWidth = 420
                            val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                            val targetHeight = (page.height * scale).toInt().coerceIn(1, 900)
                            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            if (!coversDir.exists()) coversDir.mkdirs()
                            val outFile = File(coversDir, "${file.nameWithoutExtension}_cover.jpg")
                            FileOutputStream(outFile).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                            }
                            bitmap.recycle()
                            outFile.absolutePath
                        }
                    } else null
                    count to coverPath
                }
            }
        }.getOrDefault(1 to null)
    }

    private fun computeSha256(file: File): String {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(8192)
                var read: Int
                while (fis.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment?.takeIf { it.isNotBlank() }
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
