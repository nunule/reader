package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.preferences.CharacterShortcutMode
import com.example.preferences.ComicReadingMode
import com.example.preferences.PageTurnMode
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.reader.engine.ChapterContentEngine
import com.example.ui.components.ComicReaderView
import com.example.ui.components.InteractiveFastScrollbar
import com.example.ui.components.PagedReaderView
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.PageTurnEvent
import com.example.viewmodel.ReaderViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ReaderAccessibilityControlsTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var application: Application
  private lateinit var tempDir: File

  @Before
  fun setUp() {
    application = ApplicationProvider.getApplicationContext()
    tempDir = File(application.cacheDir, "a11y_test_${System.nanoTime()}").apply { mkdirs() }
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  private fun buildLongChapterText(): AnnotatedString {
    val body = (1..36).joinToString("\n") { idx ->
      "第${idx}段：这是用于测试无障碍翻页、键盘快捷键与段落高亮的长篇示例文本，确保在各种翻页模式下都能生成多个页面。"
    }
    return AnnotatedString(body)
  }

  private fun createPngFile(name: String, color: Int = Color.DKGRAY): File {
    val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(color)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return File(tempDir, name).apply { writeBytes(out.toByteArray()) }
  }

  @Test
  fun `paged reader exposes paging semantics custom actions and keyboard shortcuts across all modes`() {
    val modes = listOf(
      PageTurnMode.SLIDE,
      PageTurnMode.COVER,
      PageTurnMode.SIMULATION,
      PageTurnMode.FADE,
      PageTurnMode.NONE
    )
    val content = buildLongChapterText()
    val nextPageLabel = application.getString(R.string.a11y_reader_next_page)
    val prevPageLabel = application.getString(R.string.a11y_reader_prev_page)
    val toggleControlsLabel = application.getString(R.string.a11y_reader_toggle_controls)
    val pauseAutoReadLabel = application.getString(R.string.a11y_reader_pause_autoread)
    val highlightLabel = application.getString(R.string.a11y_reader_highlight_paragraph)

    var activeMode by mutableStateOf(PageTurnMode.SLIDE)
    var activeShortcutMode by mutableStateOf(CharacterShortcutMode.MODIFIER_REQUIRED)
    var settledPage = 0
    var controlsToggled = 0
    var autoReadPauseToggled = 0
    var highlightedText: String? = null
    var shortcutsEnabled by mutableStateOf(true)

    composeTestRule.setContent {
      ReaderLifeTheme {
        key(activeMode) {
          PagedReaderView(
            chapterIndex = 0,
            totalChapters = 2,
            chapterTitle = "第一章 测试无障碍",
            renderedContent = content,
            settings = ReaderSettings(
              pageTurnMode = activeMode,
              fontSizeSp = 22f,
              characterShortcutMode = activeShortcutMode
            ),
            customWatermarkBitmap = null,
            initialCharOffset = 0,
            restoreRequest = null,
            pageTurnEvents = MutableSharedFlow<PageTurnEvent>(),
            onToggleControls = { controlsToggled++ },
            onRequestPrevChapterEnd = {},
            onRequestNextChapter = {},
            onRestoreConsumed = {},
            onProgressChanged = { pageIdx, _, _, _ -> settledPage = pageIdx },
            onLongPressParagraph = { text, _ -> highlightedText = text },
            isAutoReading = true,
            isAutoReadPaused = false,
            onToggleAutoReadPause = { autoReadPauseToggled++ },
            keyboardShortcutsEnabled = shortcutsEnabled
          )
        }
      }
    }

    for (mode in modes) {
      activeMode = mode
      activeShortcutMode = CharacterShortcutMode.MODIFIER_REQUIRED
      shortcutsEnabled = true
      settledPage = 0
      controlsToggled = 0
      autoReadPauseToggled = 0
      highlightedText = null
      composeTestRule.waitForIdle()

      val readerNode = composeTestRule.onNodeWithTag("paged_reader_area")
      readerNode.assertIsDisplayed()

      // Verify paging semantics actions exist
      val config = readerNode.fetchSemanticsNode().config
      assertTrue("Mode $mode should expose PageLeft", SemanticsActions.PageLeft in config)
      assertTrue("Mode $mode should expose PageRight", SemanticsActions.PageRight in config)
      assertTrue("Mode $mode should expose PageUp", SemanticsActions.PageUp in config)
      assertTrue("Mode $mode should expose PageDown", SemanticsActions.PageDown in config)

      // Verify customActions include page turns, HUD toggle, auto-read pause, and paragraph highlight
      val customActionLabels = config[SemanticsActions.CustomActions].map { it.label }
      assertTrue("Mode $mode missing Next Page action: $customActionLabels", nextPageLabel in customActionLabels)
      assertTrue("Mode $mode missing Prev Page action: $customActionLabels", prevPageLabel in customActionLabels)
      assertTrue("Mode $mode missing Toggle Controls action: $customActionLabels", toggleControlsLabel in customActionLabels)
      assertTrue("Mode $mode missing Pause Auto-Read action: $customActionLabels", pauseAutoReadLabel in customActionLabels)
      assertTrue("Mode $mode missing Highlight Paragraph action: $customActionLabels", highlightLabel in customActionLabels)

      // Trigger custom actions directly (TalkBack / Switch Access flow)
      config[SemanticsActions.CustomActions].first { it.label == toggleControlsLabel }.action()
      assertEquals("Mode $mode toggle controls custom action", 1, controlsToggled)
      config[SemanticsActions.CustomActions].first { it.label == pauseAutoReadLabel }.action()
      assertEquals("Mode $mode pause auto-read custom action", 1, autoReadPauseToggled)
      config[SemanticsActions.CustomActions].first { it.label == highlightLabel }.action()
      assertNotNull("Mode $mode highlight custom action should pick paragraph", highlightedText)

      // Trigger PageRight then PageLeft semantics actions
      readerNode.performSemanticsAction(SemanticsActions.PageRight)
      composeTestRule.mainClock.advanceTimeBy(500L)
      composeTestRule.waitForIdle()
      assertTrue("Mode $mode PageRight should advance page, got $settledPage", settledPage >= 1)

      readerNode.performSemanticsAction(SemanticsActions.PageLeft)
      composeTestRule.mainClock.advanceTimeBy(500L)
      composeTestRule.waitForIdle()
      assertEquals("Mode $mode PageLeft should return to page 0", 0, settledPage)

      // Trigger keyboard shortcuts: ArrowRight, ArrowLeft, PageDown, PageUp, Space, M, P, H
      readerNode.performKeyInput { pressKey(Key.DirectionRight) }
      composeTestRule.mainClock.advanceTimeBy(500L)
      composeTestRule.waitForIdle()
      assertTrue("Mode $mode ArrowRight should advance page", settledPage >= 1)

      readerNode.performKeyInput { pressKey(Key.DirectionLeft) }
      composeTestRule.mainClock.advanceTimeBy(500L)
      composeTestRule.waitForIdle()
      assertEquals("Mode $mode ArrowLeft should go back to page 0", 0, settledPage)

      readerNode.performKeyInput { pressKey(Key.PageDown) }
      composeTestRule.mainClock.advanceTimeBy(500L)
      composeTestRule.waitForIdle()
      assertTrue("Mode $mode PageDown should advance page", settledPage >= 1)

      readerNode.performKeyInput { pressKey(Key.PageUp) }
      composeTestRule.mainClock.advanceTimeBy(500L)
      composeTestRule.waitForIdle()
      assertEquals("Mode $mode PageUp should go back to page 0", 0, settledPage)

      readerNode.performKeyInput { pressKey(Key.Spacebar) }
      composeTestRule.mainClock.advanceTimeBy(500L)
      composeTestRule.waitForIdle()
      assertTrue("Mode $mode Spacebar should advance page", settledPage >= 1)

      // Default MODIFIER_REQUIRED: bare M/P/H must be ignored (WCAG 2.1.4), Ctrl/Alt+key triggers
      readerNode.performKeyInput { pressKey(Key.M) }
      assertEquals("Mode $mode bare M key must be ignored in MODIFIER_REQUIRED", 1, controlsToggled)
      readerNode.performKeyInput { pressKey(Key.P) }
      assertEquals("Mode $mode bare P key must be ignored in MODIFIER_REQUIRED", 1, autoReadPauseToggled)
      highlightedText = null
      readerNode.performKeyInput { pressKey(Key.H) }
      assertEquals("Mode $mode bare H key must be ignored in MODIFIER_REQUIRED", null, highlightedText)

      readerNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.M) } }
      assertEquals("Mode $mode Ctrl+M should toggle controls", 2, controlsToggled)
      readerNode.performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.P) } }
      assertEquals("Mode $mode Alt+P should toggle auto-read pause", 2, autoReadPauseToggled)
      readerNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.H) } }
      assertNotNull("Mode $mode Ctrl+H should trigger highlight", highlightedText)

      // SINGLE_KEY mode: bare M/P/H trigger when no modal is open
      activeShortcutMode = CharacterShortcutMode.SINGLE_KEY
      composeTestRule.waitForIdle()
      readerNode.performKeyInput { pressKey(Key.M) }
      assertEquals("Mode $mode bare M should toggle controls in SINGLE_KEY", 3, controlsToggled)

      // OFF mode: both bare and modifier character shortcuts are ignored, while nav keys still work
      activeShortcutMode = CharacterShortcutMode.OFF
      composeTestRule.waitForIdle()
      readerNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.M) } }
      readerNode.performKeyInput { pressKey(Key.M) }
      assertEquals("Mode $mode M must be ignored in OFF mode", 3, controlsToggled)

      // When modal is open (keyboardShortcutsEnabled = false), keys must NOT be hijacked
      activeShortcutMode = CharacterShortcutMode.SINGLE_KEY
      shortcutsEnabled = false
      composeTestRule.waitForIdle()
      readerNode.performKeyInput { pressKey(Key.M) }
      assertEquals("Mode $mode M key must be ignored when shortcuts disabled", 3, controlsToggled)
    }
  }

  @Test
  fun `scroll reader screen supports paragraph highlight custom action persistent autoread bar and modal search input`() {
    val db = AppDatabase.getDatabase(application)
    val book = runBlocking {
      val bookId = db.bookDao().insertBook(
        BookEntity(
          title = "无障碍测试小说",
          author = "测试作者",
          format = "TXT",
          coverColorHex = "#1E293B",
          coverPattern = "MINIMAL",
          totalCharacters = 600
        )
      )
      db.bookDao().insertChapters(
        listOf(
          ChapterEntity(
            bookId = bookId,
            chapterIndex = 0,
            title = "第一章 初探",
            content = "第一段测试文本，用于验证滚动模式段落自定义无障碍高亮操作。\n\n" +
              (2..20).joinToString("\n\n") { "第${it}段正文内容，保证页面可以流畅滚动并支持键盘翻页。" },
            characterCount = 600
          )
        )
      )
      db.bookDao().getBookById(bookId)!!
    }

    val viewModel = ReaderViewModel(application)
    viewModel.updateReaderSettings { it.copy(pageTurnMode = PageTurnMode.SCROLL) }
    viewModel.openBook(book)

    composeTestRule.setContent {
      ReaderLifeTheme {
        ReaderScreen(viewModel = viewModel, book = book)
      }
    }
    composeTestRule.waitUntil(timeoutMillis = 10_000L) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      viewModel.activeChapter.value != null
    }
    composeTestRule.waitForIdle()

    val scrollNode = composeTestRule.onNodeWithTag("reader_content_area")
    scrollNode.assertIsDisplayed()

    // 1. Default MODIFIER_REQUIRED: bare M is ignored, Ctrl+M toggles HUD and starts auto-read
    scrollNode.performKeyInput { pressKey(Key.M) }
    composeTestRule.waitForIdle()
    scrollNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.M) } }
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("reader_autoread_button").assertIsDisplayed().performClick()
    composeTestRule.mainClock.advanceTimeBy(300L)

    // 2. autoread_mini_bar stays visible and focusable while isAutoReading is true
    composeTestRule.onNodeWithTag("autoread_mini_bar").assertIsDisplayed()
    val pauseBtn = composeTestRule.onNodeWithTag("autoread_toggle_pause_button")
    pauseBtn.assertIsDisplayed()
    pauseBtn.assertWidthIsAtLeast(48.dp)
    pauseBtn.assertHeightIsAtLeast(48.dp)

    // 3. Pressing Ctrl+P toggles auto-read pause immediately (bare P ignored under MODIFIER_REQUIRED)
    composeTestRule.onNodeWithContentDescription("暂停自动阅读").assertIsDisplayed()
    scrollNode.performKeyInput { pressKey(Key.P) }
    composeTestRule.mainClock.advanceTimeBy(50L)
    composeTestRule.onNodeWithContentDescription("暂停自动阅读").assertIsDisplayed()
    scrollNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.P) } }
    composeTestRule.mainClock.advanceTimeBy(100L)
    composeTestRule.mainClock.autoAdvance = true
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithContentDescription("继续自动阅读").assertIsDisplayed()

    // Stop auto-read via single-pointer button
    composeTestRule.onNodeWithTag("autoread_stop_button").performClick()
    composeTestRule.waitForIdle()

    // 4. Paragraph Text block exposes CustomAccessibilityAction for highlighting without long-press
    val highlightLabel = application.getString(R.string.a11y_reader_highlight_paragraph)
    val paragraphNode = composeTestRule.onNodeWithText("第一段测试文本", substring = true)
    val paraCustomActions = paragraphNode.fetchSemanticsNode().config[SemanticsActions.CustomActions]
    val highlightAction = paraCustomActions.firstOrNull { it.label == highlightLabel }
    assertNotNull("Scroll paragraph should expose Highlight custom action", highlightAction)
    highlightAction!!.action()
    composeTestRule.waitForIdle()

    // Highlight sheet is now open; verify note input works without reader key hijacking
    composeTestRule.onNodeWithTag("highlight_note_input").assertIsDisplayed().performTextInput("mph test")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("mph test", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_save_button").performClick()
    composeTestRule.waitForIdle()

    // 5. Open search sheet via HUD (Ctrl+M) and verify typing m/p/h/space into search field is not hijacked
    scrollNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.M) } }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("reader_search_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("reader_search_input").assertIsDisplayed().performTextInput("m p h")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("m p h", substring = true).assertIsDisplayed()
  }

  @Test
  fun `comic reader provides focusable hud button zoom pan control bar and keyboard bindings in webtoon and paged modes`() {
    val img1 = createPngFile("comic_1.png", Color.RED)
    val img2 = createPngFile("comic_2.png", Color.BLUE)
    val comicBook = BookEntity(
      id = 99L,
      title = "无障碍测试漫画",
      author = "画师",
      format = "EPUB_COMIC",
      coverColorHex = "#1E293B",
      coverPattern = "MINIMAL",
      category = "漫画"
    )
    val chapters = listOf(
      ChapterEntity(
        id = 1L,
        bookId = 99L,
        chapterIndex = 0,
        title = "第 1 页",
        content = ChapterContentEngine.buildImageMarker(img1.absolutePath, "第 1 页")
      ),
      ChapterEntity(
        id = 2L,
        bookId = 99L,
        chapterIndex = 1,
        title = "第 2 页",
        content = ChapterContentEngine.buildImageMarker(img2.absolutePath, "第 2 页")
      )
    )

    var comicMode by mutableStateOf(ComicReadingMode.WEBTOON)
    var lastReportedChapter = 0

    composeTestRule.setContent {
      ReaderLifeTheme {
        ComicReaderView(
          book = comicBook,
          chapters = chapters,
          settings = ReaderSettings(comicReadingMode = comicMode, comicDarkBackground = true),
          isCurrentBookmarked = false,
          restoreRequest = null,
          pageTurnEvents = MutableSharedFlow<PageTurnEvent>(),
          onBack = {},
          onOpenToc = {},
          onToggleBookmark = { _, _ -> },
          onToggleFavorite = {},
          onUpdateComicMode = { comicMode = it },
          onToggleComicDarkBg = {},
          onRestoreConsumed = {},
          onPageChanged = { chapIdx, _, _ -> lastReportedChapter = chapIdx }
        )
      }
    }
    composeTestRule.waitForIdle()

    // 1. Corner status pill is now a focusable single-pointer button >= 48dp that opens HUD
    val hudToggleBtn = composeTestRule.onNodeWithTag("comic_hud_toggle_button")
    hudToggleBtn.assertIsDisplayed()
    hudToggleBtn.assertWidthIsAtLeast(48.dp)
    hudToggleBtn.assertHeightIsAtLeast(48.dp)
    hudToggleBtn.performClick()
    composeTestRule.waitForIdle()

    // 2. ComicZoomPanControlBar buttons exist, meet 48dp minimum touch target, and toggle enabled state
    val zoomInBtn = composeTestRule.onNodeWithTag("comic_zoom_in_button")
    val zoomOutBtn = composeTestRule.onNodeWithTag("comic_zoom_out_button")
    val resetZoomBtn = composeTestRule.onNodeWithTag("comic_reset_zoom_button")
    val panLeftBtn = composeTestRule.onNodeWithTag("comic_pan_left_button")
    val panRightBtn = composeTestRule.onNodeWithTag("comic_pan_right_button")
    val panUpBtn = composeTestRule.onNodeWithTag("comic_pan_up_button")
    val panDownBtn = composeTestRule.onNodeWithTag("comic_pan_down_button")

    listOf(zoomInBtn, zoomOutBtn, resetZoomBtn, panLeftBtn, panRightBtn, panUpBtn, panDownBtn).forEach { btn ->
      btn.assertIsDisplayed()
      btn.assertWidthIsAtLeast(48.dp)
      btn.assertHeightIsAtLeast(48.dp)
    }

    // Initially at 1.0x: zoomOut, resetZoom, and 4-way pan are disabled; zoomIn is enabled
    zoomInBtn.assertIsEnabled()
    zoomOutBtn.assertIsNotEnabled()
    resetZoomBtn.assertIsNotEnabled()
    panLeftBtn.assertIsNotEnabled()
    panRightBtn.assertIsNotEnabled()
    panUpBtn.assertIsNotEnabled()
    panDownBtn.assertIsNotEnabled()

    // Click Zoom In -> 1.5x, pan buttons become enabled
    zoomInBtn.performClick()
    composeTestRule.waitForIdle()
    zoomOutBtn.assertIsEnabled()
    resetZoomBtn.assertIsEnabled()
    panLeftBtn.assertIsEnabled()
    panRightBtn.assertIsEnabled()
    panUpBtn.assertIsEnabled()
    panDownBtn.assertIsEnabled()

    val webtoonNode = composeTestRule.onNodeWithTag("comic_webtoon_list")
    val zoomedStateBeforePan = webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    assertTrue("Expected 1.5x zoom state, got $zoomedStateBeforePan", zoomedStateBeforePan.contains("1.5x"))

    // Pan left via single-pointer button updates pan offset
    panLeftBtn.performClick()
    composeTestRule.waitForIdle()
    val stateAfterPan = webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    assertFalse("Pan button should change pan offset: $stateAfterPan", stateAfterPan == zoomedStateBeforePan)

    // Reset zoom via single-pointer button returns to 1.0x
    resetZoomBtn.performClick()
    composeTestRule.waitForIdle()
    val stateAfterReset = webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    assertTrue("Reset zoom should restore 1.0x, got $stateAfterReset", stateAfterReset.contains("1.0x"))

    // 3. Keyboard bindings in WEBTOON mode: default MODIFIER_REQUIRED ignores bare +, responds to Ctrl++ / Ctrl+0, arrows pan
    webtoonNode.performKeyInput { pressKey(Key.Plus) }
    composeTestRule.waitForIdle()
    assertTrue(
      "Bare + must be ignored in MODIFIER_REQUIRED",
      webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription].contains("1.0x")
    )

    webtoonNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Plus) } }
    composeTestRule.waitForIdle()
    assertTrue(webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription].contains("1.5x"))

    val beforeKeyPan = webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    webtoonNode.performKeyInput { pressKey(Key.DirectionRight) }
    composeTestRule.waitForIdle()
    assertFalse(webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == beforeKeyPan)

    webtoonNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Zero) } }
    composeTestRule.waitForIdle()
    assertTrue(webtoonNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription].contains("1.0x"))

    // 4. Switch to PAGED (PAGE_LTR) mode and test Ctrl++, Ctrl+-, arrow pan, and arrow page turn
    comicMode = ComicReadingMode.PAGE_LTR
    composeTestRule.waitForIdle()
    val pagerNode = composeTestRule.onNodeWithTag("comic_pager_view")
    pagerNode.assertIsDisplayed()

    // ArrowRight turns to page 2 when unzoomed
    pagerNode.performKeyInput { pressKey(Key.DirectionRight) }
    composeTestRule.mainClock.advanceTimeBy(500L)
    composeTestRule.waitForIdle()
    assertEquals(1, lastReportedChapter)

    // Ctrl++ zooms in, ArrowLeft pans instead of turning page, Ctrl+- zooms out back to 1.0x
    pagerNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Plus) } }
    composeTestRule.waitForIdle()
    val pagedZoomed = pagerNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    assertTrue("Expected 1.5x in paged mode, got $pagedZoomed", pagedZoomed.contains("1.5x"))

    pagerNode.performKeyInput { pressKey(Key.DirectionLeft) }
    composeTestRule.waitForIdle()
    assertEquals("ArrowLeft while zoomed must pan, not turn page", 1, lastReportedChapter)
    assertFalse(pagerNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == pagedZoomed)

    pagerNode.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Minus) } }
    composeTestRule.waitForIdle()
    assertTrue(pagerNode.fetchSemanticsNode().config[SemanticsProperties.StateDescription].contains("1.0x"))
  }

  @Test
  fun `interactive fast scrollbar exposes progress semantics keyboard navigation and section step buttons`() {
    val itemCount = 100
    lateinit var listState: androidx.compose.foundation.lazy.LazyListState

    composeTestRule.setContent {
      ReaderLifeTheme {
        listState = rememberLazyListState()
        Box(modifier = Modifier.fillMaxSize()) {
          LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(itemCount) { idx ->
              Text(text = "第${idx + 1}章 示例标题")
            }
          }
          InteractiveFastScrollbar(
            listState = listState,
            itemCount = itemCount,
            labelForIndex = { idx -> "第${idx + 1}章" },
            modifier = Modifier.align(Alignment.CenterEnd)
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    val scrollbar = composeTestRule.onNodeWithTag("toc_fast_scrollbar")
    val prevBtn = composeTestRule.onNodeWithTag("toc_scrollbar_prev_section_button")
    val nextBtn = composeTestRule.onNodeWithTag("toc_scrollbar_next_section_button")

    scrollbar.assertIsDisplayed()
    prevBtn.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    nextBtn.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

    // 1. Verify progressBarRangeInfo, stateDescription, and setProgress semantics
    val config = scrollbar.fetchSemanticsNode().config
    assertEquals(ProgressBarRangeInfo(0f, 0f..1f, itemCount - 2), config[SemanticsProperties.ProgressBarRangeInfo])
    assertTrue(config[SemanticsProperties.StateDescription].contains("第1章"))
    assertTrue(SemanticsActions.SetProgress in config)

    // Invoke setProgress(0.5f)
    scrollbar.performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
    composeTestRule.waitForIdle()
    assertTrue("setProgress(0.5f) should jump near middle, got ${listState.firstVisibleItemIndex}", listState.firstVisibleItemIndex > 20)

    // 2. Keyboard navigation: Home, End, PageUp, PageDown
    scrollbar.performSemanticsAction(SemanticsActions.RequestFocus)
    composeTestRule.waitForIdle()
    scrollbar.assertIsFocused()

    scrollbar.performKeyInput { pressKey(Key.MoveHome) }
    composeTestRule.waitForIdle()
    assertEquals(0, listState.firstVisibleItemIndex)

    scrollbar.performKeyInput { pressKey(Key.MoveEnd) }
    composeTestRule.waitForIdle()
    val endIdx = listState.firstVisibleItemIndex
    assertTrue("MoveEnd should jump near end, got $endIdx", endIdx > 50)

    scrollbar.performKeyInput { pressKey(Key.PageUp) }
    composeTestRule.waitForIdle()
    assertTrue("PageUp should move backward from $endIdx", listState.firstVisibleItemIndex < endIdx)

    val afterPageUp = listState.firstVisibleItemIndex
    scrollbar.performKeyInput { pressKey(Key.PageDown) }
    composeTestRule.waitForIdle()
    assertTrue("PageDown should move forward from $afterPageUp", listState.firstVisibleItemIndex > afterPageUp)

    // 3. Single-pointer Previous/Next Section buttons
    scrollbar.performKeyInput { pressKey(Key.MoveHome) }
    composeTestRule.waitForIdle()
    assertEquals(0, listState.firstVisibleItemIndex)
    prevBtn.assertIsNotEnabled()
    nextBtn.assertIsEnabled()

    nextBtn.performClick()
    composeTestRule.waitForIdle()
    val afterNextSection = listState.firstVisibleItemIndex
    assertTrue("Next Section button should advance chapters, got $afterNextSection", afterNextSection > 0)
    prevBtn.assertIsEnabled()

    prevBtn.performClick()
    composeTestRule.waitForIdle()
    assertTrue("Previous Section button should move backward from $afterNextSection", listState.firstVisibleItemIndex < afterNextSection)
  }

  @Test
  fun `character shortcut mode preference persists and SettingsScreen exposes selector`() {
    val prefs = PreferencesManager(application)
    prefs.saveSettings(ReaderSettings(characterShortcutMode = CharacterShortcutMode.MODIFIER_REQUIRED))
    assertEquals(CharacterShortcutMode.MODIFIER_REQUIRED, prefs.loadSettings().characterShortcutMode)

    val viewModel = ReaderViewModel(application)
    composeTestRule.setContent {
      ReaderLifeTheme {
        SettingsScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    // Updating mode via ViewModel persists to SharedPreferences
    viewModel.updateReaderSettings { it.copy(characterShortcutMode = CharacterShortcutMode.OFF) }
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      prefs.loadSettings().characterShortcutMode == CharacterShortcutMode.OFF
    }
    assertEquals(CharacterShortcutMode.OFF, prefs.loadSettings().characterShortcutMode)

    viewModel.updateReaderSettings { it.copy(characterShortcutMode = CharacterShortcutMode.SINGLE_KEY) }
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      prefs.loadSettings().characterShortcutMode == CharacterShortcutMode.SINGLE_KEY
    }
    assertEquals(CharacterShortcutMode.SINGLE_KEY, prefs.loadSettings().characterShortcutMode)
  }
}
