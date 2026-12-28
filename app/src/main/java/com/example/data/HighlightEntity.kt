package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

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
  @PrimaryKey(autoGenerate = true)
  val id: Long = 0,
  val bookId: Long,
  val chapterIndex: Int,
  val chapterTitle: String,
  val startOffset: Int,
  val endOffset: Int,
  val selectedText: String,
  val note: String = "",
  val colorHex: String = "#FDE68A",
  val createdAt: Long = System.currentTimeMillis()
)
