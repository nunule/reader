package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BookEntity
import com.example.ui.theme.isPixelStyle
import com.example.data.ChapterEntity
import com.example.parser.PdfPageBitmapCache
import com.example.preferences.ComicReadingMode
import com.example.preferences.ReaderSettings
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.ReaderContentBlock
import com.example.ui.theme.BrandCoral
import com.example.viewmodel.PageTurnEvent
import com.example.viewmodel.ScrollRestoreRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

sealed interface ComicPageSource {
  data class ImageFile(val path: String, val altText: String = "") : ComicPageSource
  data class PdfPage(val pdfPath: String, val pageIndex: Int) : ComicPageSource
}

data class ComicPageItem(
  val flatIndex: Int,
  val chapterIndex: Int,
  val chapterTitle: String,
  val pageInChapter: Int,
  val source: ComicPageSource
)

/**
 * Extracts all visual comic pages (PDF pages and EPUB comic images) across all chapters in reading order.
 */
fun extractComicPages(chapters: List<ChapterEntity>): List<ComicPageItem> {
  val result = mutableListOf<ComicPageItem>()
  for (ch in chapters) {
    val blocks = ChapterContentEngine.parseBlocks(ch.content, indentChars = 0)
    var localPage = 0
    for (block in blocks) {
      when (block) {
        is ReaderContentBlock.PdfPageBlock -> {
          result.add(
            ComicPageItem(
              flatIndex = result.size,
              chapterIndex = ch.chapterIndex,
              chapterTitle = ch.title,
              pageInChapter = localPage++,
              source = ComicPageSource.PdfPage(block.pdfPath, block.pageIndex)
            )
          )
        }
        is ReaderContentBlock.ImageBlock -> {
          result.add(
            ComicPageItem(
              flatIndex = result.size,
              chapterIndex = ch.chapterIndex,
              chapterTitle = ch.title,
              pageInChapter = localPage++,
              source = ComicPageSource.ImageFile(block.imagePath, block.altText)
            )
          )
        }
        else -> Unit
      }
    }
  }
  return result
}

fun isComicBookFormat(format: String): Boolean {
  return format.equals("PDF_COMIC", ignoreCase = true) ||
    format.equals("EPUB_COMIC", ignoreCase = true) ||
    format.equals("CBZ_COMIC", ignoreCase = true)
}

@Composable
fun ComicReaderView(
  book: BookEntity,
  chapters: List<ChapterEntity>,
  settings: ReaderSettings,
  isCurrentBookmarked: Boolean,
  restoreRequest: ScrollRestoreRequest?,
  pageTurnEvents: SharedFlow<PageTurnEvent>,
  onBack: (currentPageOffset: Int) -> Unit,
  onOpenToc: () -> Unit,
  onToggleBookmark: (snippet: String, pageOffset: Int) -> Unit,
  onToggleFavorite: () -> Unit,
  onUpdateComicMode: (ComicReadingMode) -> Unit,
  onToggleComicDarkBg: (Boolean) -> Unit,
  onRestoreConsumed: () -> Unit,
  onPageChanged: (chapterIndex: Int, pageInChapter: Int, flatRatio: Float) -> Unit,
  modifier: Modifier = Modifier,
  keyboardShortcutsEnabled: Boolean = true
) {
  val comicPages = remember(chapters) { extractComicPages(chapters) }
  val chapterToFirstFlat = remember(comicPages) {
    val map = mutableMapOf<Int, Int>()
    comicPages.forEach { item ->
      map.putIfAbsent(item.chapterIndex, item.flatIndex)
    }
    map
  }

  val initialFlatIndex = remember(book.id, comicPages.size) {
    val chapFirst = chapterToFirstFlat[book.currentChapterIndex] ?: 0
    val local = book.currentScrollOffset.coerceAtLeast(0)
    (chapFirst + local).coerceIn(0, comicPages.lastIndex.coerceAtLeast(0))
  }

  var currentFlatIndex by remember(book.id) { mutableIntStateOf(initialFlatIndex) }
  var scrubJumpTarget by remember(book.id) { mutableStateOf<Pair<Int, Long>?>(null) }
  var showControls by remember { mutableStateOf(false) }
  var zoomScale by remember { mutableFloatStateOf(1f) }
  var panOffset by remember { mutableStateOf(Offset.Zero) }
  var lastHandledRestoreId by remember { mutableStateOf<Long?>(null) }

  val scope = rememberCoroutineScope()
  val canvasBg = if (settings.comicDarkBackground) Color(0xFF0C0C0E) else Color(0xFFF6F6F7)
  val canvasOnBg = if (settings.comicDarkBackground) Color(0xFFE5E7EB) else Color(0xFF1F2937)
  val mode = settings.comicReadingMode

  // Pre-warm upcoming 2 comic pages in IO thread for butter-smooth flipping
  val density = LocalDensity.current
  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(canvasBg)
      .testTag("comic_reader_container")
  ) {
    val viewportWidthPx = with(density) { maxWidth.roundToPx().coerceIn(720, 1800) }
    val viewportHeightPx = with(density) { maxHeight.roundToPx().coerceAtLeast(600) }
    val maxZoom = if (mode == ComicReadingMode.WEBTOON) 3.2f else 3.5f
    val maxPanYFactor = if (mode == ComicReadingMode.WEBTOON) 0.35f else 0.5f

    fun clampPan(offset: Offset, scale: Float): Offset {
      if (scale <= 1.02f) return Offset.Zero
      val maxX = ((scale - 1f) * viewportWidthPx) * 0.5f
      val maxY = ((scale - 1f) * viewportHeightPx) * maxPanYFactor
      return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY)
      )
    }

    fun zoomIn() {
      val nextScale = (zoomScale + 0.5f).coerceIn(1f, maxZoom)
      zoomScale = nextScale
      panOffset = clampPan(panOffset, nextScale)
    }

    fun zoomOut() {
      val nextScale = (zoomScale - 0.5f).coerceIn(1f, maxZoom)
      if (nextScale <= 1.05f) {
        zoomScale = 1f
        panOffset = Offset.Zero
      } else {
        zoomScale = nextScale
        panOffset = clampPan(panOffset, nextScale)
      }
    }

    fun resetZoom() {
      zoomScale = 1f
      panOffset = Offset.Zero
    }

    fun panBy(dxFraction: Float, dyFraction: Float) {
      if (zoomScale <= 1.05f) return
      val next = Offset(
        x = panOffset.x + dxFraction * viewportWidthPx,
        y = panOffset.y + dyFraction * viewportHeightPx
      )
      panOffset = clampPan(next, zoomScale)
    }

    val zoomInLabel = stringResource(R.string.a11y_comic_zoom_in)
    val zoomOutLabel = stringResource(R.string.a11y_comic_zoom_out)
    val resetZoomLabel = stringResource(R.string.a11y_comic_reset_zoom)
    val comicZoomCustomActions = buildList {
      if (zoomScale < maxZoom - 0.05f) {
        add(CustomAccessibilityAction(zoomInLabel) {
          zoomIn()
          true
        })
      }
      if (zoomScale > 1.05f) {
        add(CustomAccessibilityAction(zoomOutLabel) {
          zoomOut()
          true
        })
        add(CustomAccessibilityAction(resetZoomLabel) {
          resetZoom()
          true
        })
      }
    }

    val zoomStateDescription = remember(zoomScale, panOffset) {
      val scaleText = String.format(java.util.Locale.US, "%.1fx", zoomScale)
      if (zoomScale > 1.05f) {
        "缩放 $scaleText，平移 (${panOffset.x.roundToInt()}, ${panOffset.y.roundToInt()})"
      } else {
        "缩放 $scaleText"
      }
    }

    fun handleComicZoomCharacterKey(event: KeyEvent): Boolean {
      return when (event.key) {
        Key.Plus, Key.Equals, Key.NumPadAdd -> {
          zoomIn()
          true
        }
        Key.Minus, Key.NumPadSubtract -> {
          zoomOut()
          true
        }
        Key.Zero, Key.NumPad0 -> {
          resetZoom()
          true
        }
        else -> false
      }
    }

    fun handleComicPanNavKey(
      event: KeyEvent,
      onUnzoomedUp: (() -> Unit)? = null,
      onUnzoomedDown: (() -> Unit)? = null
    ): Boolean {
      return when (event.key) {
        Key.DirectionLeft -> if (zoomScale > 1.05f) {
          panBy(dxFraction = 0.2f, dyFraction = 0f)
          true
        } else {
          false
        }
        Key.DirectionRight -> if (zoomScale > 1.05f) {
          panBy(dxFraction = -0.2f, dyFraction = 0f)
          true
        } else {
          false
        }
        Key.DirectionUp -> if (zoomScale > 1.05f) {
          panBy(dxFraction = 0f, dyFraction = 0.2f)
          true
        } else {
          onUnzoomedUp?.let {
            it()
            true
          } ?: false
        }
        Key.DirectionDown -> if (zoomScale > 1.05f) {
          panBy(dxFraction = 0f, dyFraction = -0.2f)
          true
        } else {
          onUnzoomedDown?.let {
            it()
            true
          } ?: false
        }
        else -> false
      }
    }

    val comicContext = LocalContext.current
    val epubImagesRoot = remember(comicContext) { File(comicContext.filesDir, "epub_images") }
    val pdfBooksRoot = remember(comicContext) { File(comicContext.filesDir, "pdf_books") }

    LaunchedEffect(currentFlatIndex, comicPages) {
      if (comicPages.isEmpty()) return@LaunchedEffect
      withContext(Dispatchers.IO) {
        for (delta in 1..2) {
          val upcoming = comicPages.getOrNull(currentFlatIndex + delta) ?: continue
          when (val src = upcoming.source) {
            is ComicPageSource.PdfPage -> PdfPageBitmapCache.renderPage(src.pdfPath, src.pageIndex, viewportWidthPx, allowedRoot = pdfBooksRoot)
            is ComicPageSource.ImageFile -> EpubImageCache.decodeBitmap(src.path, maxDimPx = 1800, allowedRoot = epubImagesRoot)
          }
        }
      }
    }

    if (comicPages.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(
            Icons.Default.BrokenImage,
            contentDescription = "未找到漫画画面",
            tint = canvasOnBg.copy(alpha = 0.55f),
            modifier = Modifier.size(40.dp)
          )
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "正在加载漫画页面或文件已缺失",
            color = canvasOnBg.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodyMedium
          )
        }
      }
    } else if (mode == ComicReadingMode.WEBTOON) {
      // --- Vertical Continuous Webtoon Mode ---
      val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentFlatIndex.coerceIn(0, comicPages.lastIndex))
      val webtoonFocusRequester = remember { FocusRequester() }
      LaunchedEffect(keyboardShortcutsEnabled, mode) {
        if (keyboardShortcutsEnabled) {
          runCatching { webtoonFocusRequester.requestFocus() }
        }
      }
      val scrollWebtoonByPage: (Int) -> Unit = { delta ->
        val target = (listState.firstVisibleItemIndex + delta).coerceIn(0, comicPages.lastIndex)
        if (target != listState.firstVisibleItemIndex) {
          scope.launch { listState.animateScrollToItem(target) }
        }
      }

      // Handle TOC/bookmark jumps
      LaunchedEffect(restoreRequest?.requestId, comicPages.size) {
        val req = restoreRequest ?: return@LaunchedEffect
        if (req.requestId != lastHandledRestoreId) {
          lastHandledRestoreId = req.requestId
          val base = chapterToFirstFlat[req.chapterIndex] ?: 0
          val target = (base + req.offset.coerceAtLeast(0)).coerceIn(0, comicPages.lastIndex)
          currentFlatIndex = target
          listState.scrollToItem(target)
          onRestoreConsumed()
        }
      }

      // Handle page slider scrub jumps in Webtoon mode
      LaunchedEffect(scrubJumpTarget) {
        val target = scrubJumpTarget?.first ?: return@LaunchedEffect
        val safeTarget = target.coerceIn(0, comicPages.lastIndex)
        currentFlatIndex = safeTarget
        listState.scrollToItem(safeTarget)
      }

      // Track visible page index
      LaunchedEffect(listState, comicPages) {
        snapshotFlow { listState.firstVisibleItemIndex }
          .distinctUntilChanged()
          .collect { idx ->
            val safeIdx = idx.coerceIn(0, comicPages.lastIndex)
            currentFlatIndex = safeIdx
            val item = comicPages[safeIdx]
            val ratio = if (comicPages.size > 1) safeIdx.toFloat() / (comicPages.size - 1).toFloat() else 1f
            onPageChanged(item.chapterIndex, item.pageInChapter, ratio)
          }
      }

      // Volume key support in webtoon mode
      LaunchedEffect(listState, comicPages.size) {
        pageTurnEvents.collect { evt ->
          val target = when (evt) {
            PageTurnEvent.NEXT -> (listState.firstVisibleItemIndex + 1).coerceAtMost(comicPages.lastIndex)
            PageTurnEvent.PREV -> (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
          }
          listState.animateScrollToItem(target)
        }
      }

      Box(
        modifier = Modifier
          .fillMaxSize()
          .pointerInput(Unit) {
            detectTapGestures(
              onDoubleTap = {
                if (zoomScale > 1.05f) {
                  zoomScale = 1f
                  panOffset = Offset.Zero
                } else {
                  zoomScale = 2.0f
                }
              },
              onTap = {
                showControls = !showControls
              }
            )
          }
          .pointerInput(viewportWidthPx, viewportHeightPx) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false)
              do {
                val event = awaitPointerEvent()
                if (event.changes.size >= 2) {
                  val zoomChange = event.calculateZoom()
                  val panChange = event.calculatePan()
                  val nextScale = (zoomScale * zoomChange).coerceIn(1f, 3.2f)
                  zoomScale = nextScale
                  if (nextScale > 1.02f) {
                    val maxX = ((nextScale - 1f) * viewportWidthPx) * 0.5f
                    val maxY = ((nextScale - 1f) * viewportHeightPx) * 0.35f
                    panOffset = Offset(
                      x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                      y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY)
                    )
                  } else {
                    panOffset = Offset.Zero
                  }
                  event.changes.forEach { it.consume() }
                } else if (zoomScale > 1.05f && event.changes.size == 1) {
                  val panChange = event.calculatePan()
                  if (abs(panChange.x) > abs(panChange.y) * 1.2f) {
                    val maxX = ((zoomScale - 1f) * viewportWidthPx) * 0.5f
                    panOffset = Offset(
                      x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                      y = panOffset.y
                    )
                    event.changes.forEach { it.consume() }
                  }
                }
              } while (event.changes.any { it.pressed })
            }
          }
      ) {
        LazyColumn(
          state = listState,
          modifier = Modifier
            .fillMaxSize()
            .readerAccessibilityControls(
              onPreviousPage = { scrollWebtoonByPage(-1) },
              onNextPage = { scrollWebtoonByPage(1) },
              onScrollUp = { scrollWebtoonByPage(-1) },
              onScrollDown = { scrollWebtoonByPage(1) },
              onToggleControls = { showControls = !showControls },
              keyboardShortcutsEnabled = keyboardShortcutsEnabled,
              characterShortcutMode = settings.characterShortcutMode,
              onCharacterKeyEvent = { event -> handleComicZoomCharacterKey(event) },
              extraKeyHandler = { event ->
                handleComicPanNavKey(
                  event = event,
                  onUnzoomedUp = { scrollWebtoonByPage(-1) },
                  onUnzoomedDown = { scrollWebtoonByPage(1) }
                )
              },
              extraCustomActions = comicZoomCustomActions,
              accessibilityStateDescription = zoomStateDescription,
              focusRequester = webtoonFocusRequester
            )
            .graphicsLayer {
              scaleX = zoomScale
              scaleY = zoomScale
              translationX = panOffset.x
              translationY = panOffset.y
            }
            .testTag("comic_webtoon_list")
        ) {
          itemsIndexed(
            items = comicPages,
            key = { _, item -> "comic_p_${item.flatIndex}" }
          ) { _, item ->
            ComicPageImageView(
              source = item.source,
              pageNumber = item.flatIndex + 1,
              targetWidthPx = viewportWidthPx,
              fillViewport = false,
              canvasOnBg = canvasOnBg,
              modifier = Modifier.fillMaxWidth()
            )
          }
          item {
            Spacer(modifier = Modifier.height(64.dp))
          }
        }
      }
    } else {
      // --- Paginated Mode: PAGE_LTR (左翻分页) or PAGE_RTL (日漫右翻) ---
      val isRtl = mode == ComicReadingMode.PAGE_RTL
      val pagerState = rememberPagerState(
        initialPage = currentFlatIndex.coerceIn(0, comicPages.lastIndex),
        pageCount = { comicPages.size }
      )
      val currentIsRtl by rememberUpdatedState(isRtl)
      val pagerFocusRequester = remember { FocusRequester() }
      LaunchedEffect(keyboardShortcutsEnabled, mode) {
        if (keyboardShortcutsEnabled) {
          runCatching { pagerFocusRequester.requestFocus() }
        }
      }
      val turnComicPage: (Int) -> Unit = { delta ->
        val target = (pagerState.currentPage + delta).coerceIn(0, comicPages.lastIndex)
        if (target != pagerState.currentPage) {
          scope.launch { pagerState.animateScrollToPage(target) }
        }
      }

      // Handle TOC / bookmark jumps
      LaunchedEffect(restoreRequest?.requestId, comicPages.size) {
        val req = restoreRequest ?: return@LaunchedEffect
        if (req.requestId != lastHandledRestoreId) {
          lastHandledRestoreId = req.requestId
          val base = chapterToFirstFlat[req.chapterIndex] ?: 0
          val target = (base + req.offset.coerceAtLeast(0)).coerceIn(0, comicPages.lastIndex)
          zoomScale = 1f
          panOffset = Offset.Zero
          currentFlatIndex = target
          pagerState.scrollToPage(target)
          onRestoreConsumed()
        }
      }

      // Handle page slider scrub jumps in Paged mode
      LaunchedEffect(scrubJumpTarget) {
        val target = scrubJumpTarget?.first ?: return@LaunchedEffect
        val safeTarget = target.coerceIn(0, comicPages.lastIndex)
        zoomScale = 1f
        panOffset = Offset.Zero
        currentFlatIndex = safeTarget
        pagerState.scrollToPage(safeTarget)
      }

      // Keep pager synchronized when switching modes
      LaunchedEffect(mode) {
        zoomScale = 1f
        panOffset = Offset.Zero
        val safeTarget = currentFlatIndex.coerceIn(0, comicPages.lastIndex)
        if (pagerState.currentPage != safeTarget) {
          pagerState.scrollToPage(safeTarget)
        }
      }

      // Report settled page
      LaunchedEffect(pagerState, comicPages) {
        snapshotFlow { pagerState.settledPage }
          .distinctUntilChanged()
          .collect { pageIdx ->
            val safeIdx = pageIdx.coerceIn(0, comicPages.lastIndex)
            zoomScale = 1f
            panOffset = Offset.Zero
            currentFlatIndex = safeIdx
            val item = comicPages[safeIdx]
            val ratio = if (comicPages.size > 1) safeIdx.toFloat() / (comicPages.size - 1).toFloat() else 1f
            onPageChanged(item.chapterIndex, item.pageInChapter, ratio)
          }
      }

      // Volume key paging
      LaunchedEffect(pagerState, comicPages.size) {
        pageTurnEvents.collect { evt ->
          val delta = if (evt == PageTurnEvent.NEXT) 1 else -1
          val target = (pagerState.currentPage + delta).coerceIn(0, comicPages.lastIndex)
          if (target != pagerState.currentPage) {
            pagerState.animateScrollToPage(target)
          }
        }
      }

      HorizontalPager(
        state = pagerState,
        reverseLayout = isRtl,
        beyondViewportPageCount = 1,
        userScrollEnabled = zoomScale <= 1.05f,
        key = { idx -> "comic_pager_$idx" },
        modifier = Modifier
          .fillMaxSize()
          .readerAccessibilityControls(
            onPreviousPage = { turnComicPage(if (currentIsRtl) 1 else -1) },
            onNextPage = { turnComicPage(if (currentIsRtl) -1 else 1) },
            onScrollUp = { turnComicPage(-1) },
            onScrollDown = { turnComicPage(1) },
            onToggleControls = { showControls = !showControls },
            keyboardShortcutsEnabled = keyboardShortcutsEnabled,
            characterShortcutMode = settings.characterShortcutMode,
            onCharacterKeyEvent = { event -> handleComicZoomCharacterKey(event) },
            extraKeyHandler = { event ->
              handleComicPanNavKey(event = event)
            },
            extraCustomActions = comicZoomCustomActions,
            accessibilityStateDescription = zoomStateDescription,
            focusRequester = pagerFocusRequester
          )
          .pointerInput(mode, comicPages.size, settings.tapToTurnPageEnabled, settings.tapZonePreset) {
            detectTapGestures(
              onDoubleTap = {
                if (zoomScale > 1.05f) {
                  zoomScale = 1f
                  panOffset = Offset.Zero
                } else {
                  zoomScale = 2.2f
                }
              },
              onTap = { tapOffset ->
                if (zoomScale > 1.05f) {
                  showControls = !showControls
                } else {
                  val w = size.width.coerceAtLeast(1).toFloat()
                  val baseAction = resolveTapZoneAction(
                    tapFractionX = tapOffset.x / w,
                    preset = settings.tapZonePreset,
                    tapToTurnEnabled = settings.tapToTurnPageEnabled
                  )
                  val effectiveDelta = when {
                    baseAction == 0 -> 0
                    settings.tapZonePreset == com.example.preferences.TapZonePreset.LEFT_HAND_NEXT -> 1
                    currentIsRtl -> -baseAction
                    else -> baseAction
                  }
                  if (effectiveDelta == 0) {
                    showControls = !showControls
                  } else {
                    val target = (pagerState.currentPage + effectiveDelta).coerceIn(0, comicPages.lastIndex)
                    if (target != pagerState.currentPage) {
                      scope.launch { pagerState.animateScrollToPage(target) }
                    }
                  }
                }
              }
            )
          }
          .pointerInput(viewportWidthPx, viewportHeightPx) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false)
              do {
                val event = awaitPointerEvent()
                if (event.changes.size >= 2) {
                  val zoomChange = event.calculateZoom()
                  val panChange = event.calculatePan()
                  val nextScale = (zoomScale * zoomChange).coerceIn(1f, 3.5f)
                  zoomScale = nextScale
                  if (nextScale > 1.02f) {
                    val maxX = ((nextScale - 1f) * viewportWidthPx) * 0.5f
                    val maxY = ((nextScale - 1f) * viewportHeightPx) * 0.5f
                    panOffset = Offset(
                      x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                      y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY)
                    )
                  } else {
                    panOffset = Offset.Zero
                  }
                  event.changes.forEach { it.consume() }
                } else if (zoomScale > 1.05f && event.changes.size == 1) {
                  val panChange = event.calculatePan()
                  val maxX = ((zoomScale - 1f) * viewportWidthPx) * 0.5f
                  val maxY = ((zoomScale - 1f) * viewportHeightPx) * 0.5f
                  panOffset = Offset(
                    x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                    y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY)
                  )
                  event.changes.forEach { it.consume() }
                }
              } while (event.changes.any { it.pressed })
            }
          }
          .testTag("comic_pager_view")
      ) { pageIdx ->
        val item = comicPages[pageIdx]
        val isActivePage = pageIdx == pagerState.currentPage
        Box(
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
              if (isActivePage) {
                scaleX = zoomScale
                scaleY = zoomScale
                translationX = panOffset.x
                translationY = panOffset.y
              }
            },
          contentAlignment = Alignment.Center
        ) {
          ComicPageImageView(
            source = item.source,
            pageNumber = item.flatIndex + 1,
            targetWidthPx = viewportWidthPx,
            fillViewport = true,
            canvasOnBg = canvasOnBg,
            modifier = Modifier.fillMaxSize()
          )
        }
      }
    }

    // Focusable single-pointer corner HUD toggle button when HUD is hidden (48dp minimum touch target)
    val activeItem = comicPages.getOrNull(currentFlatIndex)
    if (!showControls && comicPages.isNotEmpty()) {
      val openControlsDescription = stringResource(
        R.string.a11y_comic_open_controls,
        currentFlatIndex + 1,
        comicPages.size,
        mode.label
      )
      Surface(
        onClick = { showControls = true },
        color = Color.Black.copy(alpha = 0.56f),
        shape = CircleShape,
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .navigationBarsPadding()
          .padding(horizontal = 14.dp, vertical = 10.dp)
          .minimumInteractiveComponentSize()
          .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
          .focusable()
          .semantics { contentDescription = openControlsDescription }
          .testTag("comic_hud_toggle_button")
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
          Text(
            text = "${currentFlatIndex + 1} / ${comicPages.size} · ${mode.label}",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.92f)
          )
        }
      }
    }

    val pixelStyle = isPixelStyle

    // Top Floating Capsule HUD
    AnimatedVisibility(
      visible = showControls,
      enter = fadeIn() + slideInVertically { -it },
      exit = fadeOut() + slideOutVertically { -it },
      modifier = Modifier
        .align(Alignment.TopCenter)
        .statusBarsPadding()
        .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
      Surface(
        color = if (pixelStyle) {
          MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
          MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        },
        shape = RoundedCornerShape(if (pixelStyle) 26.dp else 22.dp),
        shadowElevation = if (pixelStyle) 3.dp else 6.dp,
        border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          IconButton(
            onClick = { onBack(activeItem?.pageInChapter ?: 0) },
            modifier = Modifier.testTag("comic_back_button")
          ) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "返回书架",
              tint = MaterialTheme.colorScheme.onSurface
            )
          }

          Column(
            modifier = Modifier
              .weight(1f)
              .padding(horizontal = 4.dp)
          ) {
            Text(
              text = book.title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Text(
              text = "${activeItem?.chapterTitle ?: ""} · ${currentFlatIndex + 1}/${comicPages.size.coerceAtLeast(1)} 页",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          IconButton(
            onClick = { onToggleComicDarkBg(!settings.comicDarkBackground) },
            modifier = Modifier.testTag("comic_bg_toggle_button")
          ) {
            Icon(
              imageVector = if (settings.comicDarkBackground) Icons.Default.LightMode else Icons.Default.DarkMode,
              contentDescription = if (settings.comicDarkBackground) "切换浅色背景" else "切换暗黑影院背景",
              tint = MaterialTheme.colorScheme.onSurface
            )
          }

          IconButton(
            onClick = {
              val snippet = "漫画第 ${currentFlatIndex + 1} 页 (${activeItem?.chapterTitle ?: ""})"
              onToggleBookmark(snippet, activeItem?.pageInChapter ?: 0)
            },
            modifier = Modifier.testTag("comic_bookmark_button")
          ) {
            Icon(
              imageVector = if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
              contentDescription = if (isCurrentBookmarked) "取消书签" else "添加书签",
              tint = if (isCurrentBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
          }

          IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.testTag("comic_favorite_button")
          ) {
            Icon(
              imageVector = if (book.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
              contentDescription = if (book.isFavorite) "取消收藏" else "收藏漫画",
              tint = if (book.isFavorite) {
                if (pixelStyle) MaterialTheme.colorScheme.error else BrandCoral
              } else {
                MaterialTheme.colorScheme.onSurface
              }
            )
          }
        }
      }
    }

    // Bottom Floating Comic Control Capsule
    AnimatedVisibility(
      visible = showControls,
      enter = fadeIn() + slideInVertically { it },
      exit = fadeOut() + slideOutVertically { it },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
      Surface(
        color = if (pixelStyle) {
          MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
          MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        },
        shape = RoundedCornerShape(if (pixelStyle) 28.dp else 24.dp),
        shadowElevation = if (pixelStyle) 4.dp else 8.dp,
        border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          // Page scrubber slider
          if (comicPages.size > 1) {
            var sliderValue by remember(currentFlatIndex) { mutableFloatStateOf(currentFlatIndex.toFloat()) }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "第 ${sliderValue.roundToInt() + 1} 页",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.widthIn(min = 62.dp)
              )
              AccessibleSlider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                contentDescription = "漫画页码",
                stateDescription = "第 ${sliderValue.roundToInt() + 1} 页，共 ${comicPages.size} 页",
                onValueChangeFinished = {
                  val targetIdx = sliderValue.roundToInt().coerceIn(0, comicPages.lastIndex)
                  val item = comicPages[targetIdx]
                  currentFlatIndex = targetIdx
                  scrubJumpTarget = targetIdx to System.nanoTime()
                  onPageChanged(item.chapterIndex, item.pageInChapter, targetIdx.toFloat() / (comicPages.size - 1).toFloat())
                },
                valueRange = 0f..(comicPages.lastIndex.toFloat()),
                colors = SliderDefaults.colors(
                  thumbColor = MaterialTheme.colorScheme.primary,
                  activeTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                  .weight(1f)
                  .testTag("comic_page_slider")
              )
              Text(
                text = "/ ${comicPages.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp)
              )
            }
          }

          // Mode switcher pill (条漫下拉 / 左翻分页 / 日漫右翻)
          val modes = ComicReadingMode.entries
          PillSegmentedTabBar(
            tabs = modes.map { it.label },
            selectedIndex = modes.indexOf(mode).coerceAtLeast(0),
            onSelect = { idx ->
              modes.getOrNull(idx)?.let { onUpdateComicMode(it) }
            },
            testTagPrefix = "comic_mode_tab"
          )

          // Single-pointer Zoom & 4-way Pan control bar (WCAG 2.2 SC 2.5.1 & SC 2.5.7)
          ComicZoomPanControlBar(
            zoomScale = zoomScale,
            maxZoom = maxZoom,
            onZoomIn = { zoomIn() },
            onZoomOut = { zoomOut() },
            onResetZoom = { resetZoom() },
            onPanLeft = { panBy(dxFraction = 0.2f, dyFraction = 0f) },
            onPanRight = { panBy(dxFraction = -0.2f, dyFraction = 0f) },
            onPanUp = { panBy(dxFraction = 0f, dyFraction = 0.2f) },
            onPanDown = { panBy(dxFraction = 0f, dyFraction = -0.2f) }
          )

          // Action row: TOC/Pages + keyboard/gesture hint
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            TextButton(
              onClick = {
                showControls = false
                onOpenToc()
              },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("comic_toc_button")
            ) {
              Icon(
                Icons.AutoMirrored.Filled.FormatListBulleted,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("目录与页码 (${chapters.size})")
            }

            Text(
              text = if (zoomScale > 1.05f) {
                "已缩放 ${String.format(java.util.Locale.US, "%.1fx", zoomScale)}"
              } else {
                "按键 +/-/0 或按钮可缩放平移"
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    }
  }
}

private fun onOpenScrubJump(
  @Suppress("UNUSED_PARAMETER") item: ComicPageItem,
  targetIdx: Int,
  apply: (Int) -> Unit
) {
  apply(targetIdx)
}

private sealed interface ComicLoadState {
  data object Loading : ComicLoadState
  data class Ready(val bitmap: ImageBitmap) : ComicLoadState
  data object Error : ComicLoadState
}

@Composable
private fun ComicPageImageView(
  source: ComicPageSource,
  pageNumber: Int,
  targetWidthPx: Int,
  fillViewport: Boolean,
  canvasOnBg: Color,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val epubImagesRoot = remember(context) { File(context.filesDir, "epub_images") }
  val pdfBooksRoot = remember(context) { File(context.filesDir, "pdf_books") }

  val initialBitmap = remember(source, targetWidthPx, epubImagesRoot, pdfBooksRoot) {
    when (source) {
      is ComicPageSource.PdfPage -> {
        if (ChapterContentEngine.resolveConfinedFile(source.pdfPath, pdfBooksRoot) != null) {
          PdfPageBitmapCache.getCached(source.pdfPath, source.pageIndex, ((targetWidthPx + 159) / 160) * 160)
        } else null
      }
      is ComicPageSource.ImageFile -> {
        if (ChapterContentEngine.resolveConfinedFile(source.path, epubImagesRoot) != null) {
          EpubImageCache.getCached(source.path)
        } else null
      }
    }
  }

  val loadState by produceState<ComicLoadState>(
    initialValue = if (initialBitmap != null) ComicLoadState.Ready(initialBitmap) else ComicLoadState.Loading,
    key1 = source,
    key2 = targetWidthPx
  ) {
    if (initialBitmap != null) {
      value = ComicLoadState.Ready(initialBitmap)
    } else {
      val bmp = withContext(Dispatchers.IO) {
        when (source) {
          is ComicPageSource.PdfPage -> PdfPageBitmapCache.renderPage(source.pdfPath, source.pageIndex, targetWidthPx, allowedRoot = pdfBooksRoot)
          is ComicPageSource.ImageFile -> EpubImageCache.decodeBitmap(source.path, maxDimPx = 1800, allowedRoot = epubImagesRoot)
        }
      }
      value = if (bmp != null) ComicLoadState.Ready(bmp) else ComicLoadState.Error
    }
  }

  val pageDescription = remember(source, pageNumber) {
    (source as? ComicPageSource.ImageFile)?.altText?.takeIf { it.isNotBlank() } ?: "漫画第 $pageNumber 页"
  }

  when (val state = loadState) {
    is ComicLoadState.Ready -> {
      if (fillViewport) {
        Image(
          bitmap = state.bitmap,
          contentDescription = pageDescription,
          contentScale = ContentScale.Fit,
          modifier = modifier.fillMaxSize()
        )
      } else {
        val ratio = (state.bitmap.width.toFloat() / state.bitmap.height.coerceAtLeast(1).toFloat())
          .coerceIn(0.25f, 3.5f)
        Image(
          bitmap = state.bitmap,
          contentDescription = pageDescription,
          contentScale = ContentScale.FillWidth,
          modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
        )
      }
    }

    ComicLoadState.Loading -> {
      Box(
        modifier = if (fillViewport) modifier.fillMaxSize() else modifier.fillMaxWidth().height(420.dp),
        contentAlignment = Alignment.Center
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          CircularProgressIndicator(
            strokeWidth = 2.dp,
            color = canvasOnBg.copy(alpha = 0.85f),
            modifier = Modifier.size(28.dp)
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = "第 $pageNumber 页",
            fontSize = 12.sp,
            color = canvasOnBg.copy(alpha = 0.70f)
          )
        }
      }
    }

    ComicLoadState.Error -> {
      Box(
        modifier = if (fillViewport) modifier.fillMaxSize() else modifier.fillMaxWidth().height(260.dp),
        contentAlignment = Alignment.Center
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(
            Icons.Default.BrokenImage,
            contentDescription = null,
            tint = canvasOnBg.copy(alpha = 0.55f),
            modifier = Modifier.size(30.dp)
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "第 $pageNumber 页加载失败",
            fontSize = 12.sp,
            color = canvasOnBg.copy(alpha = 0.70f)
          )
        }
      }
    }
  }
}

/**
 * Reusable single-pointer Zoom and 4-way Pan control bar for ComicReaderView's bottom HUD.
 * All interactive buttons satisfy the 48dp minimum touch target (WCAG 2.2 SC 2.5.1 & SC 2.5.7).
 */
@Composable
fun ComicZoomPanControlBar(
  zoomScale: Float,
  maxZoom: Float,
  onZoomIn: () -> Unit,
  onZoomOut: () -> Unit,
  onResetZoom: () -> Unit,
  onPanLeft: () -> Unit,
  onPanRight: () -> Unit,
  onPanUp: () -> Unit,
  onPanDown: () -> Unit,
  modifier: Modifier = Modifier
) {
  val isZoomed = zoomScale > 1.05f
  val canZoomIn = zoomScale < maxZoom - 0.05f
  val zoomInLabel = stringResource(R.string.a11y_comic_zoom_in)
  val zoomOutLabel = stringResource(R.string.a11y_comic_zoom_out)
  val resetZoomLabel = stringResource(R.string.a11y_comic_reset_zoom)
  val panLeftLabel = stringResource(R.string.a11y_comic_pan_left)
  val panRightLabel = stringResource(R.string.a11y_comic_pan_right)
  val panUpLabel = stringResource(R.string.a11y_comic_pan_up)
  val panDownLabel = stringResource(R.string.a11y_comic_pan_down)

  val pixelStyle = isPixelStyle
  Surface(
    color = if (pixelStyle) {
      MaterialTheme.colorScheme.surfaceContainer
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    },
    shape = RoundedCornerShape(if (pixelStyle) 20.dp else 16.dp),
    modifier = modifier
      .fillMaxWidth()
      .testTag("comic_zoom_pan_bar")
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      // Zoom row: Zoom Out, Reset Zoom (with live scale), Zoom In
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
      ) {
        IconButton(
          onClick = onZoomOut,
          enabled = isZoomed,
          modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("comic_zoom_out_button")
        ) {
          Icon(
            imageVector = Icons.Default.ZoomOut,
            contentDescription = zoomOutLabel
          )
        }

        TextButton(
          onClick = onResetZoom,
          enabled = isZoomed,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("comic_reset_zoom_button")
        ) {
          Icon(
            imageVector = Icons.Default.ZoomOutMap,
            contentDescription = resetZoomLabel,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = "$resetZoomLabel (${String.format(java.util.Locale.US, "%.1fx", zoomScale)})",
            style = MaterialTheme.typography.labelMedium
          )
        }

        IconButton(
          onClick = onZoomIn,
          enabled = canZoomIn,
          modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("comic_zoom_in_button")
        ) {
          Icon(
            imageVector = Icons.Default.ZoomIn,
            contentDescription = zoomInLabel
          )
        }
      }

      // 4-way Pan row (enabled when zoomed in)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
      ) {
        IconButton(
          onClick = onPanLeft,
          enabled = isZoomed,
          modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("comic_pan_left_button")
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = panLeftLabel
          )
        }

        IconButton(
          onClick = onPanUp,
          enabled = isZoomed,
          modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("comic_pan_up_button")
        ) {
          Icon(
            imageVector = Icons.Default.KeyboardArrowUp,
            contentDescription = panUpLabel
          )
        }

        IconButton(
          onClick = onPanDown,
          enabled = isZoomed,
          modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("comic_pan_down_button")
        ) {
          Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = panDownLabel
          )
        }

        IconButton(
          onClick = onPanRight,
          enabled = isZoomed,
          modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("comic_pan_right_button")
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = panRightLabel
          )
        }
      }
    }
  }
}

