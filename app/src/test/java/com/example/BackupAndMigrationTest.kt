package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.backup.BackupPreview
import com.example.backup.RestoreMode
import com.example.data.AppDatabase
import com.example.data.BookEntity
import com.example.data.BookmarkEntity
import com.example.data.ChapterEntity
import com.example.data.DatabaseMigrations
import com.example.data.ReadingSessionEntity
import com.example.preferences.AppThemeMode
import com.example.preferences.CustomFontEntry
import com.example.preferences.PageTurnMode
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.preferences.ReaderTheme
import com.example.preferences.UserProfile
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.ReaderContentBlock
import com.example.ui.screens.BackupRestoreConfirmDialog
import com.example.ui.theme.ReaderLifeTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class BackupAndMigrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var prefsManager: PreferencesManager

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
      .build()
    prefsManager = PreferencesManager(context)

    // Start from a clean local filesDir state for each test
    File(context.filesDir, "fonts").deleteRecursively()
    File(context.filesDir, "epub_images").deleteRecursively()
    File(context.filesDir, "watermark_bg.jpg").delete()
  }

  @After
  fun tearDown() {
    database.close()
    File(context.filesDir, "fonts").deleteRecursively()
    File(context.filesDir, "epub_images").deleteRecursively()
    File(context.filesDir, "watermark_bg.jpg").delete()
  }

  @Test
  fun `full backup and replace-all restore preserves books chapters covers epub images fonts watermark and settings`() = runBlocking {
    val dao = database.bookDao()

    // Prepare real EPUB inline image file, custom font file, and watermark file
    val epubDir = File(context.filesDir, "epub_images/book_demo").apply { mkdirs() }
    val epubImgFile = File(epubDir, "scene_01.png")
    val epubImgBytes = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4)
    epubImgFile.writeBytes(epubImgBytes)

    val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
    val fontFile = File(fontsDir, "custom_serif.ttf")
    val fontBytes = "FAKE_TTF_HEADER_CONTENT_123456".toByteArray()
    fontFile.writeBytes(fontBytes)

    val watermarkFile = File(context.filesDir, "watermark_bg.jpg")
    val watermarkBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 9, 8, 7)
    watermarkFile.writeBytes(watermarkBytes)

    val coverBytes = byteArrayOf(10, 20, 30, 40, 50)
    val bookId = dao.insertBook(
      BookEntity(
        title = "长安古意",
        author = "沉墨",
        format = "EPUB",
        coverColorHex = "#1E293B",
        coverPattern = "CLASSIC",
        coverImageData = coverBytes,
        totalCharacters = 1234,
        currentChapterIndex = 1,
        currentScrollOffset = 420,
        createdAt = 1700000000000L,
        lastReadAt = 1700005000000L,
        category = "经典文学",
        isFavorite = true
      )
    )

    val imgMarker = ChapterContentEngine.buildImageMarker(epubImgFile.absolutePath, "长安雪景插图")
    dao.insertChapters(
      listOf(
        ChapterEntity(
          bookId = bookId,
          chapterIndex = 0,
          title = "第一章 初雪",
          content = "大雪落满朱雀街。\n\n$imgMarker\n\n「今晚雪势颇大。」",
          characterCount = 24
        ),
        ChapterEntity(
          bookId = bookId,
          chapterIndex = 1,
          title = "第二章 归途",
          content = "钟鼓楼的灯火彻夜未熄。",
          characterCount = 11
        )
      )
    )

    dao.insertBookmark(
      BookmarkEntity(
        bookId = bookId,
        chapterIndex = 1,
        chapterTitle = "第二章 归途",
        snippet = "钟鼓楼的灯火彻夜未熄。",
        scrollOffset = 420,
        createdAt = 1700005100000L
      )
    )

    dao.insertReadingSession(
      ReadingSessionEntity(
        bookId = bookId,
        bookTitle = "长安古意",
        startTimeMillis = 1700001000000L,
        endTimeMillis = 1700002800000L,
        durationSeconds = 1800L,
        charactersRead = 960
      )
    )

    val customFont = CustomFontEntry(
      id = "font_serif_custom",
      displayName = "手写宋体",
      filePath = fontFile.absolutePath
    )
    val originalSettings = ReaderSettings(
      appThemeMode = AppThemeMode.DARK,
      fontSizeSp = 22f,
      fontWeightValue = 550,
      lineHeightFactor = 1.9f,
      letterSpacingSp = 0.8f,
      marginHorizontalDp = 28f,
      marginVerticalDp = 24f,
      theme = ReaderTheme.BAMBOO,
      customWatermarkPath = "${watermarkFile.absolutePath}?t=1000",
      watermarkAlpha = 0.25f,
      selectedFontId = customFont.id,
      customFonts = listOf(customFont),
      pageTurnMode = PageTurnMode.SIMULATION,
      dialogueHighlightEnabled = true,
      dialogueColorHex = "#2563EB",
      cycleSpeakerColors = true,
      speakerColorRules = mapOf("沉墨" to "#059669"),
      sliderMaxOverrides = mapOf("font_size" to 48f),
      volumeKeyPagingEnabled = false,
      tapToTurnPageEnabled = true,
      paragraphIndentEnabled = true,
      paragraphIndentChars = 3
    )
    val originalProfile = UserProfile(
      nickname = "青衫客",
      motto = "行卷万里，灯下读诗。",
      avatarSeed = "seed_88",
      dailyGoalMinutes = 60,
      yearlyGoalBooks = 40,
      notificationEnabled = true,
      reminderTime = "22:15"
    )
    prefsManager.saveSettings(originalSettings)
    prefsManager.saveProfile(originalProfile)

    // 1. Export full backup ZIP
    val zipOut = ByteArrayOutputStream()
    val exportResult = BackupManager.exportFullBackup(
      context = context,
      database = database,
      settings = originalSettings,
      profile = originalProfile,
      outputStream = zipOut
    )
    assertEquals(1, exportResult.bookCount)
    assertEquals(2, exportResult.chapterCount)
    assertEquals(1, exportResult.bookmarkCount)
    assertEquals(1, exportResult.sessionCount)
    assertEquals(1, exportResult.fontCount)
    assertEquals(1, exportResult.epubImageCount)
    assertTrue(exportResult.hasWatermark)

    val backupBytes = zipOut.toByteArray()
    assertTrue("Backup archive should be non-empty", backupBytes.size > 200)

    // 2. Inspect backup preview without touching local data
    val preview = BackupManager.inspectBackup(ByteArrayInputStream(backupBytes))
    assertFalse(preview.isLegacyJson)
    assertEquals(BackupManager.BACKUP_SCHEMA_VERSION, preview.schemaVersion)
    assertEquals(1, preview.bookCount)
    assertEquals(2, preview.chapterCount)
    assertEquals(1, preview.bookmarkCount)
    assertEquals(1, preview.sessionCount)
    assertEquals(1, preview.fontCount)
    assertEquals(1, preview.epubImageCount)
    assertTrue(preview.hasWatermark)

    // 3. Simulate uninstall/reinstall wipe
    dao.deleteAllBookmarks()
    dao.deleteAllChapters()
    dao.deleteAllBooks()
    dao.deleteAllReadingSessions()
    File(context.filesDir, "fonts").deleteRecursively()
    File(context.filesDir, "epub_images").deleteRecursively()
    File(context.filesDir, "watermark_bg.jpg").delete()
    prefsManager.saveSettings(ReaderSettings())
    prefsManager.saveProfile(UserProfile())

    assertEquals(0, dao.getAllBooksOnce().size)
    assertFalse(epubImgFile.exists())
    assertFalse(fontFile.exists())
    assertFalse(watermarkFile.exists())

    // 4. Restore using REPLACE_ALL
    val restoreResult = BackupManager.restoreFullBackup(
      context = context,
      database = database,
      prefsManager = prefsManager,
      inputStream = ByteArrayInputStream(backupBytes),
      mode = RestoreMode.REPLACE_ALL
    )
    assertEquals(1, restoreResult.restoredBooks)
    assertEquals(2, restoreResult.restoredChapters)
    assertEquals(1, restoreResult.restoredBookmarks)
    assertEquals(1, restoreResult.restoredSessions)
    assertEquals(1, restoreResult.restoredFonts)
    assertEquals(1, restoreResult.restoredEpubImages)
    assertTrue(restoreResult.restoredWatermark)

    // 5. Verify 100% restoration
    val restoredBooks = dao.getAllBooksOnce()
    assertEquals(1, restoredBooks.size)
    val rBook = restoredBooks.first()
    assertEquals("长安古意", rBook.title)
    assertEquals("沉墨", rBook.author)
    assertEquals("EPUB", rBook.format)
    assertEquals(1, rBook.currentChapterIndex)
    assertEquals(420, rBook.currentScrollOffset)
    assertEquals("经典文学", rBook.category)
    assertTrue(rBook.isFavorite)
    assertArrayEquals(coverBytes, rBook.coverImageData)

    val restoredChapters = dao.getChaptersForBookOnce(rBook.id)
    assertEquals(2, restoredChapters.size)
    val ch0Blocks = ChapterContentEngine.parseBlocks(restoredChapters[0].content, 2)
    val imgBlock = ch0Blocks.filterIsInstance<ReaderContentBlock.ImageBlock>().firstOrNull()
    assertNotNull("EPUB inline image marker must survive restore", imgBlock)
    assertEquals("长安雪景插图", imgBlock!!.altText)
    val restoredImgFile = File(imgBlock.imagePath)
    assertTrue("Restored EPUB image file must exist on disk", restoredImgFile.exists())
    assertArrayEquals(epubImgBytes, restoredImgFile.readBytes())

    val restoredBookmarks = dao.getAllBookmarksOnce()
    assertEquals(1, restoredBookmarks.size)
    assertEquals(rBook.id, restoredBookmarks.first().bookId)
    assertEquals(420, restoredBookmarks.first().scrollOffset)

    val restoredSessions = dao.getAllReadingSessionsOnce()
    assertEquals(1, restoredSessions.size)
    assertEquals(1800L, restoredSessions.first().durationSeconds)
    assertEquals(rBook.id, restoredSessions.first().bookId)

    val loadedSettings = prefsManager.loadSettings()
    assertEquals(AppThemeMode.DARK, loadedSettings.appThemeMode)
    assertEquals(22f, loadedSettings.fontSizeSp, 0.01f)
    assertEquals(550, loadedSettings.fontWeightValue)
    assertEquals(PageTurnMode.SIMULATION, loadedSettings.pageTurnMode)
    assertEquals(3, loadedSettings.paragraphIndentChars)
    assertEquals("#059669", loadedSettings.speakerColorRules["沉墨"])
    assertEquals(48f, loadedSettings.sliderMaxOverrides["font_size"] ?: 0f, 0.01f)
    assertEquals(customFont.id, loadedSettings.selectedFontId)
    assertEquals(1, loadedSettings.customFonts.size)
    val restoredFontFile = File(loadedSettings.customFonts.first().filePath)
    assertTrue(restoredFontFile.exists())
    assertArrayEquals(fontBytes, restoredFontFile.readBytes())

    val restoredWmPath = loadedSettings.customWatermarkPath?.substringBefore("?")
    assertNotNull(restoredWmPath)
    val restoredWmFile = File(restoredWmPath!!)
    assertTrue(restoredWmFile.exists())
    assertArrayEquals(watermarkBytes, restoredWmFile.readBytes())

    val loadedProfile = prefsManager.loadProfile()
    assertEquals("青衫客", loadedProfile.nickname)
    assertEquals("行卷万里，灯下读诗。", loadedProfile.motto)
    assertEquals(60, loadedProfile.dailyGoalMinutes)
    assertEquals(40, loadedProfile.yearlyGoalBooks)
    assertEquals("22:15", loadedProfile.reminderTime)
  }

  @Test
  fun `merge restore keeps existing books and settings while importing non-duplicate backup data`() = runBlocking {
    val dao = database.bookDao()

    // Create Book A + Session A and export backup
    val bookAId = dao.insertBook(
      BookEntity(title = "旧书甲", author = "作者甲", format = "TXT", totalCharacters = 100)
    )
    dao.insertChapters(listOf(ChapterEntity(bookId = bookAId, chapterIndex = 0, title = "第一章", content = "甲内容", characterCount = 3)))
    dao.insertReadingSession(
      ReadingSessionEntity(bookId = bookAId, bookTitle = "旧书甲", startTimeMillis = 1000L, endTimeMillis = 1600L, durationSeconds = 600L, charactersRead = 100)
    )

    val backupOut = ByteArrayOutputStream()
    BackupManager.exportFullBackup(
      context = context,
      database = database,
      settings = ReaderSettings(fontSizeSp = 15f),
      profile = UserProfile(nickname = "备份昵称"),
      outputStream = backupOut
    )
    val backupBytes = backupOut.toByteArray()

    // Locally add Book B + Session B and change local settings/profile
    val bookBId = dao.insertBook(
      BookEntity(title = "新书乙", author = "作者乙", format = "TXT", totalCharacters = 200)
    )
    dao.insertChapters(listOf(ChapterEntity(bookId = bookBId, chapterIndex = 0, title = "第一章", content = "乙内容", characterCount = 3)))
    dao.insertReadingSession(
      ReadingSessionEntity(bookId = bookBId, bookTitle = "新书乙", startTimeMillis = 5000L, endTimeMillis = 5900L, durationSeconds = 900L, charactersRead = 200)
    )
    prefsManager.saveSettings(ReaderSettings(fontSizeSp = 26f))
    prefsManager.saveProfile(UserProfile(nickname = "当前设备昵称"))

    // Merge restore — Book A & Session A already exist so should NOT duplicate; Book B & local settings stay intact
    val mergeResult = BackupManager.restoreFullBackup(
      context = context,
      database = database,
      prefsManager = prefsManager,
      inputStream = ByteArrayInputStream(backupBytes),
      mode = RestoreMode.MERGE
    )

    assertEquals(0, mergeResult.restoredBooks)
    assertEquals(0, mergeResult.restoredSessions)
    assertEquals(2, dao.getAllBooksOnce().size)
    assertEquals(2, dao.getAllReadingSessionsOnce().size)
    assertEquals(26f, prefsManager.loadSettings().fontSizeSp, 0.01f)
    assertEquals("当前设备昵称", prefsManager.loadProfile().nickname)
  }

  @Test
  fun `zip slip and invalid archive are rejected without wiping existing database`() = runBlocking {
    val dao = database.bookDao()
    dao.insertBook(BookEntity(title = "重要藏书", author = "珍藏", format = "TXT", totalCharacters = 50))

    // Craft malicious ZIP with path traversal entry
    val evilZip = ByteArrayOutputStream()
    ZipOutputStream(evilZip).use { zos ->
      zos.putNextEntry(ZipEntry("../evil_escape.txt"))
      zos.write("malicious".toByteArray())
      zos.closeEntry()
    }

    try {
      BackupManager.restoreFullBackup(
        context = context,
        database = database,
        prefsManager = prefsManager,
        inputStream = ByteArrayInputStream(evilZip.toByteArray()),
        mode = RestoreMode.REPLACE_ALL
      )
      fail("Expected SecurityException for Zip-Slip archive")
    } catch (_: SecurityException) {
      // Expected
    }

    // Existing database must remain untouched
    val booksAfter = dao.getAllBooksOnce()
    assertEquals(1, booksAfter.size)
    assertEquals("重要藏书", booksAfter.first().title)

    // Invalid non-backup content must also throw IllegalArgumentException
    try {
      BackupManager.inspectBackup(ByteArrayInputStream("plain random text".toByteArray()))
      fail("Expected IllegalArgumentException for invalid file")
    } catch (_: IllegalArgumentException) {
      // Expected
    }
  }

  @Test
  fun `restore confirmation dialog shows backup summary and returns selected mode`() {
    var chosenMode: RestoreMode? = null
    val preview = BackupPreview(
      schemaVersion = 2,
      isLegacyJson = false,
      exportedAt = 1700000000000L,
      bookCount = 6,
      chapterCount = 128,
      bookmarkCount = 9,
      sessionCount = 42,
      fontCount = 2,
      epubImageCount = 15,
      hasWatermark = true
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        BackupRestoreConfirmDialog(
          preview = preview,
          dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()),
          onDismiss = {},
          onConfirm = { chosenMode = it }
        )
      }
    }

    composeTestRule.onNodeWithText("确认恢复整包备份").assertIsDisplayed()
    composeTestRule.onNodeWithText("6 本书 · 128 章节 · 9 条书签").assertIsDisplayed()
    composeTestRule.onNodeWithTag("restore_mode_merge").performClick()
    composeTestRule.onNodeWithTag("confirm_restore_button").performClick()

    assertEquals(RestoreMode.MERGE, chosenMode)
  }

  @Test
  fun `exportFullBackup writes manifest json as first zip entry and supports legacy manifest-last restore`() = runBlocking {
    val dao = database.bookDao()
    val bookId = dao.insertBook(
      BookEntity(
        title = "清单前置测试书",
        author = "测试作者",
        format = "TXT",
        coverImageData = byteArrayOf(1, 2, 3, 4),
        totalCharacters = 120
      )
    )
    dao.insertChapters(
      listOf(
        ChapterEntity(bookId = bookId, chapterIndex = 0, title = "第一章", content = "正文内容一", characterCount = 5),
        ChapterEntity(bookId = bookId, chapterIndex = 1, title = "第二章", content = "正文内容二", characterCount = 5)
      )
    )

    val manifestFirstOut = ByteArrayOutputStream()
    val exportResult = BackupManager.exportFullBackup(
      context = context,
      database = database,
      settings = ReaderSettings(fontSizeSp = 19f),
      profile = UserProfile(nickname = "前置测试"),
      outputStream = manifestFirstOut
    )
    val manifestFirstBytes = manifestFirstOut.toByteArray()

    // 1. First ZIP entry MUST be manifest.json
    java.util.zip.ZipInputStream(ByteArrayInputStream(manifestFirstBytes)).use { zis ->
      val firstEntry = zis.nextEntry
      assertNotNull("Exported ZIP must have at least one entry", firstEntry)
      assertEquals("manifest.json must be written as the first ZIP entry", "manifest.json", firstEntry!!.name)
    }

    // 2. Preview counts must match BackupExportResult
    val preview = BackupManager.inspectBackup(ByteArrayInputStream(manifestFirstBytes))
    assertEquals(exportResult.bookCount, preview.bookCount)
    assertEquals(exportResult.chapterCount, preview.chapterCount)
    assertEquals(exportResult.fontCount, preview.fontCount)
    assertEquals(exportResult.epubImageCount, preview.epubImageCount)
    assertEquals(exportResult.pdfBookCount, preview.pdfBookCount)
    assertEquals(exportResult.hasWatermark, preview.hasWatermark)

    // 3. Repackage the exact same entries with manifest.json placed LAST to verify legacy compatibility
    val entries = linkedMapOf<String, ByteArray>()
    java.util.zip.ZipInputStream(ByteArrayInputStream(manifestFirstBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          entries[entry.name] = zis.readBytes()
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }
    val manifestLastOut = ByteArrayOutputStream()
    ZipOutputStream(manifestLastOut).use { zos ->
      entries.filterKeys { it != "manifest.json" }.forEach { (name, data) ->
        zos.putNextEntry(ZipEntry(name))
        zos.write(data)
        zos.closeEntry()
      }
      zos.putNextEntry(ZipEntry("manifest.json"))
      zos.write(entries.getValue("manifest.json"))
      zos.closeEntry()
    }
    val manifestLastBytes = manifestLastOut.toByteArray()

    java.util.zip.ZipInputStream(ByteArrayInputStream(manifestLastBytes)).use { zis ->
      val firstEntry = zis.nextEntry
      assertNotNull(firstEntry)
      assertFalse("Legacy fixture must not have manifest.json first", firstEntry!!.name == "manifest.json")
    }

    val legacyPreview = BackupManager.inspectBackup(ByteArrayInputStream(manifestLastBytes))
    assertEquals(1, legacyPreview.bookCount)
    assertEquals(2, legacyPreview.chapterCount)

    // Wipe DB and verify legacy manifest-last archive still restores cleanly
    dao.deleteAllChapters()
    dao.deleteAllBooks()
    val restoreResult = BackupManager.restoreFullBackup(
      context = context,
      database = database,
      prefsManager = prefsManager,
      inputStream = ByteArrayInputStream(manifestLastBytes),
      mode = RestoreMode.REPLACE_ALL
    )
    assertEquals(1, restoreResult.restoredBooks)
    assertEquals(2, restoreResult.restoredChapters)
    assertEquals("清单前置测试书", dao.getAllBooksOnce().single().title)
  }
}
