package com.pustak.reader

import android.app.Application
import com.pustak.reader.data.book.BookDownloadManager
import com.pustak.reader.data.book.BookImporter
import com.pustak.reader.data.dictionary.DictionaryRepository
import com.pustak.reader.data.local.PustakDatabase
import com.pustak.reader.data.prefs.ReaderPreferences
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class PustakApplication : Application() {
    val database: PustakDatabase by lazy { PustakDatabase.getInstance(this) }
    val preferences: ReaderPreferences by lazy { ReaderPreferences(this) }
    val bookImporter: BookImporter by lazy { BookImporter(this, database.bookDao()) }
    val dictionaryRepository: DictionaryRepository by lazy { DictionaryRepository(this) }

    override fun onCreate() {
        super.onCreate()
        // Initialize PdfBox resources once for fast offline PDF text-layer extraction
        runCatching { PDFBoxResourceLoader.init(applicationContext) }
        // Restore persisted download queue + wire notification actions
        runCatching { BookDownloadManager.init(this, bookImporter) }
    }
}
