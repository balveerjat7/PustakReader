package com.pustak.reader.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY CASE WHEN lastReadAt > 0 THEN lastReadAt ELSE addedAt END DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBook(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT COUNT(*) FROM books")
    suspend fun getBookCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Query(
        "UPDATE books SET currentUnit = :unit, currentScrollFraction = :scrollFraction, " +
            "progressPercent = :progressPercent, lastReadAt = :lastReadAt WHERE id = :bookId"
    )
    suspend fun updateProgress(
        bookId: Long,
        unit: Int,
        scrollFraction: Float,
        progressPercent: Int,
        lastReadAt: Long = System.currentTimeMillis()
    )

    @Delete
    suspend fun deleteBook(book: BookEntity)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY unitIndex ASC, createdAt DESC")
    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE bookId = :bookId AND unitIndex = :unitIndex")
    suspend fun deleteBookmarksAtUnit(bookId: Long, unitIndex: Int)

    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY unitIndex ASC, createdAt DESC")
    fun observeHighlights(bookId: Long): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND unitIndex = :unitIndex ORDER BY blockIndex ASC")
    fun observeHighlightsForUnit(bookId: Long, unitIndex: Int): Flow<List<HighlightEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(highlight: HighlightEntity): Long

    @Update
    suspend fun updateHighlight(highlight: HighlightEntity)

    @Delete
    suspend fun deleteHighlight(highlight: HighlightEntity)
}

@Dao
interface VocabDao {
    @Query("SELECT * FROM vocabulary ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<VocabEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: VocabEntryEntity): Long

    @Delete
    suspend fun delete(entry: VocabEntryEntity)
}
