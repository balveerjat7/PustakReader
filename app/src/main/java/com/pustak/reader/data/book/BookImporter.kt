package com.pustak.reader.data.book

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.pustak.reader.data.local.BookDao
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.local.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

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
                    fileSizeBytes = sampleFile.length()
                )
            )
        }
    }

    suspend fun importFromUri(uri: Uri): Result<BookEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(uri) ?: "imported_book_${System.currentTimeMillis()}"
            val mimeType = context.contentResolver.getType(uri).orEmpty().lowercase()
            val isPdf = mimeType.contains("pdf") || displayName.lowercase().endsWith(".pdf")
            val isEpub = mimeType.contains("epub") || displayName.lowercase().endsWith(".epub")

            if (!isPdf && !isEpub) {
                throw IllegalArgumentException("Please select an EPUB (.epub) or PDF (.pdf) file.")
            }

            val ext = if (isPdf) "pdf" else "epub"
            val safeBase = displayName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(48)
                .ifBlank { "book" }
            val destFile = File(booksDir, "${safeBase}_${System.currentTimeMillis()}.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Could not open the selected file.")

            val entity = if (isEpub) {
                val meta = EpubParser.parseMetadata(destFile, coversDir)
                BookEntity(
                    title = meta.title,
                    author = meta.author,
                    format = BookFormat.EPUB.name,
                    filePath = destFile.absolutePath,
                    coverPath = meta.coverPath,
                    totalUnits = meta.chapters.size.coerceAtLeast(1),
                    fileSizeBytes = destFile.length()
                )
            } else {
                val pageCount = countPdfPages(destFile)
                val cleanTitle = displayName.substringBeforeLast('.').replace('_', ' ').ifBlank { "PDF Document" }
                BookEntity(
                    title = cleanTitle,
                    author = "PDF Document",
                    format = BookFormat.PDF.name,
                    filePath = destFile.absolutePath,
                    totalUnits = pageCount.coerceAtLeast(1),
                    fileSizeBytes = destFile.length()
                )
            }

            val id = bookDao.insertBook(entity)
            entity.copy(id = id)
        }
    }

    suspend fun deleteBookFile(book: BookEntity) = withContext(Dispatchers.IO) {
        runCatching { File(book.filePath).delete() }
        book.coverPath?.let { path -> runCatching { File(path).delete() } }
    }

    private fun countPdfPages(file: File): Int {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(1)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
