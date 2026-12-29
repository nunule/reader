package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderSettings
import com.example.preferences.ReaderTheme
import com.example.preferences.rememberResolvedFontFamily
import com.example.reader.engine.PageElement
import com.example.reader.engine.PagePaginator
import com.example.reader.engine.ReaderPage
import com.example.reader.engine.StyledReaderBlock
import com.example.ui.theme.BrandIndigo
import com.example.ui.theme.isPixelStyle
import com.example.ui.theme.pixel_dark_primary
import com.example.ui.theme.pixel_light_primary
import com.example.viewmodel.PageTurnEvent
import com.example.viewmodel.ScrollRestoreRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil

internal data class SimulationFrame(
  val rotationYDeg: Float,
  val topAlpha: Float,
  val shadowDimAlpha: Float,
  val foldSheenAlpha: Float
)

@Immutable
private data class RenderSlot(
  val page: ReaderPage,
  val pageIndex: Int,
  val pageCount: Int,
  val chapterIndex: Int,
  val chapterTitle: String
)

private enum class TransitionPhase {
  IDLE,
  FORWARD,
  BACKWARD,
  ELASTIC
}

internal val LocalSlotPageRecompositionObserver = compositionLocalOf<((chapterIndex: Int, pageIndex: Int) -> Unit)?> { null }

private val PLACEHOLDER_PAGES: List<ReaderPage> = listOf(
  ReaderPage(
    pageIndex = 0,
    isFirstPage = true,
    startOffset = 0,
    endOffset = 0,
    text = AnnotatedString(""),
    elements = emptyList()
  )
)

@Immutable
private data class PageRenderStyle(
  val totalChapters: Int,
  val titleStyle: TextStyle,
  val bodyStyle: TextStyle,
  val settings: ReaderSettings,
  val pageTopPad: Dp,
  val pageBottomPad: Dp,
  val titleBottomSpacing: Dp,
  val customWatermarkBitmap: ImageBitmap?,
  val onJumpToChapter: (Int) -> Unit = {}
)

/**
 * Pure gesture resolution helper shared by unit tests and StackedPageReader.
 * Returns +1 for next page, -1 for previous page, or 0 to stay on the current page.
 */
internal fun resolveSwipeDirection(
  dragProgress: Float,
  velocityPxPerSec: Float,
  thresholdFraction: Float = 0.18f,
  velocityThreshold: Float = 750f
): Int {
  return when {
    velocityPxPerSec <= -velocityThreshold && dragProgress > 0.02f -> 1
    velocityPxPerSec >= velocityThreshold && dragProgress < -0.02f -> -1
    dragProgress >= thresholdFraction -> 1
    dragProgress <= -thresholdFraction -> -1
    else -> 0
  }
}

/**
 * Computes 3D flip parameters for the active top page given normalized progress in [0f..1f]
 * (0 = flat facing reader, 1 = completely turned past the left spine).
 */
internal fun computeSimulationFrame(progress: Float): SimulationFrame {
  val p = progress.coerceIn(0f, 1f)
  val rotation = -p * 90f
  val topAlpha = (1f - (p - 0.86f).coerceAtLeast(0f) * 6f).coerceIn(0f, 1f)
  val shadowDimAlpha = (0.30f * (1f - p)).coerceIn(0f, 0.30f)
  val foldSheenAlpha = (0.36f * p).coerceIn(0f, 0.36f)
  return SimulationFrame(
    rotationYDeg = rotation,
    topAlpha = topAlpha,
    shadowDimAlpha = shadowDimAlpha,
    foldSheenAlpha = foldSheenAlpha
  )
}

/**
 * Computes (underAlpha, topAlpha) for cross-fade transitions given |progress| in [0f..1f].
 */
internal fun computeFadeAlphas(progress: Float): Pair<Float, Float> {
  val p = abs(progress).coerceIn(0f, 1f)
  return p to (1f - p)
}

@Composable
fun PagedReaderView(
  chapterIndex: Int,
  totalChapters: Int,
  chapterTitle: String,
  renderedContent: AnnotatedString,
  settings: ReaderSettings,
  customWatermarkBitmap: ImageBitmap?,
  initialCharOffset: Int,
  restoreRequest: ScrollRestoreRequest?,
  pageTurnEvents: SharedFlow<PageTurnEvent>,
  onToggleControls: () -> Unit,
  onRequestPrevChapterEnd: () -> Unit,
  onRequestNextChapter: () -> Unit,
  onRestoreConsumed: () -> Unit,
  onProgressChanged: (pageIndex: Int, pageCount: Int, charOffset: Int, ratio: Float) -> Unit,
  modifier: Modifier = Modifier,
  prevChapterTitle: String? = null,
  prevChapterContent: AnnotatedString? = null,
  nextChapterTitle: String? = null,
  nextChapterContent: AnnotatedString? = null,
  styledBlocks: List<StyledReaderBlock>? = null,
  prevStyledBlocks: List<StyledReaderBlock>? = null,
  nextStyledBlocks: List<StyledReaderBlock>? = null,
  onJumpToChapter: (Int) -> Unit = {},
  onLongPressParagraph: (text: String, startOffset: Int) -> Unit = { _, _ -> },
  isAutoReading: Boolean = false,
  isAutoReadPaused: Boolean = false,
  onToggleAutoReadPause: (() -> Unit)? = null,
  keyboardShortcutsEnabled: Boolean = true
) {
  val density = LocalDensity.current
  val textMeasurer = rememberTextMeasurer()
  val injectedCoordinator = LocalPagedPaginationCoordinator.current
  val paginationCoordinator = injectedCoordinator ?: remember { PagedPaginationCoordinator() }

  val resolvedTitleFontFamily = rememberResolvedFontFamily(
    fontId = settings.selectedFontId,
    customFonts = settings.customFonts,
    weight = (settings.fontWeightValue + 200).coerceIn(400, 1000)
  )
  val resolvedBodyFontFamily = rememberResolvedFontFamily(
    fontId = settings.selectedFontId,
    customFonts = settings.customFonts,
    weight = settings.fontWeightValue
  )

  val titleStyle = remember(
    settings.fontSizeSp,
    settings.fontWeightValue,
    resolvedTitleFontFamily,
    settings.theme.textColor
  ) {
    TextStyle(
      fontSize = (settings.fontSizeSp + 6f).sp,
      fontWeight = settings.titleFontWeight,
      fontFamily = resolvedTitleFontFamily,
      color = settings.theme.textColor,
      lineHeight = (settings.fontSizeSp * 1.45f + 6f).sp
    )
  }

  val bodyStyle = remember(
    settings.fontSizeSp,
    settings.fontWeightValue,
    settings.lineHeightFactor,
    settings.letterSpacingSp,
    resolvedBodyFontFamily,
    settings.theme.textColor
  ) {
    TextStyle(
      fontSize = settings.fontSize,
      fontWeight = settings.bodyFontWeight,
      lineHeight = settings.lineHeight,
      letterSpacing = settings.letterSpacing,
      fontFamily = resolvedBodyFontFamily,
      color = settings.theme.textColor
    )
  }

  val pageTopPad: Dp = settings.marginVertical + 8.dp
  val pageBottomPad: Dp = settings.marginVertical + 34.dp
  val titleBottomSpacing: Dp = 18.dp

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(settings.theme.backgroundColor)
      .statusBarsPadding()
      .navigationBarsPadding()
  ) {
    // Use constraints (exact integers) and ceil(padding) so Text() never wraps onto an extra hidden line
    val horizPadPx = with(density) { ceil((settings.marginHorizontal * 2).toPx()).toInt() }
    val vertPadPx = with(density) { ceil((pageTopPad + pageBottomPad).toPx()).toInt() }
    val titleSpacingPx = with(density) { ceil(titleBottomSpacing.toPx()).toInt() }

    val contentWidthPx = (constraints.maxWidth - horizPadPx).coerceAtLeast(100)
    val contentHeightPx = (constraints.maxHeight - vertPadPx).coerceAtLeast(120)

    val imageVerticalPadPx = with(density) { 16.dp.roundToPx() }
    val captionReservePx = with(density) { 26.dp.roundToPx() }
    val linkRowHeightPx = with(density) { 52.dp.roundToPx() }
    val paragraphSpacingPx = with(density) { settings.paragraphSpacing.roundToPx() }

    val layoutMetrics = remember(
      titleStyle,
      bodyStyle,
      contentWidthPx,
      contentHeightPx,
      titleSpacingPx,
      imageVerticalPadPx,
      captionReservePx,
      linkRowHeightPx,
      paragraphSpacingPx
    ) {
      PaginationLayoutMetrics(
        titleStyle = titleStyle,
        bodyStyle = bodyStyle,
        maxWidthPx = contentWidthPx,
        maxHeightPx = contentHeightPx,
        titleBottomSpacingPx = titleSpacingPx,
        imageVerticalPaddingPx = imageVerticalPadPx,
        captionReservePx = captionReservePx,
        linkRowHeightPx = linkRowHeightPx,
        paragraphSpacingPx = paragraphSpacingPx
      )
    }

    val activeKey = remember(chapterTitle, renderedContent, styledBlocks, layoutMetrics) {
      ChapterPaginationKey.create(
        title = chapterTitle,
        styledBlocks = styledBlocks,
        renderedContent = renderedContent,
        metrics = layoutMetrics
      )
    }

    val prevKey = remember(
      chapterIndex,
      prevChapterTitle,
      prevChapterContent,
      prevStyledBlocks,
      layoutMetrics
    ) {
      if (chapterIndex > 0 && prevChapterTitle != null && (prevStyledBlocks != null || prevChapterContent != null)) {
        ChapterPaginationKey.create(
          title = prevChapterTitle,
          styledBlocks = prevStyledBlocks,
          renderedContent = prevChapterContent,
          metrics = layoutMetrics
        )
      } else null
    }

    val nextKey = remember(
      chapterIndex,
      totalChapters,
      nextChapterTitle,
      nextChapterContent,
      nextStyledBlocks,
      layoutMetrics
    ) {
      if (chapterIndex < totalChapters - 1 && nextChapterTitle != null && (nextStyledBlocks != null || nextChapterContent != null)) {
        ChapterPaginationKey.create(
          title = nextChapterTitle,
          styledBlocks = nextStyledBlocks,
          renderedContent = nextChapterContent,
          metrics = layoutMetrics
        )
      } else null
    }

    var activePaginationState by remember {
      mutableStateOf<Pair<ChapterPaginationKey?, List<ReaderPage>>>(null to emptyList())
    }
    var prevBoundaryState by remember {
      mutableStateOf<Pair<ChapterPaginationKey?, RenderSlot?>>(null to null)
    }
    var nextBoundaryState by remember {
      mutableStateOf<Pair<ChapterPaginationKey?, RenderSlot?>>(null to null)
    }

    val cachedActivePages = remember(activeKey, paginationCoordinator) {
      paginationCoordinator.getCached(activeKey)
    }
    val cachedPrevPages = remember(prevKey, paginationCoordinator) {
      prevKey?.let { paginationCoordinator.getCached(it) }
    }
    val cachedNextPages = remember(nextKey, paginationCoordinator) {
      nextKey?.let { paginationCoordinator.getCached(it) }
    }

    // Paginate active chapter first off composition, then pre-paginate adjacent chapters.
    // Structured cancellation automatically cancels stale jobs when chapter, content, or layout changes.
    LaunchedEffect(
      activeKey,
      prevKey,
      nextKey,
      chapterIndex,
      prevChapterTitle,
      nextChapterTitle,
      textMeasurer,
      paginationCoordinator
    ) {
      val resolvedActive = paginationCoordinator.getCached(activeKey)
        ?: paginationCoordinator.paginateChapter(activeKey, textMeasurer)
      activePaginationState = activeKey to resolvedActive

      if (prevKey != null && prevChapterTitle != null) {
        val prevPages = paginationCoordinator.getCached(prevKey)
          ?: paginationCoordinator.paginateChapter(prevKey, textMeasurer)
        val slot = prevPages.lastOrNull()?.let { lastPage ->
          RenderSlot(
            page = lastPage,
            pageIndex = prevPages.lastIndex,
            pageCount = prevPages.size,
            chapterIndex = chapterIndex - 1,
            chapterTitle = prevChapterTitle
          )
        }
        prevBoundaryState = prevKey to slot
      } else {
        prevBoundaryState = null to null
      }

      if (nextKey != null && nextChapterTitle != null) {
        val nextPages = paginationCoordinator.getCached(nextKey)
          ?: paginationCoordinator.paginateChapter(nextKey, textMeasurer)
        val slot = nextPages.firstOrNull()?.let { firstPage ->
          RenderSlot(
            page = firstPage,
            pageIndex = 0,
            pageCount = nextPages.size,
            chapterIndex = chapterIndex + 1,
            chapterTitle = nextChapterTitle
          )
        }
        nextBoundaryState = nextKey to slot
      } else {
        nextBoundaryState = null to null
      }
    }

    val resolvedActivePages = cachedActivePages
      ?: activePaginationState.takeIf { it.first == activeKey }?.second
    val isPagesReady = resolvedActivePages != null
    val pages = resolvedActivePages ?: PLACEHOLDER_PAGES

    LaunchedEffect(isPagesReady) {
      if (!isPagesReady) {
        while (true) {
          withFrameNanos { }
        }
      }
    }

    val prevBoundarySlot = if (prevKey != null && prevChapterTitle != null) {
      cachedPrevPages?.lastOrNull()?.let { lastPage ->
        RenderSlot(
          page = lastPage,
          pageIndex = cachedPrevPages.lastIndex,
          pageCount = cachedPrevPages.size,
          chapterIndex = chapterIndex - 1,
          chapterTitle = prevChapterTitle
        )
      } ?: prevBoundaryState.takeIf { it.first == prevKey }?.second
    } else null

    val nextBoundarySlot = if (nextKey != null && nextChapterTitle != null) {
      cachedNextPages?.firstOrNull()?.let { firstPage ->
        RenderSlot(
          page = firstPage,
          pageIndex = 0,
          pageCount = cachedNextPages.size,
          chapterIndex = chapterIndex + 1,
          chapterTitle = nextChapterTitle
        )
      } ?: nextBoundaryState.takeIf { it.first == nextKey }?.second
    } else null

    val currentOnJumpToChapter by rememberUpdatedState(onJumpToChapter)

    val renderStyle = remember(
      totalChapters,
      titleStyle,
      bodyStyle,
      settings,
      pageTopPad,
      pageBottomPad,
      titleBottomSpacing,
      customWatermarkBitmap
    ) {
      PageRenderStyle(
        totalChapters = totalChapters,
        titleStyle = titleStyle,
        bodyStyle = bodyStyle,
        settings = settings,
        pageTopPad = pageTopPad,
        pageBottomPad = pageBottomPad,
        titleBottomSpacing = titleBottomSpacing,
        customWatermarkBitmap = customWatermarkBitmap,
        onJumpToChapter = { idx -> currentOnJumpToChapter(idx) }
      )
    }

    val settledPageIndexState = remember { mutableIntStateOf(-1) }
    val settledPageCountState = remember { mutableIntStateOf(0) }

    PagedReaderLiveStatus(
      chapterIndex = chapterIndex,
      chapterTitle = chapterTitle,
      settledPageIndexState = settledPageIndexState,
      settledPageCountState = settledPageCountState
    )

    // Track restore & internal char offset per chapter without feeding live progress back as an input
    key(chapterIndex) {
      val matchingRestore = restoreRequest?.takeIf { it.chapterIndex == chapterIndex }
      var anchorCharOffset by remember {
        mutableIntStateOf(
          when {
            matchingRestore?.toEnd == true -> Int.MAX_VALUE
            matchingRestore != null -> matchingRestore.offset.coerceAtLeast(0)
            else -> initialCharOffset.coerceAtLeast(0)
          }
        )
      }
      var lastHandledRequestId by remember { mutableStateOf<Long?>(null) }

      val anchoredPageIndex = remember(pages, anchorCharOffset) {
        if (anchorCharOffset == Int.MAX_VALUE) {
          pages.lastIndex.coerceAtLeast(0)
        } else {
          PagePaginator.findPageForCharOffset(pages, anchorCharOffset)
            .coerceIn(0, pages.lastIndex.coerceAtLeast(0))
        }
      }

      val currentPages by rememberUpdatedState(pages)
      val currentIsPagesReady by rememberUpdatedState(isPagesReady)
      val currentRenderedContent by rememberUpdatedState(renderedContent)
      val currentStyledBlocks by rememberUpdatedState(styledBlocks)
      val currentOnRestoreConsumed by rememberUpdatedState(onRestoreConsumed)
      val currentOnProgressChanged by rememberUpdatedState(onProgressChanged)
      val currentOnPrevChapter by rememberUpdatedState(onRequestPrevChapterEnd)
      val currentOnNextChapter by rememberUpdatedState(onRequestNextChapter)

      val reportPage: (Int) -> Unit = { pageIdx ->
        if (currentIsPagesReady) {
          val latestPages = currentPages
          val safeIdx = pageIdx.coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
          val page = latestPages.getOrNull(safeIdx)
          val charOffset = page?.startOffset ?: 0
          // Keep anchor synced so font size / margin / mode changes stay on the same text
          anchorCharOffset = charOffset
          val ratio = if (latestPages.size > 1) {
            safeIdx.toFloat() / (latestPages.size - 1).toFloat()
          } else 1f
          // Never persist fake 100% progress during empty placeholder frames
          if (currentRenderedContent.isNotEmpty() || !currentStyledBlocks.isNullOrEmpty() || latestPages.size > 1) {
            settledPageIndexState.intValue = safeIdx
            settledPageCountState.intValue = latestPages.size
            currentOnProgressChanged(safeIdx, latestPages.size, charOffset, ratio)
          }
        }
      }

      if (settings.pageTurnMode == PageTurnMode.SLIDE) {
        SlidePagerReader(
          chapterIndex = chapterIndex,
          totalChapters = totalChapters,
          chapterTitle = chapterTitle,
          pages = pages,
          isPagesReady = isPagesReady,
          prevBoundarySlot = prevBoundarySlot,
          nextBoundarySlot = nextBoundarySlot,
          anchoredPageIndex = anchoredPageIndex,
          matchingRestore = matchingRestore,
          lastHandledRequestId = lastHandledRequestId,
          onMarkRestoreHandled = { reqId ->
            lastHandledRequestId = reqId
            currentOnRestoreConsumed()
          },
          onUpdateAnchor = { offset -> anchorCharOffset = offset },
          renderStyle = renderStyle,
          pageTurnEvents = pageTurnEvents,
          onToggleControls = onToggleControls,
          onLongPressParagraph = onLongPressParagraph,
          onRequestPrevChapterEnd = { currentOnPrevChapter() },
          onRequestNextChapter = { currentOnNextChapter() },
          onPageSettled = reportPage,
          isAutoReading = isAutoReading,
          isAutoReadPaused = isAutoReadPaused,
          onToggleAutoReadPause = onToggleAutoReadPause,
          keyboardShortcutsEnabled = keyboardShortcutsEnabled
        )
      } else {
        StackedPageReader(
          chapterIndex = chapterIndex,
          totalChapters = totalChapters,
          chapterTitle = chapterTitle,
          pages = pages,
          isPagesReady = isPagesReady,
          prevBoundarySlot = prevBoundarySlot,
          nextBoundarySlot = nextBoundarySlot,
          anchoredPageIndex = anchoredPageIndex,
          matchingRestore = matchingRestore,
          lastHandledRequestId = lastHandledRequestId,
          onMarkRestoreHandled = { reqId ->
            lastHandledRequestId = reqId
            currentOnRestoreConsumed()
          },
          onUpdateAnchor = { offset -> anchorCharOffset = offset },
          mode = settings.pageTurnMode,
          renderStyle = renderStyle,
          pageTurnEvents = pageTurnEvents,
          onToggleControls = onToggleControls,
          onLongPressParagraph = onLongPressParagraph,
          onRequestPrevChapterEnd = { currentOnPrevChapter() },
          onRequestNextChapter = { currentOnNextChapter() },
          onPageSettled = reportPage,
          isAutoReading = isAutoReading,
          isAutoReadPaused = isAutoReadPaused,
          onToggleAutoReadPause = onToggleAutoReadPause,
          keyboardShortcutsEnabled = keyboardShortcutsEnabled
        )
      }
    }
  }
}

private fun extractLongPressedParagraph(page: ReaderPage, fractionY: Float): Pair<String, Int>? {
  val textSegments = page.elements.filterIsInstance<PageElement.TextSegment>()
    .filter { it.text.text.isNotBlank() }
  if (textSegments.isEmpty()) {
    val raw = page.text.text.trim()
    return if (raw.isNotEmpty()) raw to page.startOffset else null
  }
  val idx = (fractionY.coerceIn(0f, 0.999f) * textSegments.size).toInt().coerceIn(0, textSegments.lastIndex)
  val chosen = textSegments[idx].text.text.trim()
  var approxOffset = page.startOffset
  for (i in 0 until idx) {
    approxOffset += textSegments[i].text.length + 1
  }
  return if (chosen.isNotEmpty()) chosen to approxOffset else null
}

/**
 * Horizontal slide mode backed directly by Compose HorizontalPager.
 * Includes virtual leading/trailing boundary slots for prev/next chapters so swiping, tapping,
 * or pressing volume keys past the chapter boundary executes a seamless native horizontal slide.
 */
@Composable
private fun SlidePagerReader(
  chapterIndex: Int,
  totalChapters: Int,
  chapterTitle: String,
  pages: List<ReaderPage>,
  isPagesReady: Boolean,
  prevBoundarySlot: RenderSlot?,
  nextBoundarySlot: RenderSlot?,
  anchoredPageIndex: Int,
  matchingRestore: ScrollRestoreRequest?,
  lastHandledRequestId: Long?,
  onMarkRestoreHandled: (Long) -> Unit,
  onUpdateAnchor: (Int) -> Unit,
  renderStyle: PageRenderStyle,
  pageTurnEvents: SharedFlow<PageTurnEvent>,
  onToggleControls: () -> Unit,
  onLongPressParagraph: (String, Int) -> Unit,
  onRequestPrevChapterEnd: () -> Unit,
  onRequestNextChapter: () -> Unit,
  onPageSettled: (Int) -> Unit,
  isAutoReading: Boolean = false,
  isAutoReadPaused: Boolean = false,
  onToggleAutoReadPause: (() -> Unit)? = null,
  keyboardShortcutsEnabled: Boolean = true
) {
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val focusRequester = remember { FocusRequester() }
  val currentOnToggleAutoReadPause by rememberUpdatedState(onToggleAutoReadPause)

  LaunchedEffect(keyboardShortcutsEnabled) {
    if (keyboardShortcutsEnabled) {
      runCatching { focusRequester.requestFocus() }
    }
  }

  val hasPrevBoundary = prevBoundarySlot != null
  val hasNextBoundary = nextBoundarySlot != null
  val currentStartSlot = if (hasPrevBoundary) 1 else 0

  val slots = remember(pages, prevBoundarySlot, nextBoundarySlot, chapterIndex, chapterTitle) {
    buildList {
      if (prevBoundarySlot != null) add(prevBoundarySlot)
      pages.forEachIndexed { idx, p ->
        add(RenderSlot(p, idx, pages.size, chapterIndex, chapterTitle))
      }
      if (nextBoundarySlot != null) add(nextBoundarySlot)
    }
  }

  val pagerState = rememberPagerState(
    initialPage = (currentStartSlot + anchoredPageIndex).coerceIn(0, slots.lastIndex.coerceAtLeast(0)),
    pageCount = { slots.size.coerceAtLeast(1) }
  )

  val currentPages by rememberUpdatedState(pages)
  val currentSlots by rememberUpdatedState(slots)
  val currentHasPrevBoundary by rememberUpdatedState(hasPrevBoundary)
  val currentHasNextBoundary by rememberUpdatedState(hasNextBoundary)
  val currentStartSlotState by rememberUpdatedState(currentStartSlot)
  val currentAnchoredPage by rememberUpdatedState(anchoredPageIndex)
  val currentOnPageSettled by rememberUpdatedState(onPageSettled)
  val currentOnMarkRestoreHandled by rememberUpdatedState(onMarkRestoreHandled)
  val currentOnUpdateAnchor by rememberUpdatedState(onUpdateAnchor)
  val currentOnPrevChapter by rememberUpdatedState(onRequestPrevChapterEnd)
  val currentOnNextChapter by rememberUpdatedState(onRequestNextChapter)
  val currentOnToggleControls by rememberUpdatedState(onToggleControls)
  val currentOnLongPressParagraph by rememberUpdatedState(onLongPressParagraph)

  var boundaryDispatched by remember(chapterIndex) { mutableStateOf(false) }

  val layoutKey = remember(
    pages.size,
    pages.firstOrNull()?.startOffset,
    pages.firstOrNull()?.endOffset,
    pages.lastOrNull()?.startOffset,
    pages.lastOrNull()?.endOffset,
    hasPrevBoundary,
    hasNextBoundary
  ) {
    listOf(
      pages.size,
      pages.firstOrNull()?.startOffset,
      pages.firstOrNull()?.endOffset,
      pages.lastOrNull()?.startOffset,
      pages.lastOrNull()?.endOffset,
      hasPrevBoundary,
      hasNextBoundary
    )
  }

  // Handle explicit chapter-restore / bookmark jumps once per unique requestId
  LaunchedEffect(matchingRestore?.requestId, isPagesReady, pages.size, currentStartSlot) {
    if (!isPagesReady) return@LaunchedEffect
    val req = matchingRestore ?: return@LaunchedEffect
    if (req.requestId != lastHandledRequestId) {
      val latestPages = currentPages
      val targetOffset = if (req.toEnd) Int.MAX_VALUE else req.offset.coerceAtLeast(0)
      currentOnUpdateAnchor(targetOffset)
      val targetPage = if (req.toEnd) {
        latestPages.lastIndex.coerceAtLeast(0)
      } else {
        PagePaginator.findPageForCharOffset(latestPages, targetOffset)
          .coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
      }
      val targetSlot = (currentStartSlotState + targetPage).coerceIn(0, currentSlots.lastIndex.coerceAtLeast(0))
      pagerState.scrollToPage(targetSlot)
      currentOnMarkRestoreHandled(req.requestId)
      currentOnPageSettled(targetPage)
    }
  }

  // Re-anchor cleanly ONLY when pagination layout actually changes (font size, margins, chapter load)
  LaunchedEffect(layoutKey, isPagesReady) {
    if (!isPagesReady) return@LaunchedEffect
    val hasPendingRestore = matchingRestore != null && matchingRestore.requestId != lastHandledRequestId
    if (hasPendingRestore) return@LaunchedEffect
    val latestPages = currentPages
    val clampedPage = currentAnchoredPage.coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
    val targetSlot = (currentStartSlotState + clampedPage).coerceIn(0, currentSlots.lastIndex.coerceAtLeast(0))
    if (pagerState.currentPage != targetSlot) {
      pagerState.scrollToPage(targetSlot)
    }
    currentOnPageSettled(clampedPage)
  }

  // Report settled page or trigger seamless cross-chapter switch when landing on a boundary slot
  LaunchedEffect(pagerState) {
    snapshotFlow { pagerState.settledPage }
      .distinctUntilChanged()
      .collect { settledSlot ->
        val startSlot = currentStartSlotState
        val lastSlot = currentSlots.lastIndex
        when {
          currentHasPrevBoundary && settledSlot == 0 -> {
            if (!boundaryDispatched) {
              boundaryDispatched = true
              currentOnPrevChapter()
            }
          }
          currentHasNextBoundary && settledSlot == lastSlot -> {
            if (!boundaryDispatched) {
              boundaryDispatched = true
              currentOnNextChapter()
            }
          }
          else -> {
            boundaryDispatched = false
            val pageIdx = (settledSlot - startSlot).coerceIn(0, currentPages.lastIndex.coerceAtLeast(0))
            currentOnPageSettled(pageIdx)
          }
        }
      }
  }

  var slideJob by remember { mutableStateOf<Job?>(null) }
  var pendingSlideSlot by remember { mutableStateOf<Int?>(null) }
  val turnTo: (Int) -> Unit = { delta ->
    val totalSlotCount = currentSlots.size
    val baseSlot = pendingSlideSlot ?: pagerState.targetPage
    val targetSlot = baseSlot + delta
    slideJob?.cancel()
    when {
      targetSlot < 0 -> {
        pendingSlideSlot = null
        slideJob = null
        if (chapterIndex > 0) currentOnPrevChapter()
      }
      targetSlot >= totalSlotCount -> {
        pendingSlideSlot = null
        slideJob = null
        if (chapterIndex < totalChapters - 1) currentOnNextChapter()
      }
      else -> {
        pendingSlideSlot = targetSlot
        slideJob = scope.launch {
          try {
            pagerState.animateScrollToPage(
              page = targetSlot,
              animationSpec = tween(durationMillis = 250)
            )
          } finally {
            if (pendingSlideSlot == targetSlot) pendingSlideSlot = null
          }
        }
      }
    }
  }

  LaunchedEffect(pagerState) {
    pageTurnEvents.collect { event ->
      when (event) {
        PageTurnEvent.NEXT -> turnTo(1)
        PageTurnEvent.PREV -> turnTo(-1)
      }
    }
  }

  // Fallback overscroll edge connection only when boundary slots aren't provided
  val edgeScrollConnection = remember(chapterIndex, totalChapters, hasPrevBoundary, hasNextBoundary) {
    object : NestedScrollConnection {
      var overscrollX = 0f

      override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource
      ): Offset {
        if (source == NestedScrollSource.UserInput) {
          val atStart = !currentHasPrevBoundary && pagerState.currentPage == 0 && chapterIndex > 0
          val atEnd = !currentHasNextBoundary && pagerState.currentPage >= currentSlots.lastIndex && chapterIndex < totalChapters - 1
          if (atStart && available.x > 0f) {
            overscrollX += available.x
          } else if (atEnd && available.x < 0f) {
            overscrollX += available.x
          } else if (abs(consumed.x) > 1f) {
            overscrollX = 0f
          }
        }
        return Offset.Zero
      }

      override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val threshold = with(density) { 56.dp.toPx() }
        val atStart = !currentHasPrevBoundary && pagerState.currentPage == 0 && chapterIndex > 0
        val atEnd = !currentHasNextBoundary && pagerState.currentPage >= currentSlots.lastIndex && chapterIndex < totalChapters - 1
        val triggeredPrev = atStart && (overscrollX > threshold || available.x > 900f)
        val triggeredNext = atEnd && (overscrollX < -threshold || available.x < -900f)
        overscrollX = 0f
        if (triggeredPrev) {
          currentOnPrevChapter()
        } else if (triggeredNext) {
          currentOnNextChapter()
        }
        return Velocity.Zero
      }
    }
  }

  HorizontalPager(
    state = pagerState,
    beyondViewportPageCount = 1,
    key = { slotIdx ->
      val s = slots.getOrNull(slotIdx)
      if (s != null) "ch_${s.chapterIndex}_p_${s.pageIndex}_$slotIdx" else "empty_$slotIdx"
    },
    modifier = Modifier
      .fillMaxSize()
      .readerAccessibilityControls(
        onPreviousPage = { turnTo(-1) },
        onNextPage = { turnTo(1) },
        onToggleControls = { currentOnToggleControls() },
        onToggleAutoReadPause = currentOnToggleAutoReadPause,
        isAutoReading = isAutoReading,
        isAutoReadPaused = isAutoReadPaused,
        onHighlightParagraph = {
          val slot = currentSlots.getOrNull(pagerState.currentPage)
          if (slot != null && slot.chapterIndex == chapterIndex) {
            val extracted = extractLongPressedParagraph(slot.page, 0.5f)
              ?: extractLongPressedParagraph(slot.page, 0f)
            extracted?.let { (para, startOff) ->
              currentOnLongPressParagraph(para, startOff)
            }
          }
        },
        keyboardShortcutsEnabled = keyboardShortcutsEnabled,
        characterShortcutMode = renderStyle.settings.characterShortcutMode,
        focusRequester = focusRequester
      )
      .nestedScroll(edgeScrollConnection)
      .pointerInput(renderStyle.settings.tapToTurnPageEnabled, renderStyle.settings.tapZonePreset, chapterIndex) {
        detectTapGestures(
          onLongPress = { offset ->
            val slot = currentSlots.getOrNull(pagerState.currentPage)
            if (slot != null && slot.chapterIndex == chapterIndex) {
              val fracY = offset.y / size.height.coerceAtLeast(1).toFloat()
              extractLongPressedParagraph(slot.page, fracY)?.let { (para, startOff) ->
                currentOnLongPressParagraph(para, startOff)
              }
            }
          },
          onTap = { offset ->
            val w = size.width.coerceAtLeast(1).toFloat()
            when (
              resolveTapZoneAction(
                tapFractionX = offset.x / w,
                preset = renderStyle.settings.tapZonePreset,
                tapToTurnEnabled = renderStyle.settings.tapToTurnPageEnabled
              )
            ) {
              -1 -> turnTo(-1)
              1 -> turnTo(1)
              else -> currentOnToggleControls()
            }
          }
        )
      }
      .testTag("paged_reader_area")
  ) { slotIdx ->
    val slot = slots.getOrNull(slotIdx) ?: slots.first()
    SlotPageContent(slot = slot, renderStyle = renderStyle)
  }
}

/**
 * Deterministic 2-layer painter's-algorithm pager for COVER, SIMULATION, FADE, and NONE.
 * Renders adjacent chapter boundary slots directly inside the 2-layer transition so turning
 * from the last page of Chapter N to Page 1 of Chapter N+1 (or back to Chapter N-1's last page)
 * plays the exact same Cover / 3D Simulation / Fade animation smoothly without jarring cuts.
 */
@Composable
private fun StackedPageReader(
  chapterIndex: Int,
  totalChapters: Int,
  chapterTitle: String,
  pages: List<ReaderPage>,
  isPagesReady: Boolean,
  prevBoundarySlot: RenderSlot?,
  nextBoundarySlot: RenderSlot?,
  anchoredPageIndex: Int,
  matchingRestore: ScrollRestoreRequest?,
  lastHandledRequestId: Long?,
  onMarkRestoreHandled: (Long) -> Unit,
  onUpdateAnchor: (Int) -> Unit,
  mode: PageTurnMode,
  renderStyle: PageRenderStyle,
  pageTurnEvents: SharedFlow<PageTurnEvent>,
  onToggleControls: () -> Unit,
  onLongPressParagraph: (String, Int) -> Unit,
  onRequestPrevChapterEnd: () -> Unit,
  onRequestNextChapter: () -> Unit,
  onPageSettled: (Int) -> Unit,
  isAutoReading: Boolean = false,
  isAutoReadPaused: Boolean = false,
  onToggleAutoReadPause: (() -> Unit)? = null,
  keyboardShortcutsEnabled: Boolean = true
) {
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val focusRequester = remember { FocusRequester() }
  val currentOnToggleAutoReadPause by rememberUpdatedState(onToggleAutoReadPause)

  LaunchedEffect(keyboardShortcutsEnabled, mode) {
    if (keyboardShortcutsEnabled) {
      runCatching { focusRequester.requestFocus() }
    }
  }

  var currentPage by remember { mutableIntStateOf(anchoredPageIndex.coerceIn(0, pages.lastIndex.coerceAtLeast(0))) }
  // animProgress in [-1f..1f]: >0 turning forward to next page/chapter, <0 turning backward to prev page/chapter
  val animProgress = remember { Animatable(0f) }
  var turnJob by remember { mutableStateOf<Job?>(null) }
  var pendingTargetPage by remember { mutableStateOf<Int?>(null) }
  var chapterTransitionInFlight by remember { mutableStateOf(false) }

  val currentPages by rememberUpdatedState(pages)
  val currentPrevBoundary by rememberUpdatedState(prevBoundarySlot)
  val currentNextBoundary by rememberUpdatedState(nextBoundarySlot)
  val currentAnchoredPage by rememberUpdatedState(anchoredPageIndex)
  val currentOnPageSettled by rememberUpdatedState(onPageSettled)
  val currentOnMarkRestoreHandled by rememberUpdatedState(onMarkRestoreHandled)
  val currentOnUpdateAnchor by rememberUpdatedState(onUpdateAnchor)
  val currentOnPrevChapter by rememberUpdatedState(onRequestPrevChapterEnd)
  val currentOnNextChapter by rememberUpdatedState(onRequestNextChapter)
  val currentOnToggleControls by rememberUpdatedState(onToggleControls)
  val currentOnLongPressParagraph by rememberUpdatedState(onLongPressParagraph)

  val layoutKey = remember(
    pages.size,
    pages.firstOrNull()?.startOffset,
    pages.firstOrNull()?.endOffset,
    pages.lastOrNull()?.startOffset,
    pages.lastOrNull()?.endOffset
  ) {
    listOf(
      pages.size,
      pages.firstOrNull()?.startOffset,
      pages.firstOrNull()?.endOffset,
      pages.lastOrNull()?.startOffset,
      pages.lastOrNull()?.endOffset
    )
  }

  // Handle explicit chapter-restore / bookmark jumps once per unique requestId
  LaunchedEffect(matchingRestore?.requestId, isPagesReady, pages.size) {
    if (!isPagesReady) return@LaunchedEffect
    val req = matchingRestore ?: return@LaunchedEffect
    if (req.requestId != lastHandledRequestId) {
      turnJob?.cancel()
      turnJob = null
      pendingTargetPage = null
      chapterTransitionInFlight = false
      val latestPages = currentPages
      val targetOffset = if (req.toEnd) Int.MAX_VALUE else req.offset.coerceAtLeast(0)
      currentOnUpdateAnchor(targetOffset)
      val targetPage = if (req.toEnd) {
        latestPages.lastIndex.coerceAtLeast(0)
      } else {
        PagePaginator.findPageForCharOffset(latestPages, targetOffset)
          .coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
      }
      currentPage = targetPage
      animProgress.snapTo(0f)
      currentOnMarkRestoreHandled(req.requestId)
      currentOnPageSettled(targetPage)
    }
  }

  // Re-anchor cleanly ONLY when pagination layout actually changes (font size, margins, chapter load)
  LaunchedEffect(layoutKey, isPagesReady) {
    if (!isPagesReady) return@LaunchedEffect
    val hasPendingRestore = matchingRestore != null && matchingRestore.requestId != lastHandledRequestId
    if (hasPendingRestore) return@LaunchedEffect
    turnJob?.cancel()
    turnJob = null
    pendingTargetPage = null
    chapterTransitionInFlight = false
    val latestPages = currentPages
    val clamped = currentAnchoredPage.coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
    if (currentPage != clamped) {
      currentPage = clamped
    }
    animProgress.snapTo(0f)
    currentOnPageSettled(currentPage)
  }

  val modeDurationMs = when (mode) {
    PageTurnMode.SIMULATION -> 320
    PageTurnMode.COVER -> 270
    PageTurnMode.FADE -> 220
    else -> 240
  }

  val animateCrossChapter: (forward: Boolean, fromCurrentProgress: Boolean) -> Unit = { forward, fromCurrent ->
    if (!chapterTransitionInFlight) {
      val hasBoundary = if (forward) currentNextBoundary != null else currentPrevBoundary != null
      val canSwitch = if (forward) chapterIndex < totalChapters - 1 else chapterIndex > 0
      if (canSwitch) {
        if (mode == PageTurnMode.NONE || !hasBoundary) {
          turnJob?.cancel()
          turnJob = scope.launch {
            animProgress.snapTo(0f)
            if (forward) currentOnNextChapter() else currentOnPrevChapter()
          }
        } else {
          chapterTransitionInFlight = true
          turnJob?.cancel()
          turnJob = scope.launch {
            try {
              if (!fromCurrent) animProgress.snapTo(0f)
              val remaining = (1f - abs(animProgress.value)).coerceIn(0.18f, 1f)
              animProgress.animateTo(
                targetValue = if (forward) 1f else -1f,
                animationSpec = tween(durationMillis = (modeDurationMs * remaining).toInt().coerceAtLeast(100))
              )
              // Keep animProgress at ±1f so the incoming chapter page stays seamlessly on screen during chapter swap
              if (forward) currentOnNextChapter() else currentOnPrevChapter()
            } finally {
              chapterTransitionInFlight = false
            }
          }
        }
      }
    }
  }

  val startTurn: (Int) -> Unit = { delta ->
    if (delta != 0 && !chapterTransitionInFlight) {
      val latestPages = currentPages
      val base = pendingTargetPage ?: currentPage
      val target = base + delta
      turnJob?.cancel()
      when {
        target < 0 -> {
          pendingTargetPage = null
          if (chapterIndex > 0) {
            animateCrossChapter(false, false)
          } else {
            turnJob = scope.launch { animProgress.snapTo(0f) }
          }
        }
        target >= latestPages.size -> {
          pendingTargetPage = null
          if (chapterIndex < totalChapters - 1) {
            animateCrossChapter(true, false)
          } else {
            turnJob = scope.launch { animProgress.snapTo(0f) }
          }
        }
        mode == PageTurnMode.NONE -> {
          pendingTargetPage = null
          currentPage = target
          turnJob = scope.launch { animProgress.snapTo(0f) }
          currentOnPageSettled(target)
        }
        else -> {
          if (pendingTargetPage != null && pendingTargetPage != currentPage) {
            currentPage = pendingTargetPage!!.coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
            currentOnPageSettled(currentPage)
          }
          pendingTargetPage = target
          val goal = if (delta > 0) 1f else -1f
          turnJob = scope.launch {
            animProgress.snapTo(0f)
            animProgress.animateTo(
              targetValue = goal,
              animationSpec = tween(durationMillis = modeDurationMs)
            )
            currentPage = target
            if (pendingTargetPage == target) pendingTargetPage = null
            animProgress.snapTo(0f)
            currentOnPageSettled(target)
          }
        }
      }
    }
  }

  // Listen to Volume Key page turns
  LaunchedEffect(chapterIndex, mode) {
    pageTurnEvents.collect { event ->
      when (event) {
        PageTurnEvent.NEXT -> startTurn(1)
        PageTurnEvent.PREV -> startTurn(-1)
      }
    }
  }

  val safeCurrent = currentPage.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
  val activePage = pages.getOrNull(safeCurrent) ?: pages.first()
  val activeSlot = remember(activePage, safeCurrent, pages.size, chapterIndex, chapterTitle) {
    RenderSlot(activePage, safeCurrent, pages.size, chapterIndex, chapterTitle)
  }
  val nextPage = pages.getOrNull(safeCurrent + 1)
  val nextSlot = remember(nextPage, safeCurrent, pages.size, chapterIndex, chapterTitle, nextBoundarySlot) {
    nextPage?.let {
      RenderSlot(it, safeCurrent + 1, pages.size, chapterIndex, chapterTitle)
    } ?: nextBoundarySlot
  }
  val prevPage = pages.getOrNull(safeCurrent - 1)
  val prevSlot = remember(prevPage, safeCurrent, pages.size, chapterIndex, chapterTitle, prevBoundarySlot) {
    prevPage?.let {
      RenderSlot(it, safeCurrent - 1, pages.size, chapterIndex, chapterTitle)
    } ?: prevBoundarySlot
  }

  val hasNextSlot = nextSlot != null
  val hasPrevSlot = prevSlot != null
  val transitionPhase by remember(mode, hasNextSlot, hasPrevSlot) {
    derivedStateOf {
      val progress = animProgress.value
      when {
        mode == PageTurnMode.NONE || abs(progress) < 0.0005f -> TransitionPhase.IDLE
        progress > 0f && hasNextSlot -> TransitionPhase.FORWARD
        progress < 0f && hasPrevSlot -> TransitionPhase.BACKWARD
        else -> TransitionPhase.ELASTIC
      }
    }
  }
  val forwardProgressProvider = remember(animProgress) {
    { animProgress.value.coerceIn(0f, 1f) }
  }
  val backwardProgressProvider = remember(animProgress) {
    { abs(animProgress.value).coerceIn(0f, 1f) }
  }
  val elasticModifier = remember(animProgress) {
    Modifier.graphicsLayer {
      translationX = (-animProgress.value * 90f).coerceIn(-48f, 48f)
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .clipToBounds()
      .readerAccessibilityControls(
        onPreviousPage = { startTurn(-1) },
        onNextPage = { startTurn(1) },
        onToggleControls = { currentOnToggleControls() },
        onToggleAutoReadPause = currentOnToggleAutoReadPause,
        isAutoReading = isAutoReading,
        isAutoReadPaused = isAutoReadPaused,
        onHighlightParagraph = {
          val page = currentPages.getOrNull(currentPage.coerceIn(0, currentPages.lastIndex.coerceAtLeast(0)))
          if (page != null) {
            val extracted = extractLongPressedParagraph(page, 0.5f)
              ?: extractLongPressedParagraph(page, 0f)
            extracted?.let { (para, startOff) ->
              currentOnLongPressParagraph(para, startOff)
            }
          }
        },
        keyboardShortcutsEnabled = keyboardShortcutsEnabled,
        characterShortcutMode = renderStyle.settings.characterShortcutMode,
        focusRequester = focusRequester
      )
      .pointerInput(renderStyle.settings.tapToTurnPageEnabled, renderStyle.settings.tapZonePreset, mode, chapterIndex) {
        detectTapGestures(
          onLongPress = { offset ->
            val page = currentPages.getOrNull(currentPage.coerceIn(0, currentPages.lastIndex.coerceAtLeast(0)))
            if (page != null) {
              val fracY = offset.y / size.height.coerceAtLeast(1).toFloat()
              extractLongPressedParagraph(page, fracY)?.let { (para, startOff) ->
                currentOnLongPressParagraph(para, startOff)
              }
            }
          },
          onTap = { offset ->
            val w = size.width.coerceAtLeast(1).toFloat()
            when (
              resolveTapZoneAction(
                tapFractionX = offset.x / w,
                preset = renderStyle.settings.tapZonePreset,
                tapToTurnEnabled = renderStyle.settings.tapToTurnPageEnabled
              )
            ) {
              -1 -> startTurn(-1)
              1 -> startTurn(1)
              else -> currentOnToggleControls()
            }
          }
        )
      }
      .pointerInput(mode, chapterIndex, totalChapters) {
        val velocityTracker = VelocityTracker()
        var totalDragX = 0f

        detectHorizontalDragGestures(
          onDragStart = {
            velocityTracker.resetTracking()
            totalDragX = 0f
            chapterTransitionInFlight = false
            turnJob?.cancel()
            turnJob = null
            val latestPages = currentPages
            val pending = pendingTargetPage
            if (pending != null) {
              currentPage = pending.coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
              pendingTargetPage = null
              currentOnPageSettled(currentPage)
            }
            scope.launch { animProgress.snapTo(0f) }
          },
          onHorizontalDrag = { change, dragAmount ->
            change.consume()
            velocityTracker.addPosition(change.uptimeMillis, change.position)
            totalDragX += dragAmount
            val latestPages = currentPages
            val widthPx = size.width.coerceAtLeast(1).toFloat()
            val rawProgress = -totalDragX / widthPx
            val hasPrev = currentPage > 0 || chapterIndex > 0
            val hasNext = currentPage < latestPages.lastIndex || chapterIndex < totalChapters - 1
            val atLastWithoutPreview = currentPage >= latestPages.lastIndex && currentNextBoundary == null
            val atFirstWithoutPreview = currentPage <= 0 && currentPrevBoundary == null
            val clamped = when {
              rawProgress > 0f && !hasNext -> 0f
              rawProgress < 0f && !hasPrev -> 0f
              rawProgress > 0f && atLastWithoutPreview -> rawProgress.coerceIn(0f, 0.35f)
              rawProgress < 0f && atFirstWithoutPreview -> rawProgress.coerceIn(-0.35f, 0f)
              else -> rawProgress.coerceIn(-1f, 1f)
            }
            if (mode != PageTurnMode.NONE) {
              scope.launch { animProgress.snapTo(clamped) }
            }
          },
          onDragEnd = {
            val latestPages = currentPages
            val velocityX = velocityTracker.calculateVelocity().x
            val widthPx = size.width.coerceAtLeast(1).toFloat()
            val rawProgress = (-totalDragX / widthPx).coerceIn(-1f, 1f)
            val direction = resolveSwipeDirection(rawProgress, velocityX)

            when {
              direction > 0 && currentPage >= latestPages.lastIndex && chapterIndex < totalChapters - 1 -> {
                animateCrossChapter(true, true)
              }
              direction < 0 && currentPage <= 0 && chapterIndex > 0 -> {
                animateCrossChapter(false, true)
              }
              direction > 0 && currentPage < latestPages.lastIndex -> {
                val target = currentPage + 1
                if (mode == PageTurnMode.NONE) {
                  currentPage = target
                  currentOnPageSettled(target)
                } else {
                  pendingTargetPage = target
                  turnJob = scope.launch {
                    val remaining = (1f - abs(animProgress.value)).coerceIn(0.15f, 1f)
                    animProgress.animateTo(
                      targetValue = 1f,
                      animationSpec = tween(durationMillis = (modeDurationMs * remaining).toInt().coerceAtLeast(90))
                    )
                    currentPage = target
                    if (pendingTargetPage == target) pendingTargetPage = null
                    animProgress.snapTo(0f)
                    currentOnPageSettled(target)
                  }
                }
              }
              direction < 0 && currentPage > 0 -> {
                val target = currentPage - 1
                if (mode == PageTurnMode.NONE) {
                  currentPage = target
                  currentOnPageSettled(target)
                } else {
                  pendingTargetPage = target
                  turnJob = scope.launch {
                    val remaining = (1f - abs(animProgress.value)).coerceIn(0.15f, 1f)
                    animProgress.animateTo(
                      targetValue = -1f,
                      animationSpec = tween(durationMillis = (modeDurationMs * remaining).toInt().coerceAtLeast(90))
                    )
                    currentPage = target
                    if (pendingTargetPage == target) pendingTargetPage = null
                    animProgress.snapTo(0f)
                    currentOnPageSettled(target)
                  }
                }
              }
              else -> {
                if (mode != PageTurnMode.NONE) {
                  turnJob = scope.launch {
                    animProgress.animateTo(0f, animationSpec = tween(durationMillis = 160))
                  }
                }
              }
            }
          },
          onDragCancel = {
            if (mode != PageTurnMode.NONE) {
              turnJob = scope.launch {
                animProgress.animateTo(0f, animationSpec = tween(durationMillis = 160))
              }
            }
          }
        )
      }
      .testTag("paged_reader_area")
  ) {
    when (transitionPhase) {
      TransitionPhase.IDLE -> {
        SlotPageContent(slot = activeSlot, renderStyle = renderStyle)
      }

      TransitionPhase.FORWARD -> {
        // Forward turn (including last page -> next chapter first page!)
        val targetNext = nextSlot
        if (targetNext != null) {
          RenderTransitionLayers(
            mode = mode,
            underSlot = targetNext,
            topSlot = activeSlot,
            progressProvider = forwardProgressProvider,
            isForward = true,
            density = density.density,
            renderStyle = renderStyle
          )
        } else {
          SlotPageContent(slot = activeSlot, renderStyle = renderStyle)
        }
      }

      TransitionPhase.BACKWARD -> {
        // Backward turn (including first page -> previous chapter last page!)
        val targetPrev = prevSlot
        if (targetPrev != null) {
          RenderTransitionLayers(
            mode = mode,
            underSlot = activeSlot,
            topSlot = targetPrev,
            progressProvider = backwardProgressProvider,
            isForward = false,
            density = density.density,
            renderStyle = renderStyle
          )
        } else {
          SlotPageContent(slot = activeSlot, renderStyle = renderStyle)
        }
      }

      TransitionPhase.ELASTIC -> {
        SlotPageContent(
          slot = activeSlot,
          renderStyle = renderStyle,
          modifier = elasticModifier
        )
      }
    }
  }
}

@Composable
private fun RenderTransitionLayers(
  mode: PageTurnMode,
  underSlot: RenderSlot,
  topSlot: RenderSlot,
  progressProvider: () -> Float,
  isForward: Boolean,
  density: Float,
  renderStyle: PageRenderStyle
) {
  // For COVER & SIMULATION:
  // - Forward: topSlot (current) starts flat (0) and leaves toward left (1); underSlot (next) stays underneath.
  // - Backward: topSlot (prev) starts offscreen/turned (1) and returns flat (0); underSlot (current) stays underneath.
  when (mode) {
    PageTurnMode.COVER -> {
      val underModifier = remember(progressProvider, isForward) {
        Modifier.drawWithContent {
          drawContent()
          val p = progressProvider().coerceIn(0f, 1f)
          val liftProgress = if (isForward) p else (1f - p)
          val underDim = (0.26f * (1f - liftProgress)).coerceIn(0f, 0.26f)
          drawRect(Color.Black.copy(alpha = underDim))
        }
      }
      val topModifier = remember(progressProvider, isForward) {
        Modifier
          .graphicsLayer {
            val p = progressProvider().coerceIn(0f, 1f)
            val liftProgress = if (isForward) p else (1f - p)
            translationX = -liftProgress * size.width
          }
          .drawWithContent {
            drawContent()
            val shadowW = 24.dp.toPx()
            drawRect(
              brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.24f)),
                startX = size.width - shadowW,
                endX = size.width
              ),
              topLeft = Offset(size.width - shadowW, 0f),
              size = Size(shadowW, size.height)
            )
          }
      }
      SlotPageContent(
        slot = underSlot,
        renderStyle = renderStyle,
        modifier = underModifier
      )
      SlotPageContent(
        slot = topSlot,
        renderStyle = renderStyle,
        modifier = topModifier
      )
    }

    PageTurnMode.SIMULATION -> {
      val underModifier = remember(progressProvider, isForward) {
        Modifier.drawWithContent {
          drawContent()
          val p = progressProvider().coerceIn(0f, 1f)
          val liftProgress = if (isForward) p else (1f - p)
          val frame = computeSimulationFrame(liftProgress)
          drawRect(Color.Black.copy(alpha = frame.shadowDimAlpha))
          val edgeX = size.width * (1f - liftProgress)
          val spread = (size.width * 0.26f).coerceAtLeast(36f)
          drawRect(
            brush = Brush.horizontalGradient(
              colors = listOf(Color.Black.copy(alpha = 0.24f), Color.Transparent),
              startX = (edgeX - spread * 0.25f).coerceAtLeast(0f),
              endX = edgeX + spread
            )
          )
        }
      }
      val topModifier = remember(progressProvider, isForward, density) {
        Modifier
          .graphicsLayer {
            val p = progressProvider().coerceIn(0f, 1f)
            val liftProgress = if (isForward) p else (1f - p)
            val frame = computeSimulationFrame(liftProgress)
            cameraDistance = 14f * density
            transformOrigin = TransformOrigin(0f, 0.5f)
            rotationY = frame.rotationYDeg
            alpha = frame.topAlpha
          }
          .drawWithContent {
            drawContent()
            val p = progressProvider().coerceIn(0f, 1f)
            val liftProgress = if (isForward) p else (1f - p)
            val fold = computeSimulationFrame(liftProgress).foldSheenAlpha
            drawRect(
              brush = Brush.horizontalGradient(
                colors = listOf(
                  Color.Black.copy(alpha = fold * 0.16f),
                  Color.White.copy(alpha = fold * 0.22f),
                  Color.Black.copy(alpha = fold * 0.72f)
                )
              )
            )
          }
      }
      SlotPageContent(
        slot = underSlot,
        renderStyle = renderStyle,
        modifier = underModifier
      )
      SlotPageContent(
        slot = topSlot,
        renderStyle = renderStyle,
        modifier = topModifier
      )
    }

    PageTurnMode.FADE -> {
      val incomingSlot = if (isForward) underSlot else topSlot
      val outgoingSlot = if (isForward) topSlot else underSlot
      val incomingModifier = remember(progressProvider) {
        Modifier.graphicsLayer {
          val (incomingAlpha, _) = computeFadeAlphas(progressProvider().coerceIn(0f, 1f))
          alpha = incomingAlpha
        }
      }
      val outgoingModifier = remember(progressProvider) {
        Modifier.graphicsLayer {
          val (_, outgoingAlpha) = computeFadeAlphas(progressProvider().coerceIn(0f, 1f))
          alpha = outgoingAlpha
        }
      }
      SlotPageContent(
        slot = incomingSlot,
        renderStyle = renderStyle,
        modifier = incomingModifier
      )
      SlotPageContent(
        slot = outgoingSlot,
        renderStyle = renderStyle,
        modifier = outgoingModifier
      )
    }

    else -> {
      SlotPageContent(slot = topSlot, renderStyle = renderStyle)
    }
  }
}

@Composable
private fun SlotPageContent(
  slot: RenderSlot,
  renderStyle: PageRenderStyle,
  modifier: Modifier = Modifier
) {
  LocalSlotPageRecompositionObserver.current?.invoke(slot.chapterIndex, slot.pageIndex)
  val settings = renderStyle.settings
  Box(
    modifier = modifier
      .fillMaxSize()
      .background(settings.theme.backgroundColor)
  ) {
    if (settings.theme == ReaderTheme.WATERMARK) {
      PageWatermarkLayer(
        bitmap = renderStyle.customWatermarkBitmap,
        alpha = settings.watermarkAlpha
      )
    }

    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(
          start = settings.marginHorizontal,
          end = settings.marginHorizontal,
          top = renderStyle.pageTopPad,
          bottom = renderStyle.pageBottomPad
        )
    ) {
      if (slot.page.isFirstPage) {
        WavyDialogueText(
          text = AnnotatedString(slot.chapterTitle),
          style = renderStyle.titleStyle,
          isDarkTheme = settings.theme.isDark,
          modifier = Modifier
            .padding(bottom = renderStyle.titleBottomSpacing)
            .semanticHeading()
        )
      }
      val density = LocalDensity.current
      if (slot.page.elements.isNotEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
        ) {
          slot.page.elements.forEach { element ->
            when (element) {
              is PageElement.TextSegment -> {
                WavyDialogueText(
                  text = element.text,
                  style = renderStyle.bodyStyle,
                  isDarkTheme = settings.theme.isDark,
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (element.hasParagraphGapAfter) settings.paragraphSpacing else 0.dp)
                )
              }
              is PageElement.ImageSegment -> {
                EpubInlineImage(
                  imagePath = element.imagePath,
                  altText = element.altText,
                  textColor = settings.theme.textColor,
                  isDarkTheme = settings.theme.isDark,
                  maxHeightDp = with(density) { element.heightPx.toDp() },
                  mutedTextColor = settings.theme.mutedTextColor,
                  mutedIconColor = settings.theme.mutedIconColor,
                  modifier = Modifier.fillMaxWidth()
                )
              }
              is PageElement.LinkSegment -> {
                InBookTocLinkRow(
                  label = element.label,
                  targetChapterIndex = element.targetChapterIndex,
                  textColor = settings.theme.textColor,
                  isDarkTheme = settings.theme.isDark,
                  bodyStyle = renderStyle.bodyStyle,
                  onClick = { renderStyle.onJumpToChapter(element.targetChapterIndex) }
                )
              }
            }
          }
        }
      } else {
        WavyDialogueText(
          text = slot.page.text,
          style = renderStyle.bodyStyle,
          isDarkTheme = settings.theme.isDark,
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
        )
      }
    }

    if (settings.showBottomStatusBar) {
      val chapterRatio = if (slot.pageCount > 0) (slot.pageIndex + 1).toFloat() / slot.pageCount.toFloat() else 1f
      val bookProgress = if (renderStyle.totalChapters > 0) {
        (((slot.chapterIndex + chapterRatio) / renderStyle.totalChapters.toFloat()) * 100f).toInt().coerceIn(0, 100)
      } else 0

      ReaderStatusBar(
        chapterTitle = slot.chapterTitle,
        pageText = "${slot.pageIndex + 1}/${slot.pageCount}",
        bookProgressPercent = bookProgress,
        textColor = settings.theme.textColor,
        horizontalPadding = settings.marginHorizontal,
        showTime = settings.showStatusBarTime,
        showBattery = settings.showStatusBarBattery,
        showPage = settings.showStatusBarPage,
        showProgress = settings.showStatusBarProgress,
        mutedTextColor = settings.theme.mutedTextColor,
        mutedIconColor = settings.theme.mutedIconColor,
        modifier = Modifier.align(Alignment.BottomCenter)
      )
    }
  }
}

@Composable
fun InBookTocLinkRow(
  label: String,
  targetChapterIndex: Int,
  textColor: Color,
  isDarkTheme: Boolean,
  bodyStyle: TextStyle,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val pixelStyle = isPixelStyle
  val rowBg = textColor.copy(alpha = if (isDarkTheme) 0.07f else 0.045f)
  val borderColor = textColor.copy(alpha = if (isDarkTheme) 0.16f else 0.12f)
  val accentColor = if (pixelStyle) {
    if (isDarkTheme) pixel_dark_primary else pixel_light_primary
  } else {
    if (isDarkTheme) Color(0xFF93C5FD) else BrandIndigo
  }

  Surface(
    color = rowBg,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(0.5.dp, borderColor),
    modifier = modifier
      .fillMaxWidth()
      .padding(vertical = 3.dp)
      .minimumInteractiveComponentSize()
      .clickable(onClick = onClick)
      .testTag("in_book_toc_link_$targetChapterIndex")
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = label,
        style = bodyStyle.copy(
          color = accentColor,
          fontSize = bodyStyle.fontSize.let { if (it.isSp) (it.value - 1f).coerceAtLeast(13f).sp else 16.sp },
          lineHeight = bodyStyle.fontSize.let { if (it.isSp) (it.value * 1.35f).coerceAtLeast(18f).sp else 22.sp }
        ),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )
      Spacer(modifier = Modifier.width(8.dp))
      Icon(
        imageVector = Icons.Default.ChevronRight,
        contentDescription = null,
        tint = accentColor.copy(alpha = 0.72f),
        modifier = Modifier.size(18.dp)
      )
    }
  }
}

@Composable
fun PageWatermarkLayer(
  bitmap: ImageBitmap?,
  alpha: Float
) {
  if (bitmap != null) {
    Image(
      bitmap = bitmap,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      alpha = alpha,
      modifier = Modifier.fillMaxSize()
    )
  } else {
    val baseWatermarkColor = if (isPixelStyle) MaterialTheme.colorScheme.primary else BrandIndigo
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      val waterColor = baseWatermarkColor.copy(alpha = (alpha * 0.45f).coerceIn(0.03f, 0.16f))
      drawCircle(
        color = waterColor,
        radius = w * 0.34f,
        center = Offset(w * 0.5f, h * 0.44f)
      )
      drawCircle(
        color = waterColor,
        radius = w * 0.43f,
        center = Offset(w * 0.5f, h * 0.44f)
      )
      val path = Path().apply {
        moveTo(0f, h * 0.85f)
        cubicTo(w * 0.25f, h * 0.78f, w * 0.45f, h * 0.88f, w * 0.7f, h * 0.82f)
        cubicTo(w * 0.85f, h * 0.78f, w * 0.95f, h * 0.84f, w, h * 0.83f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
      }
      drawPath(path, color = waterColor)
    }
  }
}

@Composable
private fun PagedReaderLiveStatus(
  chapterIndex: Int,
  chapterTitle: String,
  settledPageIndexState: androidx.compose.runtime.IntState,
  settledPageCountState: androidx.compose.runtime.IntState
) {
  val settledPageIndex = settledPageIndexState.intValue
  val settledPageCount = settledPageCountState.intValue
  var lastAnnouncedChapter by remember { mutableIntStateOf(chapterIndex) }
  var hasAnnouncedInitialPage by remember { mutableStateOf(false) }
  var livePageAnnouncement by remember { mutableStateOf("") }

  LaunchedEffect(chapterIndex, chapterTitle) {
    if (chapterIndex != lastAnnouncedChapter) {
      lastAnnouncedChapter = chapterIndex
      livePageAnnouncement = if (chapterTitle.isNotBlank()) {
        "已切换至 $chapterTitle"
      } else {
        "已切换至第 ${chapterIndex + 1} 章"
      }
    }
  }

  LaunchedEffect(chapterIndex, settledPageIndex, settledPageCount) {
    if (settledPageIndex >= 0 && settledPageCount > 0) {
      if (!hasAnnouncedInitialPage) {
        hasAnnouncedInitialPage = true
      } else {
        delay(350L)
        livePageAnnouncement = "第 ${settledPageIndex + 1} 页，共 $settledPageCount 页"
      }
    }
  }

  Box(
    modifier = Modifier
      .size(1.dp)
      .liveStatus(LiveRegionMode.Polite)
      .semantics { contentDescription = livePageAnnouncement }
      .testTag("paged_reader_live_status")
  )
}
