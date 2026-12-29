package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class BookChapterCount(
  val bookId: Long,
  val count: Int
)

@Dao
interface BookDao {
  @Query("SELECT * FROM books ORDER BY lastReadAt DESC")
  fun getAllBooks(): Flow<List<BookEntity>>

  @Query(
    """
    SELECT id, title, author, format, coverColorHex, coverPattern,
           totalCharacters, currentChapterIndex, currentScrollOffset,
           createdAt, lastReadAt, category, isFavorite, isPinned,
           (coverImageData IS NOT NULL AND length(coverImageData) > 0) AS hasCoverImage
    FROM books
    ORDER BY lastReadAt DESC
    """
  )
  fun getAllBookSummaries(): Flow<List<BookSummary>>

  @Query("SELECT coverImageData FROM books WHERE id = :bookId")
  suspend fun getBookCoverData(bookId: Long): ByteArray?

  @Query("SELECT * FROM books WHERE id = :id")
  suspend fun getBookById(id: Long): BookEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBook(book: BookEntity): Long

  @Update
  suspend fun updateBook(book: BookEntity)

  @Delete
  suspend fun deleteBook(book: BookEntity)

  @Query("UPDATE books SET currentChapterIndex = :chapterIndex, currentScrollOffset = :offset, lastReadAt = :timestamp WHERE id = :bookId")
  suspend fun updateProgress(bookId: Long, chapterIndex: Int, offset: Int, timestamp: Long)

  // Chapters
  @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
  fun getChaptersForBook(bookId: Long): Flow<List<ChapterEntity>>

  @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
  suspend fun getChaptersForBookOnce(bookId: Long): List<ChapterEntity>

  @Query(
    """
    SELECT id, bookId, chapterIndex, title, characterCount
    FROM chapters
    WHERE bookId = :bookId
    ORDER BY chapterIndex ASC
    """
  )
  fun getChapterSummariesForBook(bookId: Long): Flow<List<ChapterSummary>>

  @Query(
    """
    SELECT * FROM chapters
    WHERE bookId = :bookId AND chapterIndex BETWEEN :startIndex AND :endIndex
    ORDER BY chapterIndex ASC
    """
  )
  suspend fun getChaptersInRange(bookId: Long, startIndex: Int, endIndex: Int): List<ChapterEntity>

  @Query("SELECT * FROM chapters WHERE bookId = :bookId AND chapterIndex = :index LIMIT 1")
  suspend fun getChapter(bookId: Long, index: Int): ChapterEntity?

  @Query("SELECT COUNT(*) FROM chapters WHERE bookId = :bookId")
  suspend fun getChapterCount(bookId: Long): Int

  @Query("SELECT bookId, COUNT(*) as count FROM chapters GROUP BY bookId")
  fun getChapterCounts(): Flow<List<BookChapterCount>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertChapters(chapters: List<ChapterEntity>)

  // Bookmarks
  @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC")
  fun getBookmarksForBook(bookId: Long): Flow<List<BookmarkEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBookmark(bookmark: BookmarkEntity): Long

  @Delete
  suspend fun deleteBookmark(bookmark: BookmarkEntity)

  @Query("DELETE FROM bookmarks WHERE bookId = :bookId AND chapterIndex = :chapterIndex")
  suspend fun deleteBookmarksForChapter(bookId: Long, chapterIndex: Int)

  @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
  suspend fun getAllBookmarksOnce(): List<BookmarkEntity>

  @Query("SELECT * FROM books ORDER BY createdAt DESC")
  suspend fun getAllBooksOnce(): List<BookEntity>

  @Query("SELECT * FROM reading_sessions ORDER BY startTimeMillis DESC")
  suspend fun getAllReadingSessionsOnce(): List<ReadingSessionEntity>

  // Reading Sessions
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertReadingSession(session: ReadingSessionEntity): Long

  @Query("SELECT * FROM reading_sessions ORDER BY startTimeMillis DESC")
  fun getAllReadingSessions(): Flow<List<ReadingSessionEntity>>

  @Query("SELECT * FROM reading_sessions WHERE startTimeMillis >= :startTime AND endTimeMillis <= :endTime ORDER BY startTimeMillis ASC")
  suspend fun getSessionsBetween(startTime: Long, endTime: Long): List<ReadingSessionEntity>

  @Query("SELECT COALESCE(SUM(durationSeconds), 0) FROM reading_sessions")
  fun getTotalReadingSeconds(): Flow<Long>

  @Query("SELECT COALESCE(SUM(charactersRead), 0) FROM reading_sessions")
  fun getTotalCharactersRead(): Flow<Long>

  @Query("SELECT COUNT(*) FROM books")
  suspend fun getBookCount(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBookmarks(bookmarks: List<BookmarkEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertReadingSessions(sessions: List<ReadingSessionEntity>)

  @Query("DELETE FROM bookmarks")
  suspend fun deleteAllBookmarks()

  @Query("DELETE FROM chapters")
  suspend fun deleteAllChapters()

  @Query("DELETE FROM books")
  suspend fun deleteAllBooks()

  @Query("DELETE FROM reading_sessions")
  suspend fun deleteAllReadingSessions()

  // Highlights & Notes
  @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, startOffset ASC, createdAt DESC")
  fun getHighlightsForBook(bookId: Long): Flow<List<HighlightEntity>>

  @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, startOffset ASC")
  suspend fun getHighlightsForBookOnce(bookId: Long): List<HighlightEntity>

  @Query("SELECT * FROM highlights ORDER BY createdAt DESC")
  suspend fun getAllHighlightsOnce(): List<HighlightEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHighlight(highlight: HighlightEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHighlights(highlights: List<HighlightEntity>)

  @Update
  suspend fun updateHighlight(highlight: HighlightEntity)

  @Delete
  suspend fun deleteHighlight(highlight: HighlightEntity)

  @Query("DELETE FROM highlights")
  suspend fun deleteAllHighlights()

  // Batch & Metadata Operations
  @Query("UPDATE books SET isPinned = :pinned WHERE id IN (:bookIds)")
  suspend fun updateBooksPinned(bookIds: List<Long>, pinned: Boolean)

  @Query("UPDATE books SET category = :category WHERE id IN (:bookIds)")
  suspend fun updateBooksCategory(bookIds: List<Long>, category: String)

  @Query("UPDATE books SET category = :newCategory WHERE category = :oldCategory")
  suspend fun renameBookCategory(oldCategory: String, newCategory: String)

  @Query("UPDATE books SET title = :title, author = :author, category = :category WHERE id = :bookId")
  suspend fun updateBookMetadata(bookId: Long, title: String, author: String, category: String)

  @Query("UPDATE books SET isFavorite = :isFavorite WHERE id = :bookId")
  suspend fun updateBookFavorite(bookId: Long, isFavorite: Boolean)

  @Query("DELETE FROM books WHERE id IN (:bookIds)")
  suspend fun deleteBooksByIds(bookIds: List<Long>)
}
