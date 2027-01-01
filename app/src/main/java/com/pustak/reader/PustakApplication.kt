package com.pustak.reader

import android.app.Application
import com.pustak.reader.data.book.BookImporter
import com.pustak.reader.data.dictionary.DictionaryRepository
import com.pustak.reader.data.local.PustakDatabase
import com.pustak.reader.data.prefs.ReaderPreferences

class PustakApplication : Application() {
    val database: PustakDatabase by lazy { PustakDatabase.getInstance(this) }
    val preferences: ReaderPreferences by lazy { ReaderPreferences(this) }
    val bookImporter: BookImporter by lazy { BookImporter(this, database.bookDao()) }
    val dictionaryRepository: DictionaryRepository by lazy { DictionaryRepository(this) }
}
