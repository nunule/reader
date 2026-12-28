package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
  @PrimaryKey(autoGenerate = true)
  val id: Long = 0,
  val title: String,
  val author: String,
  val format: String = "TXT", // "EPUB", "TXT", "CLASSIC"
  val coverColorHex: String = "#C85A32",
  val coverPattern: String = "MINIMAL", // "MINIMAL", "CLASSIC", "SEAL", "RETRO"
  val coverImageData: ByteArray? = null,
  val totalCharacters: Int = 0,
  val currentChapterIndex: Int = 0,
  val currentScrollOffset: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
  val lastReadAt: Long = System.currentTimeMillis(),
  val category: String = "文学",
  val isFavorite: Boolean = false,
  val isPinned: Boolean = false
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (javaClass != other?.javaClass) return false
    other as BookEntity
    if (id != other.id) return false
    if (title != other.title) return false
    if (author != other.author) return false
    if (format != other.format) return false
    if (coverColorHex != other.coverColorHex) return false
    if (coverPattern != other.coverPattern) return false
    if (coverImageData != null) {
      if (other.coverImageData == null) return false
      if (!coverImageData.contentEquals(other.coverImageData)) return false
    } else if (other.coverImageData != null) return false
    if (totalCharacters != other.totalCharacters) return false
    if (currentChapterIndex != other.currentChapterIndex) return false
    if (currentScrollOffset != other.currentScrollOffset) return false
    if (createdAt != other.createdAt) return false
    if (lastReadAt != other.lastReadAt) return false
    if (category != other.category) return false
    if (isFavorite != other.isFavorite) return false
    if (isPinned != other.isPinned) return false
    return true
  }

  override fun hashCode(): Int {
    var result = id.hashCode()
    result = 31 * result + title.hashCode()
    result = 31 * result + author.hashCode()
    result = 31 * result + format.hashCode()
    result = 31 * result + coverColorHex.hashCode()
    result = 31 * result + coverPattern.hashCode()
    result = 31 * result + (coverImageData?.contentHashCode() ?: 0)
    result = 31 * result + totalCharacters
    result = 31 * result + currentChapterIndex
    result = 31 * result + currentScrollOffset
    result = 31 * result + createdAt.hashCode()
    result = 31 * result + lastReadAt.hashCode()
    result = 31 * result + category.hashCode()
    result = 31 * result + isFavorite.hashCode()
    result = 31 * result + isPinned.hashCode()
    return result
  }
}
