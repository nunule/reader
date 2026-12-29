package com.example.data

/**
 * Lightweight Room projection of [BookEntity] excluding the `coverImageData` BLOB column.
 *
 * Used by bookshelf listings, metadata filters (`availableShelfGroups`, `authors`), and
 * statistics (`StatsScreen.calculateStats`) so SQLite `CursorWindow` reads and Compose/StateFlow
 * equality checks never transfer or compare cover byte arrays.
 */
data class BookSummary(
  val id: Long = 0,
  val title: String,
  val author: String,
  val format: String = "TXT",
  val coverColorHex: String = "#C85A32",
  val coverPattern: String = "MINIMAL",
  val totalCharacters: Int = 0,
  val currentChapterIndex: Int = 0,
  val currentScrollOffset: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
  val lastReadAt: Long = System.currentTimeMillis(),
  val category: String = "文学",
  val isFavorite: Boolean = false,
  val isPinned: Boolean = false,
  val hasCoverImage: Boolean = false
)

fun BookEntity.toSummary(): BookSummary = BookSummary(
  id = id,
  title = title,
  author = author,
  format = format,
  coverColorHex = coverColorHex,
  coverPattern = coverPattern,
  totalCharacters = totalCharacters,
  currentChapterIndex = currentChapterIndex,
  currentScrollOffset = currentScrollOffset,
  createdAt = createdAt,
  lastReadAt = lastReadAt,
  category = category,
  isFavorite = isFavorite,
  isPinned = isPinned,
  hasCoverImage = coverImageData != null && coverImageData.isNotEmpty()
)
