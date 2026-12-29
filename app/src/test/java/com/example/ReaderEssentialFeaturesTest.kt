package com.example

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.hardware.biometrics.BiometricManager
import android.text.InputType
import android.view.KeyEvent as AndroidKeyEvent
import android.view.inputmethod.EditorInfo
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.awaitCancellation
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
import com.example.preferences.AppUiStyle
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
import com.example.ui.components.PinSetupDialogContent
import com.example.ui.components.PrivacyLockOverlay
import com.example.ui.components.ReaderSearchSheetContent
import com.example.ui.components.ReaderStatusBar
import com.example.ui.components.resolveTapZoneAction
import com.example.ui.components.splitIntoSelectableSentences
import com.example.ui.screens.TocBottomSheetContent
import com.example.ui.screens.buildStyledBlocks
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.BookSearchHit
import com.example.viewmodel.ReaderViewModel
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
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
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

    // Enter correct 4-digit PIN: must NOT auto-unlock before explicit confirmation
    listOf("1", "2", "3", "4").forEach { digit ->
      composeTestRule.onNodeWithTag("pin_key_$digit").performClick()
    }
    composeTestRule.waitForIdle()
    assertFalse("PIN must not auto-unlock without explicit confirmation", unlocked)

    // Explicit confirm unlocks
    composeTestRule.onNodeWithTag("pin_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(unlocked)
  }

  @Test
  fun `reader life app isolates background screens from semantics tree while locked`() {
    val salt = PinSecurityManager.generateSaltHex()
    prefsManager.savePrivacyLockConfig(
      PrivacyLockConfig(
        enabled = true,
        biometricEnabled = false,
        pinSalt = salt,
        pinHash = PinSecurityManager.hashPin("2468", salt)
      )
    )
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = ReaderViewModel(app)

    composeTestRule.setContent {
      ReaderLifeTheme {
        ReaderLifeApp(viewModel = viewModel)
      }
    }

    // While locked, only PrivacyLockOverlay is composed; background nav/bookshelf nodes must not exist
    composeTestRule.onNodeWithTag("privacy_lock_overlay").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_bookshelf").assertDoesNotExist()
    composeTestRule.onNodeWithTag("nav_tab_stats").assertDoesNotExist()
    composeTestRule.onNodeWithTag("nav_tab_settings").assertDoesNotExist()

    // Unlock with configured PIN via explicit confirm -> overlay disappears and background tabs mount
    listOf("2", "4", "6", "8").forEach { digit ->
      composeTestRule.onNodeWithTag("pin_key_$digit").performClick()
    }
    composeTestRule.onNodeWithTag("pin_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      composeTestRule.onAllNodesWithTag("privacy_lock_overlay").fetchSemanticsNodes().isEmpty()
    }
    composeTestRule.onNodeWithTag("privacy_lock_overlay").assertDoesNotExist()
    composeTestRule.onNodeWithTag("nav_tab_bookshelf").assertIsDisplayed()
  }

  @Test
  fun `privacy lock overlay updates pin dots semantics and exposes assertive live error region`() {
    composeTestRule.setContent {
      ReaderLifeTheme {
        PrivacyLockOverlay(
          biometricEnabled = false,
          onVerifyPin = { it == "1234" },
          onUnlocked = {}
        )
      }
    }

    // Verify polite live region and initial 0-digit content description on privacy_pin_dots
    val dotsNode = composeTestRule.onNodeWithTag("privacy_pin_dots")
    dotsNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    dotsNode.assertContentDescriptionContains("已输入 0 位", substring = true)

    composeTestRule.onNodeWithTag("pin_key_1").performClick()
    dotsNode.assertContentDescriptionContains("已输入 1 位", substring = true)

    composeTestRule.onNodeWithTag("pin_key_2").performClick()
    dotsNode.assertContentDescriptionContains("已输入 2 位", substring = true)

    composeTestRule.onNodeWithTag("pin_backspace_button").performClick()
    dotsNode.assertContentDescriptionContains("已输入 1 位", substring = true)

    // Verify assertive live region on privacy_lock_error and repeated identical error handling
    val errorNode = composeTestRule.onNodeWithTag("privacy_lock_error")
    errorNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))

    composeTestRule.onNodeWithTag("pin_confirm_button").performClick()
    composeTestRule.waitForIdle()
    errorNode.assertTextEquals("请输入 4-6 位数字密码")

    // Consecutive identical error submission still resolves to the error message cleanly
    composeTestRule.onNodeWithTag("pin_confirm_button").performClick()
    composeTestRule.waitForIdle()
    errorNode.assertTextEquals("请输入 4-6 位数字密码")
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun `privacy lock overlay supports hardware keyboard digits numpad backspace enter and ignores repeats`() {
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

    val overlay = composeTestRule.onNodeWithTag("privacy_lock_overlay")
    val dots = composeTestRule.onNodeWithTag("privacy_pin_dots")

    // Enter digits via top-row & NumPad keys, delete with Backspace, submit wrong PIN with Enter
    overlay.performKeyInput {
      pressKey(Key.Nine)
      pressKey(Key.NumPad8)
      pressKey(Key.Seven)
      pressKey(Key.Backspace)
    }
    dots.assertContentDescriptionContains("已输入 2 位", substring = true)

    // Repeated KeyDown (repeatCount > 0) and KeyUp must not append extra digits
    overlay.performKeyPress(
      KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_6, 1))
    )
    overlay.performKeyPress(
      KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_6, 0))
    )
    dots.assertContentDescriptionContains("已输入 2 位", substring = true)

    // Complete wrong 4-digit PIN and press Enter -> shows error
    overlay.performKeyInput {
      pressKey(Key.Six)
      pressKey(Key.Five)
      pressKey(Key.Enter)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("privacy_lock_error").assertTextEquals("密码不正确，请重试")
    assertFalse(unlocked)

    // Enter correct 4-digit PIN via hardware keyboard (mix of top-row and NumPad):
    // must NOT auto-unlock before pressing Enter
    overlay.performKeyInput {
      pressKey(Key.One)
      pressKey(Key.NumPad2)
      pressKey(Key.Three)
      pressKey(Key.NumPad4)
    }
    composeTestRule.waitForIdle()
    assertFalse("Hardware keyboard entry must require Enter to submit", unlocked)

    overlay.performKeyInput {
      pressKey(Key.Enter)
    }
    composeTestRule.waitForIdle()
    assertTrue(unlocked)
  }

  @Test
  fun `privacy lock keypad coordinates remain stable across 3 to 4 digits when submit button appears`() {
    val biometricManager = context.getSystemService(BiometricManager::class.java)
    if (biometricManager != null) {
      Shadow.extract<ShadowBiometricManager>(biometricManager).setCanAuthenticate(true)
    }

    composeTestRule.setContent {
      ReaderLifeTheme {
        PrivacyLockOverlay(
          biometricEnabled = true,
          onVerifyPin = { it == "123456" },
          onUnlocked = {}
        )
      }
    }

    // Enter 3 digits (pin_submit_button is hidden)
    listOf("9", "8", "7").forEach { digit ->
      composeTestRule.onNodeWithTag("pin_key_$digit").performClick()
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pin_submit_button").assertDoesNotExist()
    val key1BoundsAt3 = composeTestRule.onNodeWithTag("pin_key_1").getBoundsInRoot()
    val key0BoundsAt3 = composeTestRule.onNodeWithTag("pin_key_0").getBoundsInRoot()

    // Enter 4th non-matching digit (pin_submit_button appears inside reserved 52dp slot)
    composeTestRule.onNodeWithTag("pin_key_6").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pin_submit_button").assertIsDisplayed()
    val key1BoundsAt4 = composeTestRule.onNodeWithTag("pin_key_1").getBoundsInRoot()
    val key0BoundsAt4 = composeTestRule.onNodeWithTag("pin_key_0").getBoundsInRoot()

    assertEquals("pin_key_1 top should not shift at 4 digits", key1BoundsAt3.top.value, key1BoundsAt4.top.value, 0.5f)
    assertEquals("pin_key_0 top should not shift at 4 digits", key0BoundsAt3.top.value, key0BoundsAt4.top.value, 0.5f)
  }

  @OptIn(ExperimentalComposeUiApi::class)
  @Test
  fun `pin setup dialog configures number password keyboard ime actions error states and assertive live region`() {
    val capturedInputTypes = mutableListOf<Int>()
    var savedPin: String? = null
    composeTestRule.setContent {
      InterceptPlatformTextInput(
        interceptor = { request, _ ->
          val editorInfo = EditorInfo()
          request.createInputConnection(editorInfo)
          capturedInputTypes.add(editorInfo.inputType)
          awaitCancellation()
        }
      ) {
        ReaderLifeTheme {
          PinSetupDialogContent(
            title = "修改隐私密码",
            requireOldPin = true,
            onVerifyOldPin = { it == "1234" },
            onDismiss = {},
            onConfirmNewPin = { savedPin = it }
          )
        }
      }
    }

    val oldField = composeTestRule.onNodeWithTag("old_pin_input")
    val newField = composeTestRule.onNodeWithTag("new_pin_input")
    val confirmField = composeTestRule.onNodeWithTag("confirm_pin_input")
    val errorContainer = composeTestRule.onNodeWithTag("pin_setup_error")

    // Error container is always mounted with Assertive live region
    errorContainer.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))

    // Verify ImeAction on all three fields
    oldField.assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Next))
    newField.assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Next))
    confirmField.assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Done))

    // Verify KeyboardType.NumberPassword via intercepted EditorInfo on each field
    val expectedType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    listOf("old_pin_input", "new_pin_input", "confirm_pin_input").forEach { tag ->
      capturedInputTypes.clear()
      composeTestRule.onNodeWithTag(tag).performClick()
      composeTestRule.mainClock.advanceTimeBy(100)
      assertTrue("Field $tag should create an InputConnection", capturedInputTypes.isNotEmpty())
      assertEquals(
        "Field $tag should request NumberPassword inputType",
        expectedType,
        capturedInputTypes.last() and expectedType
      )
    }

    // Wrong old PIN sets isError on old_pin_input and announces validation error
    oldField.performTextInput("0000")
    composeTestRule.mainClock.advanceTimeBy(100)
    composeTestRule.onNodeWithTag("save_pin_button").performClick()
    composeTestRule.mainClock.advanceTimeBy(100)
    oldField.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    composeTestRule.onNodeWithText("当前密码不正确").assertIsDisplayed()

    // Valid old PIN + mismatched confirm PIN triggers IME Done validation and sets isError on confirm_pin_input
    oldField.performTextClearance()
    oldField.performTextInput("1234")
    newField.performTextInput("5678")
    confirmField.performTextInput("9999")
    confirmField.performImeAction()
    composeTestRule.mainClock.advanceTimeBy(100)
    confirmField.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    composeTestRule.onNodeWithText("两次输入的新密码不一致").assertIsDisplayed()
    assertEquals(null, savedPin)

    // Matching confirm PIN saves successfully via IME Done
    confirmField.performTextClearance()
    confirmField.performTextInput("5678")
    confirmField.performImeAction()
    composeTestRule.mainClock.advanceTimeBy(100)
    assertEquals("5678", savedPin)
  }

  @Test
  fun `theme outline tokens satisfy non-text contrast requirements across all four themes`() {
    fun contrastRatio(foreground: Color, background: Color): Double {
      val l1 = maxOf(foreground.luminance(), background.luminance())
      val l2 = minOf(foreground.luminance(), background.luminance())
      return (l1 + 0.05) / (l2 + 0.05)
    }

    val measured = mutableListOf<Triple<String, Double, Double>>()
    composeTestRule.setContent {
      val configs = listOf(
        Triple("EditorialLight", false, AppUiStyle.APPLE_LIQUID_GLASS),
        Triple("EditorialDark", true, AppUiStyle.APPLE_LIQUID_GLASS),
        Triple("PixelLight", false, AppUiStyle.PIXEL_MATERIAL_YOU),
        Triple("PixelDark", true, AppUiStyle.PIXEL_MATERIAL_YOU)
      )
      configs.forEach { (name, dark, style) ->
        ReaderLifeTheme(darkTheme = dark, uiStyle = style) {
          val scheme = MaterialTheme.colorScheme
          measured.add(
            Triple(
              name,
              contrastRatio(scheme.outline, scheme.background),
              contrastRatio(scheme.outline, scheme.surface)
            )
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    assertEquals(4, measured.size)
    measured.forEach { (name, bgRatio, surfaceRatio) ->
      val minExpected = if (name.startsWith("Editorial")) 4.2 else 3.0
      assertTrue("$name outline vs background ($bgRatio) must be >= $minExpected", bgRatio >= minExpected)
      assertTrue("$name outline vs surface ($surfaceRatio) must be >= $minExpected", surfaceRatio >= minExpected)
    }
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

  @Test
  fun `chineseScriptConverter flat tables preserve PAIRS extras and preferred overrides`() {
    // ORIGINAL mode returns identical String reference
    val raw = "傳統閱讀與簡體轉換測試 ABC 123"
    assertTrue(raw === ChineseScriptConverter.convert(raw, ChineseConversionMode.ORIGINAL))

    // Unchanged text returns identical String reference with zero allocation
    val ascii = "Hello ReaderLife 2026!"
    assertTrue(ascii === ChineseScriptConverter.convert(ascii, ChineseConversionMode.TO_SIMPLIFIED))
    assertTrue(ascii === ChineseScriptConverter.convert(ascii, ChineseConversionMode.TO_TRADITIONAL))

    // PAIRS + extras Traditional -> Simplified
    assertEquals(
      "万与丑专业丛东丝丢两严丧个",
      ChineseScriptConverter.convert("萬與醜專業叢東絲丟兩嚴喪個", ChineseConversionMode.TO_SIMPLIFIED)
    )
    assertEquals(
      "台台台里里只只于杰迹为床峰群面面众才么闲闷闹够污汇",
      ChineseScriptConverter.convert("臺檯颱裏裡祇衹於傑蹟爲牀峯羣麪麵衆纔麼閒悶鬧夠汙滙", ChineseConversionMode.TO_SIMPLIFIED)
    )
    assertEquals(
      "着吃尝托秘布占并并伪启启温湿烟烟呆线绣绣脚脚脏脏庄药卫卫制复复覆回选鉴鉴铁钟钟双杂云头风飞马鱼鸟点龙",
      ChineseScriptConverter.convert("著喫嚐託祕佈佔並併僞啟啓溫溼煙菸獃綫繡綉腳脚臟髒莊藥衛衞製複復覆迴選鑑鑒鐵鐘鍾雙雜雲頭風飛馬魚鳥點龍", ChineseConversionMode.TO_SIMPLIFIED)
    )

    // Simplified -> Traditional preferred overrides, including identity overrides ('面', '漫', '置', '密', '份', '繁')
    assertEquals("後", ChineseScriptConverter.convert("后", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("發", ChineseScriptConverter.convert("发", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("臺", ChineseScriptConverter.convert("台", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("裡", ChineseScriptConverter.convert("里", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("面", ChineseScriptConverter.convert("面", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("漫", ChineseScriptConverter.convert("漫", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("置", ChineseScriptConverter.convert("置", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("密", ChineseScriptConverter.convert("密", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("份", ChineseScriptConverter.convert("份", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals("繁", ChineseScriptConverter.convert("繁", ChineseConversionMode.TO_TRADITIONAL))
    assertEquals(
      "雲書讀閱頁畫說話語記錄筆簽設隱鎖碼備導簡體轉換",
      ChineseScriptConverter.convert("云书读阅页画说话语记录笔签设隐锁码备导简体转换", ChineseConversionMode.TO_TRADITIONAL)
    )
  }

  @Test
  fun `searchInActiveBook cross-script multi-hit offsets snippets and converter benchmark`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val appDb = AppDatabase.getDatabase(app)
    val dao = appDb.bookDao()

    // Chapter text in Simplified Chinese; query in Traditional Chinese ("傳統閱讀")
    // In ORIGINAL mode, queryConverted = "傳統閱讀" != querySimp = "传统阅读",
    // exercising the cached per-chapter fallback conversion path across many hits per chapter.
    val repeatedLine = "清晨的风吹过书桌，传统阅读带来沉静的思考与专注。"
    val chapterBody = buildString {
      repeat(30) { idx ->
        append("第${idx + 1}段：")
        append(repeatedLine)
        append('\n')
      }
    }

    val bookId = dao.insertBook(
      BookEntity(
        title = "跨繁简检索基准书",
        author = "测试作者",
        format = "TXT",
        totalCharacters = chapterBody.length * 3
      )
    )
    try {
      dao.insertChapters(
        listOf(
          ChapterEntity(bookId = bookId, chapterIndex = 0, title = "第一章 起点", content = chapterBody, characterCount = chapterBody.length),
          ChapterEntity(bookId = bookId, chapterIndex = 1, title = "第二章 深入", content = chapterBody, characterCount = chapterBody.length),
          ChapterEntity(bookId = bookId, chapterIndex = 2, title = "第三章 尾声", content = chapterBody, characterCount = chapterBody.length)
        )
      )

      val viewModel = ReaderViewModel(app)
      val book = dao.getBookById(bookId)!!
      viewModel.openBook(book)

      // Wait for activeBook to be set
      val deadline = System.currentTimeMillis() + 5_000L
      while (viewModel.activeBook.value?.id != bookId && System.currentTimeMillis() < deadline) {
        Thread.sleep(15)
      }
      assertEquals(bookId, viewModel.activeBook.value?.id)

      val searchStart = System.nanoTime()
      val hits = viewModel.searchInActiveBook("傳統閱讀")
      val searchMs = (System.nanoTime() - searchStart) / 1_000_000.0

      // 3 chapters * 30 matches = 90 hits
      assertEquals(90, hits.size)
      for (hit in hits) {
        assertEquals(4, hit.matchLength)
        val matchedSub = hit.snippet.substring(hit.matchStartInSnippet, hit.matchStartInSnippet + hit.matchLength)
        assertEquals("传统阅读", matchedSub)
        assertEquals("传统阅读", chapterBody.substring(hit.charOffset, hit.charOffset + hit.matchLength))
      }

      // 1M-character conversion microbenchmark (script-convert-1m-to-trad-ms)
      val unit = "繁简转换测试文本：传统阅读与现代电子书界面设计，包含面、里、后、发、云、书、读、阅等高频汉字。"
      val millionText = buildString(1_000_500) {
        while (length < 1_000_499) append(unit)
      }.substring(0, 1_000_499)

      // Warm up
      ChineseScriptConverter.convert(millionText.substring(0, 50_000), ChineseConversionMode.TO_TRADITIONAL)
      val runs = DoubleArray(3) {
        val t0 = System.nanoTime()
        val converted = ChineseScriptConverter.convert(millionText, ChineseConversionMode.TO_TRADITIONAL)
        assertEquals(millionText.length, converted.length)
        (System.nanoTime() - t0) / 1_000_000.0
      }
      runs.sort()
      println(
        "script-convert-1m-to-trad-ms median=${"%.3f".format(runs[1])}ms " +
          "(runs=${runs.joinToString { "%.3f".format(it) }}), " +
          "cross-script-90-hits-search=${"%.2f".format(searchMs)}ms"
      )
    } finally {
      dao.deleteBooksByIds(listOf(bookId))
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
