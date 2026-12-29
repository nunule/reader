package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderSettings
import com.example.reader.engine.PagePaginator
import com.example.reader.engine.ReaderPage
import com.example.ui.components.PagedReaderView
import com.example.ui.components.computeFadeAlphas
import com.example.ui.components.computeSimulationFrame
import com.example.ui.components.resolveSwipeDirection
import com.example.viewmodel.PageTurnEvent
import com.example.viewmodel.ScrollRestoreRequest
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class PagePaginationAndTurnTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  // --- 1. Pure Unit Tests for PagePaginator & Gesture / Animation Math ---

  @Test
  fun findPageForCharOffset_usesHalfOpenIntervals_soBoundaryAdvancesToNextPage() {
    val pages = listOf(
      ReaderPage(0, true, 0, 500, AnnotatedString("A".repeat(500))),
      ReaderPage(1, false, 500, 1000, AnnotatedString("B".repeat(500))),
      ReaderPage(2, false, 1000, 1400, AnnotatedString("C".repeat(400)))
    )

    assertEquals(0, PagePaginator.findPageForCharOffset(pages, -5))
    assertEquals(0, PagePaginator.findPageForCharOffset(pages, 0))
    assertEquals(0, PagePaginator.findPageForCharOffset(pages, 499))
    // Critical regression check: offset 500 is page 1's startOffset and MUST map to page 1, NOT page 0!
    assertEquals(1, PagePaginator.findPageForCharOffset(pages, 500))
    assertEquals(1, PagePaginator.findPageForCharOffset(pages, 999))
    assertEquals(2, PagePaginator.findPageForCharOffset(pages, 1000))
    assertEquals(2, PagePaginator.findPageForCharOffset(pages, 1399))
    assertEquals(2, PagePaginator.findPageForCharOffset(pages, 1400))
    assertEquals(2, PagePaginator.findPageForCharOffset(pages, 99999))
    assertEquals(0, PagePaginator.findPageForCharOffset(emptyList(), 200))
  }

  @Test
  fun normalizePages_trimsTrailingBlankPhantomPage_andPreservesEndOffset() {
    val full = AnnotatedString("第一页内容\n第二页内容\n\n   ")
    val raw = listOf(
      ReaderPage(0, true, 0, 6, full.subSequence(0, 6)),
      ReaderPage(1, false, 6, 12, full.subSequence(6, 12)),
      ReaderPage(2, false, 12, full.length, full.subSequence(12, full.length))
    )

    val normalized = PagePaginator.normalizePages(raw, full)
    assertEquals(2, normalized.size)
    assertEquals(0, normalized[0].pageIndex)
    assertTrue(normalized[0].isFirstPage)
    assertEquals(1, normalized[1].pageIndex)
    assertFalse(normalized[1].isFirstPage)
    assertEquals(full.length, normalized[1].endOffset)
  }

  @Test
  fun fallbackPaginate_coversEntireContentWithoutLoss() {
    val sample = buildString {
      repeat(40) { i -> append("第${i + 1}段：这是一段用来测试分页完整性与换行断点的正文。\n") }
    }
    val annotated = AnnotatedString(sample)
    val pages = PagePaginator.fallbackPaginate(annotated, approxChars = 180)
    assertTrue(pages.size >= 4)
    val reconstructed = pages.joinToString("") { it.text.text }
    assertEquals(sample.trimEnd(), reconstructed.trimEnd())
    assertEquals(0, pages.first().startOffset)
    assertEquals(sample.length, pages.last().endOffset)
  }

  @Test
  fun resolveSwipeDirection_handlesThresholdAndVelocityProperly() {
    assertEquals(1, resolveSwipeDirection(dragProgress = 0.25f, velocityPxPerSec = 0f))
    assertEquals(-1, resolveSwipeDirection(dragProgress = -0.25f, velocityPxPerSec = 0f))
    assertEquals(0, resolveSwipeDirection(dragProgress = 0.10f, velocityPxPerSec = 0f))
    assertEquals(0, resolveSwipeDirection(dragProgress = -0.10f, velocityPxPerSec = 0f))
    // Fast flicks in drag direction trigger turns
    assertEquals(1, resolveSwipeDirection(dragProgress = 0.05f, velocityPxPerSec = -1200f))
    assertEquals(-1, resolveSwipeDirection(dragProgress = -0.05f, velocityPxPerSec = 1200f))
    // Tiny drag opposite to flick velocity should not misfire
    assertEquals(0, resolveSwipeDirection(dragProgress = -0.01f, velocityPxPerSec = -1200f))
  }

  @Test
  fun animationMath_keepsBoundsAndMonotonicity() {
    val f0 = computeSimulationFrame(0f)
    val fMid = computeSimulationFrame(0.5f)
    val f1 = computeSimulationFrame(1f)
    assertEquals(0f, f0.rotationYDeg, 0.01f)
    assertEquals(-45f, fMid.rotationYDeg, 0.01f)
    assertEquals(-90f, f1.rotationYDeg, 0.01f)
    assertTrue(f0.topAlpha == 1f && f1.topAlpha < 0.2f)
    assertTrue(f0.shadowDimAlpha > f1.shadowDimAlpha)
    assertTrue(f1.foldSheenAlpha > f0.foldSheenAlpha)

    val (u0, t0) = computeFadeAlphas(0f)
    val (uHalf, tHalf) = computeFadeAlphas(0.5f)
    val (u1, t1) = computeFadeAlphas(1f)
    assertEquals(0f, u0, 0.01f)
    assertEquals(1f, t0, 0.01f)
    assertEquals(0.5f, uHalf, 0.01f)
    assertEquals(0.5f, tHalf, 0.01f)
    assertEquals(1f, u1, 0.01f)
    assertEquals(0f, t1, 0.01f)
  }

  // --- 2. Compose Robolectric UI Tests Across All 5 Paginated Modes ---

  private fun buildLongChapter(): AnnotatedString {
    val text = buildString {
      repeat(90) { idx ->
        append("第${idx + 1}段：海风吹过灯塔前的石阶，“我们今晚一定要把这条航线彻底核对清楚。”船长低声说道。\n\n")
      }
    }
    return AnnotatedString(text)
  }

  private fun assertTapNavigationAndNoSnapBack(mode: PageTurnMode) {
    val chapter = buildLongChapter()
    val events = MutableSharedFlow<PageTurnEvent>(extraBufferCapacity = 4)
    var settledPage by mutableIntStateOf(-1)
    var settledCount by mutableIntStateOf(0)
    var lastOffset by mutableIntStateOf(0)
    var prevChapterCalls = 0
    var nextChapterCalls = 0
    var restore by mutableStateOf<ScrollRestoreRequest?>(null)

    composeTestRule.setContent {
      PagedReaderView(
        chapterIndex = 1,
        totalChapters = 3,
        chapterTitle = "测试章节",
        renderedContent = chapter,
        settings = ReaderSettings(
          pageTurnMode = mode,
          fontSizeSp = 18f,
          lineHeightFactor = 1.6f,
          marginHorizontalDp = 20f,
          marginVerticalDp = 16f,
          tapToTurnPageEnabled = true
        ),
        customWatermarkBitmap = null,
        initialCharOffset = lastOffset, // Intentionally echo live offset back to guard against snap-back loop!
        restoreRequest = restore,
        pageTurnEvents = events,
        onToggleControls = {},
        onRequestPrevChapterEnd = { prevChapterCalls++ },
        onRequestNextChapter = { nextChapterCalls++ },
        onRestoreConsumed = { restore = null },
        onProgressChanged = { idx, count, charOffset, _ ->
          settledPage = idx
          settledCount = count
          lastOffset = charOffset
        }
      )
    }

    composeTestRule.waitForIdle()
    assertTrue("Expected multi-page chapter in $mode, got $settledCount", settledCount >= 3)
    assertEquals("Should start on page 0 in $mode", 0, settledPage)

    val readerNode = composeTestRule.onNodeWithTag("paged_reader_area")

    // Tap right zone twice -> must land on page 1, then page 2 (NO snap-back!)
    readerNode.performTouchInput { click(Offset(width * 0.88f, height * 0.5f)) }
    composeTestRule.waitForIdle()
    assertEquals("Tap right #1 failed to advance in $mode", 1, settledPage)

    readerNode.performTouchInput { click(Offset(width * 0.88f, height * 0.5f)) }
    composeTestRule.waitForIdle()
    assertEquals("Tap right #2 failed to advance in $mode", 2, settledPage)

    // Tap left zone -> must return to page 1
    readerNode.performTouchInput { click(Offset(width * 0.12f, height * 0.5f)) }
    composeTestRule.waitForIdle()
    assertEquals("Tap left failed to retreat in $mode", 1, settledPage)

    // Volume key NEXT / PREV
    events.tryEmit(PageTurnEvent.NEXT)
    composeTestRule.waitForIdle()
    assertEquals("Volume NEXT failed in $mode", 2, settledPage)

    events.tryEmit(PageTurnEvent.PREV)
    composeTestRule.waitForIdle()
    events.tryEmit(PageTurnEvent.PREV)
    composeTestRule.waitForIdle()
    assertEquals("Volume PREV back to 0 failed in $mode", 0, settledPage)

    // Boundary check: PREV on page 0 requests previous chapter end
    events.tryEmit(PageTurnEvent.PREV)
    composeTestRule.waitForIdle()
    assertEquals("Expected prev chapter request on page 0 in $mode", 1, prevChapterCalls)

    // Restore directly to end page via ScrollRestoreRequest
    restore = ScrollRestoreRequest(chapterIndex = 1, offset = 0, toEnd = true)
    composeTestRule.waitForIdle()
    assertEquals("Restore to end page failed in $mode", settledCount - 1, settledPage)

    // Boundary check: NEXT on last page requests next chapter
    events.tryEmit(PageTurnEvent.NEXT)
    composeTestRule.waitForIdle()
    assertEquals("Expected next chapter request on last page in $mode", 1, nextChapterCalls)
  }

  @Test
  fun pagedReader_slide_tapVolumeRestoreWork() = assertTapNavigationAndNoSnapBack(PageTurnMode.SLIDE)

  @Test
  fun pagedReader_cover_tapVolumeRestoreWork() = assertTapNavigationAndNoSnapBack(PageTurnMode.COVER)

  @Test
  fun pagedReader_simulation_tapVolumeRestoreWork() = assertTapNavigationAndNoSnapBack(PageTurnMode.SIMULATION)

  @Test
  fun pagedReader_fade_tapVolumeRestoreWork() = assertTapNavigationAndNoSnapBack(PageTurnMode.FADE)

  @Test
  fun pagedReader_none_tapVolumeRestoreWork() = assertTapNavigationAndNoSnapBack(PageTurnMode.NONE)

  @Test fun swipe_slide_works() = assertSwipeWorks(PageTurnMode.SLIDE)

  private fun assertSwipeWorks(mode: PageTurnMode) {
    var settledPage by mutableIntStateOf(-1)
    var settledCount by mutableIntStateOf(0)
    composeTestRule.setContent {
      PagedReaderView(
        chapterIndex = 0,
        totalChapters = 2,
        chapterTitle = "手势测试",
        renderedContent = buildLongChapter(),
        settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = 18f),
        customWatermarkBitmap = null,
        initialCharOffset = 0,
        restoreRequest = null,
        pageTurnEvents = MutableSharedFlow(),
        onToggleControls = {},
        onRequestPrevChapterEnd = {},
        onRequestNextChapter = {},
        onRestoreConsumed = {},
        onProgressChanged = { idx, count, _, _ ->
          settledPage = idx
          settledCount = count
        }
      )
    }
    composeTestRule.waitForIdle()
    assertTrue("Multi-page expected for $mode", settledCount >= 3)
    composeTestRule.onNodeWithTag("paged_reader_area").performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe left did not advance page in $mode", 1, settledPage)

    composeTestRule.onNodeWithTag("paged_reader_area").performTouchInput { swipeRight() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe right did not retreat page in $mode", 0, settledPage)
  }

  @Test fun swipe_cover_works() = assertSwipeWorks(PageTurnMode.COVER)
  @Test fun swipe_simulation_works() = assertSwipeWorks(PageTurnMode.SIMULATION)
  @Test fun swipe_fade_works() = assertSwipeWorks(PageTurnMode.FADE)
  @Test fun swipe_none_works() = assertSwipeWorks(PageTurnMode.NONE)

  @Test
  fun modeSwitch_preservesCurrentPage() {
    var settledPage by mutableIntStateOf(-1)
    var mode by mutableStateOf(PageTurnMode.SLIDE)
    composeTestRule.setContent {
      PagedReaderView(
        chapterIndex = 0,
        totalChapters = 2,
        chapterTitle = "模式切换测试",
        renderedContent = buildLongChapter(),
        settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = 18f),
        customWatermarkBitmap = null,
        initialCharOffset = 0,
        restoreRequest = null,
        pageTurnEvents = MutableSharedFlow(),
        onToggleControls = {},
        onRequestPrevChapterEnd = {},
        onRequestNextChapter = {},
        onRestoreConsumed = {},
        onProgressChanged = { idx, _, _, _ -> settledPage = idx }
      )
    }
    composeTestRule.waitForIdle()
    val node = composeTestRule.onNodeWithTag("paged_reader_area")
    node.performTouchInput { click(Offset(width * 0.88f, height * 0.5f)) }
    composeTestRule.waitForIdle()
    node.performTouchInput { click(Offset(width * 0.88f, height * 0.5f)) }
    composeTestRule.waitForIdle()
    assertEquals(2, settledPage)

    // Switch SLIDE -> SIMULATION -> COVER -> FADE -> NONE; must stay on page 2!
    for (nextMode in listOf(PageTurnMode.SIMULATION, PageTurnMode.COVER, PageTurnMode.FADE, PageTurnMode.NONE)) {
      mode = nextMode
      composeTestRule.waitForIdle()
      assertEquals("Switching to $nextMode lost current page", 2, settledPage)
    }
  }

  private fun assertRapidDoubleTurn(mode: PageTurnMode) {
    val events = MutableSharedFlow<PageTurnEvent>(extraBufferCapacity = 8)
    var settledPage by mutableIntStateOf(-1)
    composeTestRule.setContent {
      PagedReaderView(
        chapterIndex = 0,
        totalChapters = 2,
        chapterTitle = "连续快速翻页测试",
        renderedContent = buildLongChapter(),
        settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = 18f),
        customWatermarkBitmap = null,
        initialCharOffset = 0,
        restoreRequest = null,
        pageTurnEvents = events,
        onToggleControls = {},
        onRequestPrevChapterEnd = {},
        onRequestNextChapter = {},
        onRestoreConsumed = {},
        onProgressChanged = { idx, _, _, _ -> settledPage = idx }
      )
    }
    composeTestRule.waitForIdle()
    assertEquals(0, settledPage)
    // Emit two NEXT events back-to-back before the first animation completes
    events.tryEmit(PageTurnEvent.NEXT)
    events.tryEmit(PageTurnEvent.NEXT)
    composeTestRule.waitForIdle()
    assertEquals("Rapid double NEXT dropped a page in $mode", 2, settledPage)
  }

  @Test fun rapidDoubleTurn_slide() = assertRapidDoubleTurn(PageTurnMode.SLIDE)
  @Test fun rapidDoubleTurn_simulation() = assertRapidDoubleTurn(PageTurnMode.SIMULATION)
  @Test fun rapidDoubleTurn_cover() = assertRapidDoubleTurn(PageTurnMode.COVER)

  @Test
  fun edgeSwipe_simulation_triggersPrevAndNextChapter() {
    var prevCalls = 0
    var nextCalls = 0
    var restore by mutableStateOf<ScrollRestoreRequest?>(null)
    composeTestRule.setContent {
      PagedReaderView(
        chapterIndex = 1,
        totalChapters = 3,
        chapterTitle = "跨章滑动测试",
        renderedContent = buildLongChapter(),
        settings = ReaderSettings(pageTurnMode = PageTurnMode.SIMULATION, fontSizeSp = 18f),
        customWatermarkBitmap = null,
        initialCharOffset = 0,
        restoreRequest = restore,
        pageTurnEvents = MutableSharedFlow(),
        onToggleControls = {},
        onRequestPrevChapterEnd = { prevCalls++ },
        onRequestNextChapter = { nextCalls++ },
        onRestoreConsumed = { restore = null },
        onProgressChanged = { _, _, _, _ -> }
      )
    }
    composeTestRule.waitForIdle()
    val node = composeTestRule.onNodeWithTag("paged_reader_area")
    node.performTouchInput { swipeRight() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe right on page 0 must request previous chapter end", 1, prevCalls)

    restore = ScrollRestoreRequest(chapterIndex = 1, offset = 0, toEnd = true)
    composeTestRule.waitForIdle()
    node.performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe left on last page must request next chapter", 1, nextCalls)
  }

  private fun assertAsyncLoadSwipeAdvancesAndNeverSnapsBack(mode: PageTurnMode) {
    var content by mutableStateOf(AnnotatedString(""))
    var title by mutableStateOf("正在加载章节...")
    var restore by mutableStateOf<ScrollRestoreRequest?>(null)
    var settledPage by mutableIntStateOf(-1)
    var settledCount by mutableIntStateOf(0)
    var savedOffset by mutableIntStateOf(0)
    var progressEvents = 0
    var fontSize by mutableStateOf(18f)

    composeTestRule.setContent {
      PagedReaderView(
        chapterIndex = 0,
        totalChapters = 3,
        chapterTitle = title,
        renderedContent = content,
        settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = fontSize),
        customWatermarkBitmap = null,
        initialCharOffset = 0,
        restoreRequest = restore,
        pageTurnEvents = MutableSharedFlow(),
        onToggleControls = {},
        onRequestPrevChapterEnd = {},
        onRequestNextChapter = {},
        onRestoreConsumed = { restore = null },
        onProgressChanged = { idx, count, charOffset, _ ->
          progressEvents++
          settledPage = idx
          settledCount = count
          savedOffset = charOffset
        }
      )
    }

    // Frame 0: empty chapter placeholder must NOT record fake 100% progress
    composeTestRule.waitForIdle()
    assertEquals("Empty placeholder frame must not persist progress", 0, progressEvents)

    // Frame 1: real chapter loads from Room with initial ScrollRestoreRequest(0, 0)
    title = "第一章 海上灯塔"
    content = buildLongChapter()
    restore = ScrollRestoreRequest(chapterIndex = 0, offset = 0, toEnd = false)
    composeTestRule.waitForIdle()

    assertTrue("Expected multi-page chapter after async load in $mode", settledCount >= 4)
    assertEquals("Should start on page 0 after load in $mode", 0, settledPage)

    val node = composeTestRule.onNodeWithTag("paged_reader_area")

    // Swipe 0 -> 1
    node.performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe 0->1 failed in $mode", 1, settledPage)
    val offset1 = savedOffset
    assertTrue("Page 1 savedOffset must be > 0 after async load in $mode (got $offset1)", offset1 > 0)

    // Swipe 1 -> 2
    node.performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe 1->2 failed in $mode", 2, settledPage)
    val offset2 = savedOffset
    assertTrue("Page 2 savedOffset ($offset2) must exceed Page 1 ($offset1) in $mode", offset2 > offset1)

    // Swipe 2 -> 3
    node.performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe 2->3 failed in $mode", 3, settledPage)
    val offset3 = savedOffset
    assertTrue("Page 3 savedOffset ($offset3) must exceed Page 2 ($offset2) in $mode", offset3 > offset2)

    // Changing font size triggers layoutKey re-anchor: must NOT snap back to page 0!
    fontSize = 19f
    composeTestRule.waitForIdle()
    assertTrue("Font size change snapped back to page 0 in $mode (settledPage=$settledPage)", settledPage >= 2)
  }

  @Test fun asyncLoad_swipeAdvances_slide() = assertAsyncLoadSwipeAdvancesAndNeverSnapsBack(PageTurnMode.SLIDE)
  @Test fun asyncLoad_swipeAdvances_simulation() = assertAsyncLoadSwipeAdvancesAndNeverSnapsBack(PageTurnMode.SIMULATION)
  @Test fun asyncLoad_swipeAdvances_cover() = assertAsyncLoadSwipeAdvancesAndNeverSnapsBack(PageTurnMode.COVER)

  private fun assertZeroMidTurnSlotRecompositions(mode: PageTurnMode) {
    var recompositions = 0
    var settledPage by mutableIntStateOf(0)

    composeTestRule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(
        com.example.ui.components.LocalSlotPageRecompositionObserver provides { _, _ -> recompositions++ }
      ) {
        PagedReaderView(
          chapterIndex = 0,
          totalChapters = 2,
          chapterTitle = "重绘性能测试",
          renderedContent = buildLongChapter(),
          settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = 18f),
          customWatermarkBitmap = null,
          initialCharOffset = 0,
          restoreRequest = null,
          pageTurnEvents = MutableSharedFlow<PageTurnEvent>(),
          onToggleControls = {},
          onRequestPrevChapterEnd = {},
          onRequestNextChapter = {},
          onRestoreConsumed = {},
          onProgressChanged = { idx, _, _, _ -> settledPage = idx }
        )
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(0, settledPage)

    val node = composeTestRule.onNodeWithTag("paged_reader_area")
    // Start a multi-frame horizontal drag across 12 animation steps without releasing yet
    val beforeDrag = recompositions
    node.performTouchInput {
      down(Offset(width * 0.85f, height * 0.5f))
      // Move once to cross touch slop and enter TransitionPhase.NEXT
      moveBy(Offset(-width * 0.08f, 0f), delayMillis = 16L)
    }
    composeTestRule.waitForIdle()
    val afterPhaseEntry = recompositions

    // Now drive 12 mid-turn frames while staying in TransitionPhase.NEXT
    node.performTouchInput {
      repeat(12) {
        moveBy(Offset(-width * 0.03f, 0f), delayMillis = 16L)
      }
    }
    composeTestRule.waitForIdle()
    val midDragRecompositions = recompositions - afterPhaseEntry

    // Release to settle onto page 1
    node.performTouchInput { up() }
    composeTestRule.waitForIdle()
    assertEquals("Drag should settle on page 1 in $mode", 1, settledPage)

    assertEquals(
      "Expected 0 mid-turn SlotPageContent recompositions across 12 drag frames in $mode (before=$beforeDrag, afterEntry=$afterPhaseEntry, total=$recompositions)",
      0,
      midDragRecompositions
    )
  }

  @Test fun stackedPageTurn_simulation_zeroMidTurnSlotRecompositions() =
    assertZeroMidTurnSlotRecompositions(PageTurnMode.SIMULATION)

  @Test fun stackedPageTurn_cover_zeroMidTurnSlotRecompositions() =
    assertZeroMidTurnSlotRecompositions(PageTurnMode.COVER)

  @Test fun stackedPageTurn_fade_zeroMidTurnSlotRecompositions() =
    assertZeroMidTurnSlotRecompositions(PageTurnMode.FADE)
}
