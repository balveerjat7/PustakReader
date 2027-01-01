package com.pustak.reader.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class BookFormat {
    EPUB, PDF
}

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String,
    val format: String, // "EPUB" or "PDF"
    val filePath: String,
    val coverPath: String? = null,
    val totalUnits: Int = 1, // Chapters for EPUB, pages for PDF
    val currentUnit: Int = 0,
    val currentScrollFraction: Float = 0f,
    val progressPercent: Int = 0,
    val fileSizeBytes: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = 0L
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("bookId")]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val unitIndex: Int,
    val label: String,
    val snippet: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "highlights",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("bookId")]
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val unitIndex: Int,
    val blockIndex: Int = 0,
    val selectedText: String,
    val colorHex: String = "#FFE082",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "vocabulary",
    indices = [Index(value = ["word"], unique = true)]
)
data class VocabEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val definition: String,
    val hindiMeaning: String = "",
    val sourceBookTitle: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
