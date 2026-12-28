package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "reading_sessions",
  indices = [Index(value = ["startTimeMillis"])]
)
data class ReadingSessionEntity(
  @PrimaryKey(autoGenerate = true)
  val id: Long = 0,
  val bookId: Long,
  val bookTitle: String,
  val startTimeMillis: Long,
  val endTimeMillis: Long,
  val durationSeconds: Long,
  val charactersRead: Int
)
