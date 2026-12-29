package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.backup.RestoreMode
import com.example.data.AppDatabase
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.DatabaseMigrations
import com.example.data.HighlightEntity
import com.example.parser.CbzComicParser
import com.example.parser.EpubParser
import com.example.preferences.ChineseConversionMode
import com.example.preferences.PinSecurityManager
import com.example.preferences.PreferencesManager
import com.example.preferences.PrivacyLockConfig
import com.example.preferences.ReaderSettings
import com.example.preferences.TapZonePreset
import com.example.preferences.UserProfile
import com.example.reader.engine.ChineseScriptConverter
import com.example.reader.engine.StyledReaderBlock
import com.example.ui.components.HighlightActionSheetContent
import com.example.ui.components.PrivacyLockOverlay
import com.example.ui.components.ReaderSearchSheetContent
import com.example.ui.components.ReaderStatusBar
import com.example.ui.components.resolveTapZoneAction
import com.example.ui.components.splitIntoSelectableSentences
import com.example.ui.screens.TocBottomSheetContent
import com.example.ui.screens.buildStyledBlocks
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.BookSearchHit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ReaderEssentialFeaturesTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var prefsManager: PreferencesManager
  private val tempDirs = mutableListOf<File>()

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
      .build()
    prefsManager = PreferencesManager(context)
    prefsManager.savePrivacyLockConfig(PrivacyLockConfig())
  }

  @After
  fun tearDown() {
    database.close()
    tempDirs.forEach { it.deleteRecursively() }
    tempDirs.clear()
    context.deleteDatabase("migration_v1_to_v2_test.db")
  }

  @Test
  fun `room migration 1 to 2 preserves existing books and enables highlights with cascade delete`() = runBlocking {
    val dbName = "migration_v1_to_v2_test.db"
    context.deleteDatabase(dbName)
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    // Create an authentic v1 database matching AppDatabase v1 schema
    SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
      sqlite.version = 1
      sqlite.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `books` (
          `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          `title` TEXT NOT NULL,
          `author` TEXT NOT NULL,
          `format` TEXT NOT NULL,
          `coverColorHex` TEXT NOT NULL,
          `coverPattern` TEXT NOT NULL,
          `coverImageData` BLOB,
          `totalCharacters` INTEGER NOT NULL,
          `currentChapterIndex` INTEGER NOT NULL,
          `currentScrollOffset` INTEGER NOT NULL,
          `createdAt` INTEGER NOT NULL,
          `lastReadAt` INTEGER NOT NULL,
          `category` TEXT NOT NULL,
          `isFavorite` INTEGER NOT NULL
        )
        """.trimIndent()
      )
      sqlite.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `chapters` (
          `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          `bookId` INTEGER NOT NULL,
          `chapterIndex` INTEGER NOT NULL,
          `title` TEXT NOT NULL,
          `content` TEXT NOT NULL,
          `characterCount` INTEGER NOT NULL,
          FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_bookId_chapterIndex` ON `chapters` (`bookId`, `chapterIndex`)")
      sqlite.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `bookmarks` (
          `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          `bookId` INTEGER NOT NULL,
          `chapterIndex` INTEGER NOT NULL,
          `chapterTitle` TEXT NOT NULL,
          `snippet` TEXT NOT NULL,
          `scrollOffset` INTEGER NOT NULL,
          `createdAt` INTEGER NOT NULL,
          FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId` ON `bookmarks` (`bookId`)")
      sqlite.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `reading_sessions` (
          `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          `bookId` INTEGER NOT NULL,
          `bookTitle` TEXT NOT NULL,
          `startTimeMillis` INTEGER NOT NULL,
          `endTimeMillis` INTEGER NOT NULL,
          `durationSeconds` INTEGER NOT NULL,
          `charactersRead` INTEGER NOT NULL
        )
        """.trimIndent()
      )
      sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_startTimeMillis` ON `reading_sessions` (`startTimeMillis`)")
      sqlite.execSQL(
        """
        INSERT INTO `books` (`id`, `title`, `author`, `format`, `coverColorHex`, `coverPattern`,
          `totalCharacters`, `currentChapterIndex`, `currentScrollOffset`, `createdAt`, `lastReadAt`,
          `category`, `isFavorite`)
        VALUES (1, '旧版长篇', '陈老', 'TXT', '#1E293B', 'CLASSIC', 5000, 2, 120, 1700000000000, 1700000005000, '默认书架', 1)
        """.trimIndent()
      )
      sqlite.execSQL(
        """
        INSERT INTO `chapters` (`id`, `bookId`, `chapterIndex`, `title`, `content`, `characterCount`)
        VALUES (10, 1, 0, '第一章 启程', '山雨欲来风满楼。', 8)
        """.trimIndent()
      )
    }

    // Open with Room v2 + MIGRATION_1_2
    val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
      .allowMainThreadQueries()
      .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
      .build()

    try {
      val dao = migratedDb.bookDao()
      val books = dao.getAllBooksOnce()
      assertEquals(1, books.size)
      assertEquals("旧版长篇", books[0].title)
      assertFalse("Migrated books should default isPinned to false", books[0].isPinned)

      // Insert highlight and verify CRUD + cascade delete
      val hlId = dao.insertHighlight(
        HighlightEntity(
          bookId = 1L,
          chapterIndex = 0,
          chapterTitle = "第一章 启程",
          startOffset = 0,
          endOffset = 8,
          selectedText = "山雨欲来风满楼。",
          note = "经典名句",
          colorHex = "#FDE68A"
        )
      )
      assertTrue(hlId > 0L)
      val savedHighlights = dao.getHighlightsForBookOnce(1L)
      assertEquals(1, savedHighlights.size)
      assertEquals("经典名句", savedHighlights[0].note)

      // Deleting the book cascades to its highlights
      dao.deleteBook(books[0])
      assertTrue(dao.getHighlightsForBookOnce(1L).isEmpty())
    } finally {
      migratedDb.close()
    }
  }

  @Test
  fun `backup round trip preserves highlights pinned state shelf groups and excludes pin secrets`() = runBlocking {
    val dao = database.bookDao()

    // Configure PIN lock (must NEVER be exported in backup archive)
    val salt = PinSecurityManager.generateSaltHex()
    prefsManager.savePrivacyLockConfig(
      PrivacyLockConfig(
        enabled = true,
        biometricEnabled = true,
        pinSalt = salt,
        pinHash = PinSecurityManager.hashPin("2580", salt)
      )
    )

    val customSettings = ReaderSettings(
      paragraphSpacingDp = 18f,
      useSystemBrightness = false,
      readerBrightness = 0.42f,
      keepScreenOnMinutes = 10,
      fullScreenImmersive = true,
      showBottomStatusBar = true,
      showStatusBarTime = true,
      showStatusBarBattery = false,
      showStatusBarPage = true,
      showStatusBarProgress = true,
      chineseConversionMode = ChineseConversionMode.TO_SIMPLIFIED,
      tapZonePreset = TapZonePreset.LEFT_HAND_NEXT,
      autoScrollSpeed = 5.5f,
      autoPageIntervalSec = 12,
      customShelfGroups = listOf("玄幻精选", "历史社科")
    )
    val profile = UserProfile()
    prefsManager.saveSettings(customSettings)
    prefsManager.saveProfile(profile)

    val bookId = dao.insertBook(
      BookEntity(
        title = "星海浮沉",
        author = "南山",
        format = "TXT",
        category = "玄幻精选",
        isPinned = true,
        totalCharacters = 200
      )
    )
    dao.insertChapters(
      listOf(ChapterEntity(bookId = bookId, chapterIndex = 0, title = "第一章", content = "星河璀璨，风起青萍。"))
    )
    dao.insertHighlight(
      HighlightEntity(
        bookId = bookId,
        chapterIndex = 0,
        chapterTitle = "第一章",
        startOffset = 0,
        endOffset = 5,
        selectedText = "星河璀璨，",
        note = "开篇意境很棒",
        colorHex = "#BBF7D0"
      )
    )

    val backupBytes = ByteArrayOutputStream()
    val exportSummary = BackupManager.exportFullBackup(context, database, customSettings, profile, backupBytes)
    assertEquals(1, exportSummary.bookCount)
    assertEquals(1, exportSummary.highlightCount)

    // Verify exported JSON entries NEVER contain PIN salt, PIN hash, or raw PIN
    val prefsJson = extractZipEntryAsText(backupBytes.toByteArray(), "preferences.json")
    val libraryJson = extractZipEntryAsText(backupBytes.toByteArray(), "library.json")
    val manifestJson = extractZipEntryAsText(backupBytes.toByteArray(), "manifest.json")
    assertNotNull(prefsJson)
    assertNotNull(libraryJson)
    assertNotNull(manifestJson)
    val allExportedJson = listOf(prefsJson!!, libraryJson!!, manifestJson!!).joinToString("\n")
    assertFalse("Backup must never leak pinSalt", allExportedJson.contains("pinSalt"))
    assertFalse("Backup must never leak pinHash", allExportedJson.contains("pinHash"))
    assertFalse("Backup must never leak salt hex", allExportedJson.contains(salt))

    // Wipe DB & reset preferences, then restore
    dao.deleteAllBooks()
    prefsManager.saveSettings(ReaderSettings())

    val restoreSummary = BackupManager.restoreFullBackup(
      context = context,
      database = database,
      prefsManager = prefsManager,
      inputStream = ByteArrayInputStream(backupBytes.toByteArray()),
      mode = RestoreMode.REPLACE_ALL
    )
    assertEquals(1, restoreSummary.restoredBooks)
    assertEquals(1, restoreSummary.restoredHighlights)

    val restoredBooks = dao.getAllBooksOnce()
    assertEquals(1, restoredBooks.size)
    assertTrue(restoredBooks[0].isPinned)
    assertEquals("玄幻精选", restoredBooks[0].category)

    val restoredHighlights = dao.getHighlightsForBookOnce(restoredBooks[0].id)
    assertEquals(1, restoredHighlights.size)
    assertEquals("开篇意境很棒", restoredHighlights[0].note)
    assertEquals("#BBF7D0", restoredHighlights[0].colorHex)

    val restoredSettings = prefsManager.loadSettings()
    assertEquals(18f, restoredSettings.paragraphSpacingDp, 0.01f)
    assertEquals(false, restoredSettings.useSystemBrightness)
    assertEquals(0.42f, restoredSettings.readerBrightness, 0.01f)
    assertEquals(10, restoredSettings.keepScreenOnMinutes)
    assertEquals(true, restoredSettings.fullScreenImmersive)
    assertEquals(false, restoredSettings.showStatusBarBattery)
    assertEquals(ChineseConversionMode.TO_SIMPLIFIED, restoredSettings.chineseConversionMode)
    assertEquals(TapZonePreset.LEFT_HAND_NEXT, restoredSettings.tapZonePreset)
    assertEquals(5.5f, restoredSettings.autoScrollSpeed, 0.01f)
    assertEquals(12, restoredSettings.autoPageIntervalSec)
    assertEquals(listOf("玄幻精选", "历史社科"), restoredSettings.customShelfGroups)
  }

  @Test
  fun `chinese script converter converts traditional simplified and preserves original`() {
    val trad = "閱讀書籍與筆記，讓風雲際會於書架之間。"
    val simp = ChineseScriptConverter.convert(trad, ChineseConversionMode.TO_SIMPLIFIED)
    assertEquals("阅读书籍与笔记，让风云际会于书架之间。", simp)

    val backToTrad = ChineseScriptConverter.convert("阅读书籍", ChineseConversionMode.TO_TRADITIONAL)
    assertEquals("閱讀書籍", backToTrad)

    assertEquals(trad, ChineseScriptConverter.convert(trad, ChineseConversionMode.ORIGINAL))
  }

  @Test
  fun `cbz comic parser sorts pages naturally extracts cover and blocks zip slip`() {
    val outDir = File(context.cacheDir, "cbz_test_${System.nanoTime()}").apply { mkdirs() }
    tempDirs.add(outDir)

    val pngBytes = createTinyPngBytes()
    val zipOut = ByteArrayOutputStream()
    ZipOutputStream(zipOut).use { zos ->
      // Intentionally write out of natural order: page_10 before page_2 before page_1
      listOf("ch1/page_10.png", "ch1/page_2.png", "ch1/page_1.png", "__MACOSX/._page_1.png").forEach { name ->
        zos.putNextEntry(ZipEntry(name))
        zos.write(pngBytes)
        zos.closeEntry()
      }
    }

    val parsed = CbzComicParser.parse(
      inputStream = ByteArrayInputStream(zipOut.toByteArray()),
      filename = "星际漫游.cbz",
      imageOutputDir = outDir
    )
    assertEquals("CBZ_COMIC", parsed.format)
    assertEquals("星际漫游", parsed.title)
    assertEquals(3, parsed.chapters.size)
    assertNotNull("Page 1 thumbnail cover should be generated", parsed.coverImageData)
    // Verify cbz_0002 (page_1) was sorted ahead of cbz_0001 (page_2) and cbz_0000 (page_10)
    assertTrue(parsed.chapters[0].content.contains("cbz_0002.png"))
    assertTrue(parsed.chapters[1].content.contains("cbz_0001.png"))
    assertTrue(parsed.chapters[2].content.contains("cbz_0000.png"))

    // Zip Slip attack must be rejected with SecurityException
    val evilZip = ByteArrayOutputStream()
    ZipOutputStream(evilZip).use { zos ->
      zos.putNextEntry(ZipEntry("../evil_escape.png"))
      zos.write(pngBytes)
      zos.closeEntry()
    }
    val evilOutDir = File(context.cacheDir, "cbz_evil_${System.nanoTime()}").apply { mkdirs() }
    tempDirs.add(evilOutDir)
    try {
      CbzComicParser.parse(ByteArrayInputStream(evilZip.toByteArray()), "evil.cbz", evilOutDir)
      fail("Expected SecurityException on Zip Slip entry")
    } catch (_: SecurityException) {
      // Expected
    }
  }

  @Test
  fun `pin security manager uses unique salts and verifies valid pins safely`() {
    assertTrue(PinSecurityManager.isValidPinFormat("1234"))
    assertTrue(PinSecurityManager.isValidPinFormat("987654"))
    assertFalse(PinSecurityManager.isValidPinFormat("123"))
    assertFalse(PinSecurityManager.isValidPinFormat("1234567"))
    assertFalse(PinSecurityManager.isValidPinFormat("12ab"))

    val salt1 = PinSecurityManager.generateSaltHex()
    val salt2 = PinSecurityManager.generateSaltHex()
    assertNotEquals(salt1, salt2)

    val hash = PinSecurityManager.hashPin("4826", salt1)
    assertTrue(PinSecurityManager.verifyPin("4826", salt1, hash))
    assertFalse(PinSecurityManager.verifyPin("4825", salt1, hash))
    assertFalse(PinSecurityManager.verifyPin("4826", salt2, hash))
  }

  @Test
  fun `tap zone presets sentence splitter and styled blocks highlight spans work accurately`() {
    // Standard preset: left=-1, center=0, right=+1
    assertEquals(-1, resolveTapZoneAction(0.10f, TapZonePreset.STANDARD))
    assertEquals(0, resolveTapZoneAction(0.50f, TapZonePreset.STANDARD))
    assertEquals(1, resolveTapZoneAction(0.90f, TapZonePreset.STANDARD))

    // Left-hand next preset: both left & right=+1, center=0
    assertEquals(1, resolveTapZoneAction(0.10f, TapZonePreset.LEFT_HAND_NEXT))
    assertEquals(0, resolveTapZoneAction(0.50f, TapZonePreset.LEFT_HAND_NEXT))
    assertEquals(1, resolveTapZoneAction(0.90f, TapZonePreset.LEFT_HAND_NEXT))

    // Swapped preset: left=+1, center=0, right=-1
    assertEquals(1, resolveTapZoneAction(0.10f, TapZonePreset.SWAPPED))
    assertEquals(0, resolveTapZoneAction(0.50f, TapZonePreset.SWAPPED))
    assertEquals(-1, resolveTapZoneAction(0.90f, TapZonePreset.SWAPPED))

    // Disabled tap-to-turn always returns 0
    assertEquals(0, resolveTapZoneAction(0.10f, TapZonePreset.STANDARD, tapToTurnEnabled = false))

    // Sentence splitting
    val sentences = splitIntoSelectableSentences("第一句很短。第二句带感叹！第三句呢？")
    assertEquals(3, sentences.size)
    assertEquals("第一句很短。", sentences[0].text)
    assertEquals("第二句带感叹！", sentences[1].text)
    assertEquals("第三句呢？", sentences[2].text)

    // buildStyledBlocks splits paragraphs, applies Chinese conversion, and attaches highlight background span
    val hl = HighlightEntity(
      id = 1L,
      bookId = 1L,
      chapterIndex = 0,
      chapterTitle = "第一章",
      startOffset = 0,
      endOffset = 6,
      selectedText = "閱讀書籍。",
      note = "",
      colorHex = "#FDE68A"
    )
    val blocks = buildStyledBlocks(
      rawContent = "閱讀書籍。\n第二段正文。",
      settings = ReaderSettings(
        paragraphIndentEnabled = false,
        chineseConversionMode = ChineseConversionMode.TO_SIMPLIFIED
      ),
      chapterHighlights = listOf(hl)
    )
    assertEquals(2, blocks.size)
    val firstTextBlock = blocks[0] as StyledReaderBlock.Text
    assertEquals("阅读书籍。", firstTextBlock.content.text)
    assertTrue(
      "Expected highlight background span on first paragraph",
      firstTextBlock.content.spanStyles.any { it.item.background != Color.Unspecified }
    )
  }

  @Test
  fun `privacy lock overlay rejects wrong pin and unlocks on correct pin`() {
    var unlocked = false
    composeTestRule.setContent {
      ReaderLifeTheme {
        PrivacyLockOverlay(
          biometricEnabled = false,
          onVerifyPin = { it == "1234" },
          onUnlocked = { unlocked = true }
        )
      }
    }

    composeTestRule.onNodeWithTag("privacy_lock_overlay").assertIsDisplayed()

    // Enter wrong 4-digit PIN and submit
    listOf("9", "9", "9", "9").forEach { digit ->
      composeTestRule.onNodeWithTag("pin_key_$digit").performClick()
    }
    composeTestRule.onNodeWithTag("pin_confirm_button").performClick()
    composeTestRule.onNodeWithTag("privacy_lock_error").assertIsDisplayed()
    assertFalse(unlocked)

    // Enter correct 4-digit PIN (auto-unlocks)
    listOf("1", "2", "3", "4").forEach { digit ->
      composeTestRule.onNodeWithTag("pin_key_$digit").performClick()
    }
    assertTrue(unlocked)
  }

  @Test
  fun `highlight action sheet selects sentences saves note and search sheet jumps to hit`() {
    var savedSelected = ""
    var savedNote = ""
    var savedColor = ""
    composeTestRule.setContent {
      ReaderLifeTheme {
        HighlightActionSheetContent(
          paragraphText = "明月出天山。苍茫云海间。",
          paragraphStartOffset = 100,
          existingHighlight = null,
          onSave = { _, _, text, color, note, _ ->
            savedSelected = text
            savedColor = color
            savedNote = note
          },
          onDelete = {},
          onCopied = {},
          onDismiss = {}
        )
      }
    }

    composeTestRule.onNodeWithTag("highlight_action_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_sentence_0").performClick()
    composeTestRule.onNodeWithTag("highlight_color_1").performClick()
    composeTestRule.onNodeWithTag("highlight_note_input").performTextInput("壮阔边塞诗")
    composeTestRule.onNodeWithTag("highlight_save_button").performClick()

    assertEquals("明月出天山。", savedSelected)
    assertEquals("#BBF7D0", savedColor)
    assertEquals("壮阔边塞诗", savedNote)
  }

  @Test
  fun `reader search sheet displays hits and triggers jump callback`() {
    var jumpedHit: BookSearchHit? = null
    val sampleHit = BookSearchHit(
      chapterIndex = 3,
      chapterTitle = "第四章 风起",
      charOffset = 42,
      snippet = "那一夜，风起青萍之末，星光洒落。",
      matchStartInSnippet = 4,
      matchLength = 2
    )
    composeTestRule.setContent {
      ReaderLifeTheme {
        ReaderSearchSheetContent(
          bookTitle = "长歌行",
          onSearch = { q -> if (q == "风起") listOf(sampleHit) else emptyList() },
          onSelectHit = { jumpedHit = it },
          onClose = {}
        )
      }
    }

    composeTestRule.onNodeWithTag("reader_search_input").performTextInput("风起")
    composeTestRule.mainClock.advanceTimeBy(300)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("reader_search_hit_0").assertIsDisplayed().performClick()
    assertEquals(3, jumpedHit?.chapterIndex)
    assertEquals(42, jumpedHit?.charOffset)
  }

  @Test
  fun `reader status bar and toc notes tab render all requested indicators`() {
    var exportedMarkdown: Boolean? = null
    val sampleHighlight = HighlightEntity(
      id = 7L,
      bookId = 1L,
      chapterIndex = 0,
      chapterTitle = "第一章 序幕",
      startOffset = 0,
      endOffset = 10,
      selectedText = "春风得意马蹄疾",
      note = "令人振奋",
      colorHex = "#FDE68A"
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        androidx.compose.foundation.layout.Column {
          ReaderStatusBar(
            chapterTitle = "第一章 序幕",
            pageText = "2 / 5",
            bookProgressPercent = 40,
            textColor = Color.Black,
            horizontalPadding = 16.dp,
            showTime = true,
            showBattery = true,
            showPage = true,
            showProgress = true
          )
          TocBottomSheetContent(
            chapters = listOf(com.example.data.ChapterSummary(id = 1L, bookId = 1L, chapterIndex = 0, title = "第一章 序幕", characterCount = 2)),
            currentChapterIndex = 0,
            bookmarks = emptyList(),
            highlights = listOf(sampleHighlight),
            onSelectChapter = {},
            onSelectBookmark = {},
            onDeleteBookmark = {},
            onExportNotes = { exportedMarkdown = it }
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("reader_bottom_status_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("status_bar_time").assertIsDisplayed()
    composeTestRule.onNodeWithTag("status_bar_page").assertIsDisplayed()
    composeTestRule.onNodeWithTag("status_bar_progress").assertIsDisplayed()

    // Switch to 3rd tab (笔记)
    composeTestRule.onNodeWithTag("toc_tab_2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("toc_note_card_7").assertIsDisplayed()
    composeTestRule.onNodeWithText("令人振奋").assertIsDisplayed()
    composeTestRule.onNodeWithTag("export_notes_md_button").assertIsDisplayed().performClick()
    assertEquals(true, exportedMarkdown)
  }

  @Test
  fun `streaming epub comic parser writes images to disk with zero heap retention and prunes orphans`() {
    val outDir = File(context.cacheDir, "epub_stream_${System.nanoTime()}").apply { mkdirs() }
    tempDirs.add(outDir)

    val pageCount = 60
    val pngBytes = createTinyPngBytes()
    val zipOut = ByteArrayOutputStream()
    ZipOutputStream(zipOut).use { zos ->
      zos.putNextEntry(ZipEntry("META-INF/container.xml"))
      zos.write(
        """
        <?xml version="1.0"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()

      val manifestItems = StringBuilder()
      val spineItems = StringBuilder()
      manifestItems.append("""<item id="cover-img" href="images/cover.png" media-type="image/png" properties="cover-image"/>""")
      for (i in 1..pageCount) {
        manifestItems.append("""<item id="p$i" href="text/p$i.xhtml" media-type="application/xhtml+xml"/>""")
        manifestItems.append("""<item id="img$i" href="images/p$i.png" media-type="image/png"/>""")
        spineItems.append("""<itemref idref="p$i"/>""")
      }

      zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
      zos.write(
        """
        <?xml version="1.0" encoding="utf-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>超大图集漫画</dc:title>
            <dc:creator>画师甲</dc:creator>
            <meta property="rendition:layout">pre-paginated</meta>
          </metadata>
          <manifest>$manifestItems</manifest>
          <spine>$spineItems</spine>
        </package>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()

      // Cover image + unreferenced orphan image + 60 comic pages
      zos.putNextEntry(ZipEntry("OEBPS/images/cover.png"))
      zos.write(pngBytes)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/images/unused_orphan.png"))
      zos.write(pngBytes)
      zos.closeEntry()

      for (i in 1..pageCount) {
        zos.putNextEntry(ZipEntry("OEBPS/images/p$i.png"))
        zos.write(pngBytes)
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("OEBPS/text/p$i.xhtml"))
        zos.write(
          """<html><body><img src="../images/p$i.png" alt="第${i}页"/></body></html>""".toByteArray()
        )
        zos.closeEntry()
      }
    }

    val parsed = EpubParser.parse(
      inputStream = ByteArrayInputStream(zipOut.toByteArray()),
      filename = "huge_comic.epub",
      imageOutputDir = outDir
    )

    assertEquals("EPUB_COMIC", parsed.format)
    assertEquals("超大图集漫画", parsed.title)
    assertEquals(pageCount, parsed.chapters.size)
    assertEquals(pageCount, parsed.extractedImageCount)
    assertTrue("Streaming disk mode must keep extractedImages map empty to avoid OOM", parsed.extractedImages.isEmpty())
    assertNotNull("Compact cover thumbnail should be generated", parsed.coverImageData)
    assertTrue("Cover thumbnail must stay compact for SQLite CursorWindow", (parsed.coverImageData?.size ?: Int.MAX_VALUE) <= 200 * 1024)
    val filesOnDisk = outDir.listFiles()?.toList().orEmpty()
    assertEquals("Only referenced 60 page images should remain on disk after pruning cover/orphan", pageCount, filesOnDisk.size)
  }

  @Test
  fun `epub parser rejects zip slip path traversal entries`() {
    val outDir = File(context.cacheDir, "epub_evil_${System.nanoTime()}").apply { mkdirs() }
    tempDirs.add(outDir)

    val evilZip = ByteArrayOutputStream()
    ZipOutputStream(evilZip).use { zos ->
      zos.putNextEntry(ZipEntry("../../escape.png"))
      zos.write(createTinyPngBytes())
      zos.closeEntry()
    }

    try {
      EpubParser.parse(ByteArrayInputStream(evilZip.toByteArray()), "evil.epub", imageOutputDir = outDir)
      fail("Expected SecurityException for Zip Slip entry in EPUB")
    } catch (_: SecurityException) {
      // Expected
    }
  }

  private fun createTinyPngBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun extractZipEntryAsText(zipBytes: ByteArray, entryName: String): String? {
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (entry.name == entryName) {
          return zis.readBytes().toString(Charsets.UTF_8)
        }
        entry = zis.nextEntry
      }
    }
    return null
  }
}
