package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Central registry for lossless Room schema migrations.
 * Whenever [AppDatabase] increments its version in a future release, add an explicit
 * [Migration] (e.g. `MIGRATION_1_2`) here instead of using destructive fallback so
 * existing books, chapters, reading progress, bookmarks, highlights, and statistics are never lost.
 */
object DatabaseMigrations {
  val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
      db.execSQL("ALTER TABLE books ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
      db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `highlights` (
          `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          `bookId` INTEGER NOT NULL,
          `chapterIndex` INTEGER NOT NULL,
          `chapterTitle` TEXT NOT NULL,
          `startOffset` INTEGER NOT NULL,
          `endOffset` INTEGER NOT NULL,
          `selectedText` TEXT NOT NULL,
          `note` TEXT NOT NULL,
          `colorHex` TEXT NOT NULL,
          `createdAt` INTEGER NOT NULL,
          FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      db.execSQL("CREATE INDEX IF NOT EXISTS `index_highlights_bookId` ON `highlights` (`bookId`)")
    }
  }

  val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
}

@Database(
  entities = [
    BookEntity::class,
    ChapterEntity::class,
    ReadingSessionEntity::class,
    BookmarkEntity::class,
    HighlightEntity::class
  ],
  version = 2,
  exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun bookDao(): BookDao

  companion object {
    const val DATABASE_NAME = "readerlife_database"

    @Volatile
    private var INSTANCE: AppDatabase? = null

    fun getDatabase(context: Context): AppDatabase {
      return INSTANCE ?: synchronized(this) {
        val instance = Room.databaseBuilder(
          context.applicationContext,
          AppDatabase::class.java,
          DATABASE_NAME
        )
          .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
          .build()
        INSTANCE = instance
        instance
      }
    }
  }
}
