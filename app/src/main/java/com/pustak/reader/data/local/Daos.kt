package com.pustak.reader.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class DailyReadingSummary(
    val dateKey: String,
    val totalSeconds: Long,
    val totalUnits: Int
)

data class SessionWithBook(
    val id: Long,
    val bookId: Long,
    val bookTitle: String,
    val bookFormat: String,
    val dateKey: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationSeconds: Long,
    val startUnit: Int,
    val endUnit: Int,
    val unitsCompleted: Int
)

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY CASE WHEN lastReadAt > 0 THEN lastReadAt ELSE addedAt END DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBook(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT * FROM books WHERE fileHash = :hash AND fileHash != '' LIMIT 1")
    suspend fun findByHash(hash: String): BookEntity?

    @Query("SELECT * FROM books WHERE fileSizeBytes = :size AND title = :title LIMIT 1")
    suspend fun findBySizeAndTitle(size: Long, title: String): BookEntity?

    @Query("SELECT COUNT(*) FROM books")
    suspend fun getBookCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Query("UPDATE books SET coverPath = :coverPath, totalUnits = MAX(totalUnits, :totalUnits) WHERE id = :bookId")
    suspend fun updateCoverPath(bookId: Long, coverPath: String, totalUnits: Int)

    @Query(
        "UPDATE books SET filePath = :filePath, coverPath = :coverPath, " +
            "fileSizeBytes = :fileSizeBytes, fileHash = :fileHash, totalUnits = :totalUnits " +
            "WHERE id = :bookId"
    )
    suspend fun relinkBookFile(
        bookId: Long,
        filePath: String,
        coverPath: String?,
        fileSizeBytes: Long,
        fileHash: String,
        totalUnits: Int
    )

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

    @Query("UPDATE books SET difficulty = :difficulty WHERE id = :bookId")
    suspend fun updateDifficulty(bookId: Long, difficulty: String)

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

    @Query("SELECT * FROM vocabulary WHERE LOWER(word) = LOWER(:word) LIMIT 1")
    suspend fun findByWord(word: String): VocabEntryEntity?

    @Query("SELECT COUNT(*) FROM vocabulary WHERE masteryLevel >= 3")
    fun observeMasteredCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM vocabulary")
    fun observeTotalCount(): Flow<Int>

    @Query("UPDATE vocabulary SET lookupCount = lookupCount + 1 WHERE LOWER(word) = LOWER(:word)")
    suspend fun incrementLookupCount(word: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: VocabEntryEntity): Long

    @Update
    suspend fun update(entry: VocabEntryEntity)

    @Delete
    suspend fun delete(entry: VocabEntryEntity)
}

suspend fun VocabDao.upsertEnriched(
    word: String,
    phonetic: String = "",
    partOfSpeech: String = "",
    definition: String = "",
    hindiMeaning: String = "",
    sourceBookTitle: String = "",
    contextSentence: String = ""
) {
    val cleanWord = word.trim().lowercase()
    if (cleanWord.isEmpty()) return
    val cleanContext = contextSentence.trim().take(280)
    val placeholderDefs = setOf("Online Hindi translation", "Saved from reading context", "")
    val existing = findByWord(cleanWord)
    if (existing != null) {
        val betterDef = if (definition.isNotBlank() && definition !in placeholderDefs && existing.definition in placeholderDefs) {
            definition
        } else {
            existing.definition
        }
        val betterHindi = hindiMeaning.trim().ifBlank { existing.hindiMeaning }
        val betterContext = cleanContext.ifBlank { existing.contextSentence }
        val betterPhonetic = existing.phonetic.ifBlank { phonetic }
        val betterPos = existing.partOfSpeech.ifBlank { partOfSpeech }
        update(
            existing.copy(
                lookupCount = existing.lookupCount + 1,
                definition = betterDef,
                hindiMeaning = betterHindi,
                contextSentence = betterContext,
                phonetic = betterPhonetic,
                partOfSpeech = betterPos
            )
        )
    } else {
        insert(
            VocabEntryEntity(
                word = cleanWord,
                phonetic = phonetic,
                partOfSpeech = partOfSpeech,
                definition = definition,
                hindiMeaning = hindiMeaning.trim(),
                sourceBookTitle = sourceBookTitle,
                contextSentence = cleanContext
            )
        )
    }
}

@Dao
interface ReadingStatsDao {
    @Insert
    suspend fun insertSession(session: ReadingSessionEntity): Long

    @Query(
        "SELECT dateKey, SUM(durationSeconds) AS totalSeconds, SUM(unitsCompleted) AS totalUnits " +
            "FROM reading_sessions GROUP BY dateKey ORDER BY dateKey DESC"
    )
    fun observeDailySummaries(): Flow<List<DailyReadingSummary>>

    @Query(
        "SELECT s.id, s.bookId, b.title AS bookTitle, b.format AS bookFormat, s.dateKey, " +
            "s.startedAt, s.endedAt, s.durationSeconds, s.startUnit, s.endUnit, s.unitsCompleted " +
            "FROM reading_sessions s INNER JOIN books b ON s.bookId = b.id " +
            "ORDER BY s.endedAt DESC LIMIT 100"
    )
    fun observeRecentSessions(): Flow<List<SessionWithBook>>
}
