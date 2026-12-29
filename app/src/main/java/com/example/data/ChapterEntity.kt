package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "chapters",
  foreignKeys = [
    ForeignKey(
      entity = BookEntity::class,
      parentColumns = ["id"],
      childColumns = ["bookId"],
      onDelete = ForeignKey.CASCADE
    )
  ],
  indices = [Index(value = ["bookId", "chapterIndex"])]
)
data class ChapterEntity(
  @PrimaryKey(autoGenerate = true)
  val id: Long = 0,
  val bookId: Long,
  val chapterIndex: Int,
  val title: String,
  val content: String,
  val characterCount: Int = content.length
)

data class ChapterSummary(
  val id: Long = 0,
  val bookId: Long,
  val chapterIndex: Int,
  val title: String,
  val characterCount: Int = 0
)

fun ChapterEntity.toSummary(): ChapterSummary = ChapterSummary(
  id = id,
  bookId = bookId,
  chapterIndex = chapterIndex,
  title = title,
  characterCount = characterCount
)
