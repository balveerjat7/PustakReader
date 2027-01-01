package com.pustak.reader.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookEntity::class,
        BookmarkEntity::class,
        HighlightEntity::class,
        VocabEntryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class PustakDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun vocabDao(): VocabDao

    companion object {
        @Volatile
        private var INSTANCE: PustakDatabase? = null

        fun getInstance(context: Context): PustakDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PustakDatabase::class.java,
                    "pustak_reader.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
