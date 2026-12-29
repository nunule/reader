package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.example.ui.components.AccessibleColorSwatchRow
import com.example.ui.components.AccessibleSelectableCard
import com.example.ui.components.AccessibleSlider
import com.example.ui.components.AccessibleSwitchRow
import com.example.ui.components.ColorSwatchOption
import com.example.ui.components.SelectableCardMode
import com.example.ui.components.liveStatus
import com.example.ui.components.semanticHeading
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.BookEntity
import com.example.data.BookmarkEntity
import com.example.data.ChapterEntity
import com.example.data.ChapterSummary
import com.example.data.HighlightEntity
import com.example.preferences.ChineseConversionMode
import com.example.preferences.CustomFontEntry
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderSettings
import com.example.preferences.ReaderTheme
import com.example.preferences.SYSTEM_FONT_ID
import com.example.preferences.TapZonePreset
import com.example.preferences.rememberResolvedFontEntry
import com.example.preferences.rememberResolvedFontFamily
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.ChineseScriptConverter
import com.example.reader.engine.DialogueEngine
import com.example.reader.engine.ReaderContentBlock
import com.example.reader.engine.StyledReaderBlock
import com.example.ui.components.ComicReaderView
import com.example.ui.components.EditableRangeSlider
import com.example.ui.components.EpubInlineImage
import com.example.ui.components.HighlightActionSheetContent
import com.example.ui.components.InBookTocLinkRow
import com.example.ui.components.InteractiveFastScrollbar
import com.example.ui.components.PageWatermarkLayer
import com.example.ui.components.PagedReaderView
import com.example.ui.components.PillSegmentedTabBar
import com.example.ui.components.ReaderControlDefaults
import com.example.ui.components.ReaderModalBottomSheet
import com.example.ui.components.ReaderSearchSheetContent
import com.example.ui.components.ReaderStatusBar
import com.example.ui.components.WavyDialogueText
import com.example.ui.components.isComicBookFormat
import com.example.ui.components.readerAccessibilityControls
import com.example.ui.components.resolveTapZoneAction
import com.example.ui.theme.BrandCoral
import com.example.ui.theme.BrandGold
import com.example.ui.theme.isPixelStyle
import com.example.viewmodel.PageTurnEvent
import com.example.viewmodel.ReaderViewModel
import com.example.viewmodel.ScrollRestoreRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

private data class HighlightEditorTarget(
  val paragraphText: String,
  val paragraphStartOffset: Int,
  val chapterIndex: Int,
  val chapterTitle: String,
  val existing: HighlightEntity? = null
)

internal data class ScrollMetrics(
  val offsetPx: Int,
  val maxScrollPx: Int,
  val ratio: Float,
  val hasItems: Boolean
)

internal fun computeScrollMetrics(lazyListState: LazyListState): ScrollMetrics {
  val layoutInfo = lazyListState.layoutInfo
  val totalItems = layoutInfo.totalItemsCount
  val visibleItems = layoutInfo.visibleItemsInfo
  if (totalItems == 0 || visibleItems.isEmpty()) {
    return ScrollMetrics(offsetPx = 0, maxScrollPx = 0, ratio = 0f, hasItems = false)
  }
  val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
  val avgItemSize = (visibleItems.sumOf { it.size }.toFloat() / visibleItems.size.toFloat()).coerceAtLeast(1f)
  val estimatedTotalHeight = (avgItemSize * totalItems).toInt()
  val estimatedMaxScroll = (estimatedTotalHeight - viewportHeight).coerceAtLeast(0)

  val canBackward = lazyListState.canScrollBackward
  val canForward = lazyListState.canScrollForward

  val offsetPx = when {
    !canBackward && !canForward -> 0
    !canForward -> estimatedMaxScroll
    !canBackward -> 0
    else -> {
      val raw = (lazyListState.firstVisibleItemIndex * avgItemSize + lazyListState.firstVisibleItemScrollOffset).toInt()
      raw.coerceIn(0, estimatedMaxScroll.coerceAtLeast(0))
    }
  }
  val ratio = when {
    !canForward -> 1f
    !canBackward -> 0f
    estimatedMaxScroll > 0 -> (offsetPx.toFloat() / estimatedMaxScroll.toFloat()).coerceIn(0f, 1f)
    else -> 1f
  }
  return ScrollMetrics(
    offsetPx = offsetPx,
    maxScrollPx = estimatedMaxScroll,
    ratio = ratio,
    hasItems = true
  )
}

internal fun computeBookProgressPercent(
  lazyListState: LazyListState,
  currentChapterIndex: Int,
  totalChapters: Int
): Int {
  if (totalChapters <= 0) return 0
  val metrics = computeScrollMetrics(lazyListState)
  val chapterRatio = if (metrics.hasItems) metrics.ratio else 1f
  return (((currentChapterIndex + chapterRatio) / totalChapters.toFloat()) * 100f).toInt().coerceIn(0, 100)
}

internal suspend fun restoreLazyListScrollPosition(
  lazyListState: LazyListState,
  request: ScrollRestoreRequest
) {
  val totalItems = lazyListState.layoutInfo.totalItemsCount
  if (totalItems <= 0) return
  when {
    request.toEnd -> {
      val lastIndex = (totalItems - 1).coerceAtLeast(0)
      lazyListState.scrollToItem(lastIndex)
      if (lazyListState.canScrollForward) {
        val lastVisible = lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()
        if (lastVisible != null && lastVisible.size > 0) {
          lazyListState.scrollBy(lastVisible.size.toFloat())
        }
      }
    }
    request.offset <= 0 -> {
      lazyListState.scrollToItem(0, 0)
    }
    else -> {
      val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
      val avgItemSize = if (visibleItems.isNotEmpty()) {
        (visibleItems.sumOf { it.size }.toFloat() / visibleItems.size.toFloat()).coerceAtLeast(1f)
      } else {
        100f
      }
      val targetIndex = (request.offset / avgItemSize).toInt().coerceIn(0, (totalItems - 1).coerceAtLeast(0))
      val remainderOffset = (request.offset - (targetIndex * avgItemSize).toInt()).coerceAtLeast(0)
      lazyListState.scrollToItem(targetIndex, remainderOffset)
    }
  }
}

@Composable
internal fun ScrollReaderStatusBar(
  lazyListState: LazyListState,
  currentChapterIndex: Int,
  totalChapters: Int,
  chapterTitle: String,
  textColor: Color,
  horizontalPadding: Dp,
  showTime: Boolean,
  showBattery: Boolean,
  showPage: Boolean,
  showProgress: Boolean,
  modifier: Modifier = Modifier,
  mutedTextColor: Color = textColor,
  mutedIconColor: Color = textColor,
  onProgressRecomposed: ((Int) -> Unit)? = null
) {
  val bookProgressPercent by remember(lazyListState, currentChapterIndex, totalChapters) {
    derivedStateOf {
      computeBookProgressPercent(
        lazyListState = lazyListState,
        currentChapterIndex = currentChapterIndex,
        totalChapters = totalChapters
      )
    }
  }
  onProgressRecomposed?.invoke(bookProgressPercent)
  ReaderStatusBar(
    chapterTitle = chapterTitle,
    pageText = "${currentChapterIndex + 1}/$totalChapters",
    bookProgressPercent = bookProgressPercent,
    textColor = textColor,
    horizontalPadding = horizontalPadding,
    showTime = showTime,
    showBattery = showBattery,
    showPage = showPage,
    showProgress = showProgress,
    mutedTextColor = mutedTextColor,
    mutedIconColor = mutedIconColor,
    modifier = modifier
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
  viewModel: ReaderViewModel,
  book: BookEntity,
  modifier: Modifier = Modifier,
  lazyListState: LazyListState = rememberLazyListState()
) {
  val chapter by viewModel.activeChapter.collectAsState()
  val prevChapterState by viewModel.previousChapter.collectAsState()
  val nextChapterState by viewModel.nextChapter.collectAsState()
  val chapters by viewModel.activeBookChapters.collectAsState()
  val comicChapters by viewModel.activeComicChapters.collectAsState()
  val bookmarks by viewModel.activeBookmarks.collectAsState()
  val highlights by viewModel.activeHighlights.collectAsState()
  val settings by viewModel.readerSettings.collectAsState()
  val scrollRestore by viewModel.scrollRestoreRequest.collectAsState()

  var showControls by remember { mutableStateOf(false) }
  var showSettingsSheet by remember { mutableStateOf(false) }
  var showTocSheet by remember { mutableStateOf(false) }
  var showSearchSheet by remember { mutableStateOf(false) }
  var highlightTarget by remember { mutableStateOf<HighlightEditorTarget?>(null) }
  var pendingNotesExportMarkdown by remember { mutableStateOf(true) }

  // Auto-read engine state
  var isAutoReading by remember { mutableStateOf(false) }
  var isAutoReadPaused by remember { mutableStateOf(false) }
  var showAutoReadMiniBar by remember { mutableStateOf(false) }
  var autoPageProgress by remember { mutableFloatStateOf(0f) }

  // Screen keep-awake interaction timestamp
  var lastInteractionMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

  // Debounce heavy background reader repagination while the settings bottom sheet is open
  // so slider drags glide at 60/120fps while the in-sheet Live Preview updates with 0ms latency.
  var readerRenderSettings by remember { mutableStateOf(settings) }
  LaunchedEffect(settings, showSettingsSheet) {
    if (showSettingsSheet) {
      delay(90)
    }
    readerRenderSettings = settings
  }

  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val lifecycleOwner = LocalLifecycleOwner.current
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  val density = LocalDensity.current

  // Track latest reading position across both SCROLL and paged modes
  var lastPagedCharOffset by remember(chapter?.chapterIndex) { mutableIntStateOf(0) }
  var lastProgressRatio by remember(chapter?.chapterIndex) { mutableFloatStateOf(0f) }

  // Deferred offset reader: never read LazyListState during top-level ReaderScreen composition
  val getCurrentReadingOffset: () -> Int = {
    if (settings.pageTurnMode == PageTurnMode.SCROLL) {
      computeScrollMetrics(lazyListState).offsetPx
    } else {
      lastPagedCharOffset
    }
  }
  val latestGetCurrentReadingOffset by rememberUpdatedState(getCurrentReadingOffset)

  // --- Window-level Brightness (restores system brightness on exit) ---
  DisposableEffect(activity, settings.useSystemBrightness, settings.readerBrightness) {
    val window = activity?.window
    if (window != null) {
      val attrs = window.attributes
      attrs.screenBrightness = if (settings.useSystemBrightness) {
        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
      } else {
        settings.readerBrightness.coerceIn(0.03f, 1.0f)
      }
      window.attributes = attrs
    }
    onDispose {
      val w = activity?.window
      if (w != null) {
        val attrs = w.attributes
        attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        w.attributes = attrs
      }
    }
  }

  // --- Screen Keep-Awake (0 = system, >0 = N min idle timeout, -1 = always on) ---
  LaunchedEffect(activity, settings.keepScreenOnMinutes, lastInteractionMillis, isAutoReading) {
    val window = activity?.window ?: return@LaunchedEffect
    when {
      isAutoReading || settings.keepScreenOnMinutes < 0 -> {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      }
      settings.keepScreenOnMinutes == 0 -> {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      }
      else -> {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        delay(settings.keepScreenOnMinutes.toLong() * 60_000L)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      }
    }
  }
  DisposableEffect(activity) {
    onDispose {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  // --- Full-screen Immersive Mode (optional status bar hiding) ---
  DisposableEffect(activity, settings.fullScreenImmersive) {
    val window = activity?.window
    if (window != null) {
      val controller = WindowCompat.getInsetsController(window, window.decorView)
      if (settings.fullScreenImmersive) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
      } else {
        controller.show(WindowInsetsCompat.Type.statusBars())
      }
    }
    onDispose {
      val w = activity?.window
      if (w != null) {
        WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.statusBars())
      }
    }
  }

  BackHandler {
    when {
      isAutoReading -> {
        isAutoReading = false
        isAutoReadPaused = false
        showAutoReadMiniBar = false
      }
      showControls -> showControls = false
      else -> viewModel.closeReader(getCurrentReadingOffset())
    }
  }

  // Pause & flush timer on background, resume on foreground
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
          if (isAutoReading) isAutoReadPaused = true
          viewModel.pauseAndFlushTimer(latestGetCurrentReadingOffset())
        }
        Lifecycle.Event.ON_RESUME -> {
          viewModel.resumeTimer()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  // Show feedback inside reader (bookmark toggled, favorite toggled, watermark saved, highlights)
  LaunchedEffect(Unit) {
    viewModel.uiMessages.collect { msg ->
      snackbarHostState.showSnackbar(msg.text)
    }
  }

  // Zero-permission Photo Picker for custom watermark background
  val watermarkPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      viewModel.saveCustomWatermarkImage(uri)
    }
  }

  // Zero-permission SAF font picker (.ttf / .otf / .ttc)
  val fontPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    if (uri != null) {
      var displayName = "custom_font.ttf"
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex >= 0) {
          displayName = cursor.getString(nameIndex) ?: displayName
        }
      }
      viewModel.importCustomFont(uri, displayName)
    }
  }

  // Zero-permission SAF notes exporter (.md / .txt)
  val notesExportLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("text/plain")
  ) { uri: Uri? ->
    if (uri != null) {
      viewModel.exportActiveBookNotes(uri, asMarkdown = pendingNotesExportMarkdown)
    }
  }

  // Load custom watermark bitmap asynchronously with dimension downsampling & OOM protection
  var customWatermarkBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
  LaunchedEffect(settings.customWatermarkPath) {
    val rawPath = settings.customWatermarkPath?.substringBefore("?")
    customWatermarkBitmap = if (!rawPath.isNullOrBlank()) {
      withContext(Dispatchers.IO) {
        val file = File(rawPath)
        if (file.exists()) decodeWatermarkBitmapSafely(file.absolutePath) else null
      }
    } else {
      null
    }
  }

  val isComicBook = remember(book.format) { isComicBookFormat(book.format) }
  val activeChapterIndex = chapter?.chapterIndex ?: -1
  val chapterHighlights = remember(highlights, activeChapterIndex) {
    highlights.filter { it.chapterIndex == activeChapterIndex }
  }
  val displayChapterTitle = remember(chapter?.title, readerRenderSettings.chineseConversionMode) {
    ChineseScriptConverter.convert(chapter?.title ?: "正在加载章节...", readerRenderSettings.chineseConversionMode)
  }
  val tocLookupIndex = remember(chapters) { TocLookupIndex.build(chapters) }

  // Build styled content blocks (Chinese conversion + paragraph split + indentation + EPUB inline images + TOC links + dialogue + user highlights)
  val styledBlocks = remember(
    chapter?.content,
    chapter?.title,
    chapter?.chapterIndex,
    tocLookupIndex,
    chapterHighlights,
    isComicBook,
    readerRenderSettings.effectiveIndentChars,
    readerRenderSettings.dialogueHighlightEnabled,
    readerRenderSettings.dialogueColorHex,
    readerRenderSettings.cycleSpeakerColors,
    readerRenderSettings.speakerColorRules,
    readerRenderSettings.chineseConversionMode,
    readerRenderSettings.theme.isDark
  ) {
    if (isComicBook) {
      emptyList()
    } else {
      buildStyledBlocks(
        rawContent = chapter?.content ?: "",
        settings = readerRenderSettings,
        currentChapterTitle = chapter?.title ?: "",
        currentChapterIndex = chapter?.chapterIndex ?: -1,
        allChapters = chapters,
        chapterHighlights = chapterHighlights,
        tocLookupIndex = tocLookupIndex
      )
    }
  }

  val renderedContent = remember(styledBlocks) {
    val textBlocks = styledBlocks.filterIsInstance<StyledReaderBlock.Text>()
    if (textBlocks.isEmpty()) {
      AnnotatedString("")
    } else {
      buildAnnotatedString {
        textBlocks.forEachIndexed { idx, tb ->
          if (idx > 0) append("\n")
          append(tb.content)
        }
      }
    }
  }

  // --- Auto-Read Engine (Scroll & Paged) ---
  LaunchedEffect(
    isAutoReading,
    isAutoReadPaused,
    settings.pageTurnMode,
    settings.autoScrollSpeed,
    settings.autoPageIntervalSec,
    chapter?.chapterIndex,
    chapters.size,
    isComicBook
  ) {
    if (!isAutoReading || isAutoReadPaused || isComicBook) {
      if (!isAutoReading) autoPageProgress = 0f
      return@LaunchedEffect
    }
    if (settings.pageTurnMode == PageTurnMode.SCROLL) {
      autoPageProgress = 0f
      while (isAutoReading && !isAutoReadPaused) {
        delay(16L)
        val pxPerFrame = (settings.autoScrollSpeed * 0.45f * density.density).coerceIn(0.4f, 18f)
        if (lazyListState.layoutInfo.visibleItemsInfo.isNotEmpty() && lazyListState.canScrollBackward && !lazyListState.canScrollForward) {
          val curIdx = chapter?.chapterIndex ?: 0
          if (curIdx < chapters.size - 1) {
            viewModel.nextChapter()
            delay(350L)
          } else {
            isAutoReading = false
            showAutoReadMiniBar = false
            break
          }
        } else {
          lazyListState.scrollBy(pxPerFrame)
        }
      }
    } else {
      val totalMs = (settings.autoPageIntervalSec.coerceIn(3, 60) * 1000L)
      var elapsedMs = 0L
      val tickMs = 50L
      while (isAutoReading && !isAutoReadPaused) {
        delay(tickMs)
        elapsedMs += tickMs
        autoPageProgress = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        if (elapsedMs >= totalMs) {
          elapsedMs = 0L
          autoPageProgress = 0f
          viewModel.turnPage(forward = true)
        }
      }
    }
  }

  // Restore saved scroll position (only in SCROLL mode)
  LaunchedEffect(scrollRestore, chapter?.chapterIndex, styledBlocks, settings.pageTurnMode) {
    if (settings.pageTurnMode != PageTurnMode.SCROLL) return@LaunchedEffect
    val req = scrollRestore ?: return@LaunchedEffect
    if (chapter?.chapterIndex == req.chapterIndex) {
      withFrameNanos {}
      withFrameNanos {}
      restoreLazyListScrollPosition(lazyListState, req)
      viewModel.consumeScrollRestore()
    }
  }

  // Restore approximate reading ratio when switching from a paged mode back to SCROLL mode
  LaunchedEffect(settings.pageTurnMode, chapter?.chapterIndex) {
    if (settings.pageTurnMode == PageTurnMode.SCROLL && scrollRestore == null && lastProgressRatio > 0f) {
      withFrameNanos {}
      withFrameNanos {}
      val totalItems = lazyListState.layoutInfo.totalItemsCount
      if (totalItems > 0) {
        val targetIndex = (lastProgressRatio.coerceIn(0f, 1f) * (totalItems - 1)).toInt().coerceIn(0, totalItems - 1)
        lazyListState.scrollToItem(targetIndex, 0)
      }
    }
  }

  // Persist reading progress & track scroll-based chars read (SCROLL mode)
  LaunchedEffect(chapter?.chapterIndex, settings.pageTurnMode) {
    if (settings.pageTurnMode != PageTurnMode.SCROLL) return@LaunchedEffect
    snapshotFlow { computeScrollMetrics(lazyListState) }
      .distinctUntilChanged()
      .collect { metrics ->
        if (metrics.hasItems) {
          lastProgressRatio = metrics.ratio
        }
        if (scrollRestore == null && metrics.hasItems) {
          viewModel.saveReadingProgress(metrics.offsetPx, maxScroll = metrics.maxScrollPx)
        }
      }
  }

  val isCurrentBookmarked = bookmarks.any { it.chapterIndex == (chapter?.chapterIndex ?: -1) }
  val accentColor = MaterialTheme.colorScheme.primary
  val hasModalOpen = showSettingsSheet || showTocSheet || showSearchSheet || highlightTarget != null
  val highlightParagraphActionLabel = stringResource(R.string.a11y_reader_highlight_paragraph)
  val autoReadBarDescription = stringResource(R.string.a11y_reader_autoread_bar)

  var prevAutoReading by remember { mutableStateOf(isAutoReading) }
  var prevAutoReadPaused by remember { mutableStateOf(isAutoReadPaused) }
  var autoReadLiveAnnouncement by remember { mutableStateOf("") }

  LaunchedEffect(isAutoReading, isAutoReadPaused) {
    if (isAutoReading != prevAutoReading) {
      autoReadLiveAnnouncement = if (isAutoReading) "已开启自动阅读" else "已停止自动阅读"
    } else if (isAutoReading && isAutoReadPaused != prevAutoReadPaused) {
      autoReadLiveAnnouncement = if (isAutoReadPaused) "已暂停自动阅读" else "已继续自动阅读"
    }
    prevAutoReading = isAutoReading
    prevAutoReadPaused = isAutoReadPaused
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(settings.theme.backgroundColor)
  ) {
    // Mounted polite live region for discrete auto-read state transitions
    Box(
      modifier = Modifier
        .size(1.dp)
        .liveStatus(LiveRegionMode.Polite)
        .semantics { contentDescription = autoReadLiveAnnouncement }
        .testTag("reader_autoread_live_status")
    )
    if (isComicBook) {
      ComicReaderView(
        book = book,
        chapters = comicChapters,
        settings = settings,
        isCurrentBookmarked = isCurrentBookmarked,
        restoreRequest = scrollRestore,
        pageTurnEvents = viewModel.pageTurnEvents,
        onBack = { pageOffset -> viewModel.closeReader(pageOffset) },
        onOpenToc = { showTocSheet = true },
        onToggleBookmark = { snippet, pageOffset ->
          viewModel.toggleCurrentChapterBookmark(snippet, pageOffset)
        },
        onToggleFavorite = { viewModel.toggleFavorite(book) },
        onUpdateComicMode = { newMode ->
          viewModel.updateReaderSettings { it.copy(comicReadingMode = newMode) }
        },
        onToggleComicDarkBg = { dark ->
          viewModel.updateReaderSettings { it.copy(comicDarkBackground = dark) }
        },
        onRestoreConsumed = { viewModel.consumeScrollRestore() },
        onPageChanged = { chapIdx, pageInChap, ratio ->
          lastPagedCharOffset = pageInChap
          lastProgressRatio = ratio
          viewModel.saveComicProgress(chapIdx, pageInChap, ratio)
        },
        keyboardShortcutsEnabled = !hasModalOpen,
        modifier = Modifier.fillMaxSize()
      )
    } else if (settings.pageTurnMode == PageTurnMode.SCROLL) {
      // --- Vertical Continuous Scroll Mode ---
      if (settings.theme == ReaderTheme.WATERMARK) {
        PageWatermarkLayer(
          bitmap = customWatermarkBitmap,
          alpha = settings.watermarkAlpha
        )
      }

      var viewportHeightPx by remember { mutableFloatStateOf(1000f) }

      LaunchedEffect(Unit) {
        viewModel.pageTurnEvents.collect { event ->
          val step = (viewportHeightPx * 0.82f).coerceAtLeast(300f)
          when (event) {
            PageTurnEvent.NEXT -> {
              if (!lazyListState.canScrollForward) {
                viewModel.nextChapter()
              } else {
                lazyListState.animateScrollBy(step)
              }
            }
            PageTurnEvent.PREV -> {
              if (!lazyListState.canScrollBackward) {
                viewModel.previousChapter(scrollToEnd = true)
              } else {
                lazyListState.animateScrollBy(-step)
              }
            }
          }
        }
      }

      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val totalHeight = maxHeight
        val scrollFocusRequester = remember { FocusRequester() }
        LaunchedEffect(totalHeight) {
          viewportHeightPx = with(density) { totalHeight.toPx() }
        }
        LaunchedEffect(hasModalOpen) {
          if (!hasModalOpen) {
            runCatching { scrollFocusRequester.requestFocus() }
          }
        }

        val scrollPrevPage: () -> Unit = {
          lastInteractionMillis = System.currentTimeMillis()
          scope.launch {
            val step = (viewportHeightPx * 0.82f).coerceAtLeast(300f)
            if (!lazyListState.canScrollBackward) {
              viewModel.previousChapter(scrollToEnd = true)
            } else {
              lazyListState.animateScrollBy(-step)
            }
          }
        }

        val scrollNextPage: () -> Unit = {
          lastInteractionMillis = System.currentTimeMillis()
          scope.launch {
            val step = (viewportHeightPx * 0.82f).coerceAtLeast(300f)
            if (!lazyListState.canScrollForward) {
              viewModel.nextChapter()
            } else {
              lazyListState.animateScrollBy(step)
            }
          }
        }

        val handleScrollTap: (Float) -> Unit = { tapFractionX ->
          lastInteractionMillis = System.currentTimeMillis()
          if (isAutoReading) {
            isAutoReadPaused = !isAutoReadPaused
            showAutoReadMiniBar = true
          } else {
            when (
              resolveTapZoneAction(
                tapFractionX = tapFractionX,
                preset = settings.tapZonePreset,
                tapToTurnEnabled = settings.tapToTurnPageEnabled
              )
            ) {
              -1 -> scrollPrevPage()
              1 -> scrollNextPage()
              else -> showControls = !showControls
            }
          }
        }

        val openHighlightForParagraph: (String, Int) -> Unit = { paraText, startOff ->
          val clean = paraText.trim()
          if (clean.isNotEmpty() && chapter != null) {
            isAutoReadPaused = true
            val existing = chapterHighlights.firstOrNull { hl ->
              clean.contains(hl.selectedText) || hl.selectedText.contains(clean)
            }
            highlightTarget = HighlightEditorTarget(
              paragraphText = clean,
              paragraphStartOffset = startOff,
              chapterIndex = chapter!!.chapterIndex,
              chapterTitle = chapter!!.title,
              existing = existing
            )
          }
        }

        val highlightFirstParagraph: () -> Unit = {
          val firstTextBlock = styledBlocks
            .filterIsInstance<StyledReaderBlock.Text>()
            .firstOrNull { it.content.text.isNotBlank() }
          if (firstTextBlock != null) {
            openHighlightForParagraph(firstTextBlock.content.text, firstTextBlock.startOffset)
          }
        }

        val resolvedBodyFontFamily = rememberResolvedFontFamily(
          fontId = readerRenderSettings.selectedFontId,
          customFonts = readerRenderSettings.customFonts,
          weight = readerRenderSettings.fontWeightValue
        )
        val resolvedTitleFontFamily = rememberResolvedFontFamily(
          fontId = readerRenderSettings.selectedFontId,
          customFonts = readerRenderSettings.customFonts,
          weight = (readerRenderSettings.fontWeightValue + 200).coerceIn(400, 1000)
        )
        val bodyStyleScroll = remember(
          readerRenderSettings.fontSize,
          readerRenderSettings.bodyFontWeight,
          readerRenderSettings.lineHeight,
          readerRenderSettings.letterSpacing,
          resolvedBodyFontFamily,
          readerRenderSettings.theme.textColor
        ) {
          TextStyle(
            fontSize = readerRenderSettings.fontSize,
            fontWeight = readerRenderSettings.bodyFontWeight,
            lineHeight = readerRenderSettings.lineHeight,
            letterSpacing = readerRenderSettings.letterSpacing,
            fontFamily = resolvedBodyFontFamily,
            color = readerRenderSettings.theme.textColor
          )
        }
        val titleStyleScroll = remember(
          readerRenderSettings.fontSizeSp,
          readerRenderSettings.titleFontWeight,
          resolvedTitleFontFamily,
          readerRenderSettings.theme.textColor
        ) {
          TextStyle(
            fontSize = (readerRenderSettings.fontSizeSp + 6f).sp,
            fontWeight = readerRenderSettings.titleFontWeight,
            fontFamily = resolvedTitleFontFamily,
            color = readerRenderSettings.theme.textColor
          )
        }
        val maxScrollImageDp = (totalHeight * 0.72f).coerceAtLeast(220.dp)

        LazyColumn(
          state = lazyListState,
          contentPadding = PaddingValues(
            start = readerRenderSettings.marginHorizontal,
            end = readerRenderSettings.marginHorizontal,
            top = readerRenderSettings.marginVertical + 12.dp,
            bottom = readerRenderSettings.marginVertical + 44.dp
          ),
          modifier = Modifier
            .fillMaxSize()
            .readerAccessibilityControls(
              onPreviousPage = scrollPrevPage,
              onNextPage = scrollNextPage,
              onScrollUp = scrollPrevPage,
              onScrollDown = scrollNextPage,
              onToggleControls = {
                lastInteractionMillis = System.currentTimeMillis()
                showControls = !showControls
              },
              onToggleAutoReadPause = {
                lastInteractionMillis = System.currentTimeMillis()
                isAutoReadPaused = !isAutoReadPaused
              },
              isAutoReading = isAutoReading,
              isAutoReadPaused = isAutoReadPaused,
              onHighlightParagraph = highlightFirstParagraph,
              keyboardShortcutsEnabled = !hasModalOpen,
              characterShortcutMode = settings.characterShortcutMode,
              focusRequester = scrollFocusRequester
            )
            .pointerInput(settings.tapToTurnPageEnabled, settings.tapZonePreset, isAutoReading) {
              detectTapGestures { offset ->
                val width = size.width.coerceAtLeast(1).toFloat()
                handleScrollTap(offset.x / width)
              }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("reader_content_area")
        ) {
          item(key = "chapter_title_$activeChapterIndex", contentType = "chapter_title") {
            WavyDialogueText(
              text = AnnotatedString(displayChapterTitle),
              style = titleStyleScroll,
              isDarkTheme = readerRenderSettings.theme.isDark,
              modifier = Modifier
                .padding(bottom = 18.dp)
                .semanticHeading()
            )
          }

          itemsIndexed(
            items = styledBlocks,
            key = { idx, block -> "${activeChapterIndex}_${idx}_${block.startOffset}" },
            contentType = { _, block ->
              when (block) {
                is StyledReaderBlock.Text -> "text"
                is StyledReaderBlock.Image -> "image"
                is StyledReaderBlock.Link -> "link"
              }
            }
          ) { _, block ->
            when (block) {
              is StyledReaderBlock.Text -> {
                WavyDialogueText(
                  text = block.content,
                  style = bodyStyleScroll,
                  isDarkTheme = readerRenderSettings.theme.isDark,
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = readerRenderSettings.paragraphSpacing)
                    .semantics(mergeDescendants = true) {
                      customActions = listOf(
                        CustomAccessibilityAction(highlightParagraphActionLabel) {
                          openHighlightForParagraph(block.content.text, block.startOffset)
                          true
                        }
                      )
                    }
                    .pointerInput(block.startOffset, block.content.text, settings.tapToTurnPageEnabled, settings.tapZonePreset, isAutoReading) {
                      detectTapGestures(
                        onLongPress = {
                          openHighlightForParagraph(block.content.text, block.startOffset)
                        },
                        onTap = { tapOffset ->
                          val w = size.width.coerceAtLeast(1).toFloat()
                          handleScrollTap(tapOffset.x / w)
                        }
                      )
                    }
                )
              }
              is StyledReaderBlock.Image -> {
                EpubInlineImage(
                  imagePath = block.imagePath,
                  altText = block.altText,
                  textColor = readerRenderSettings.theme.textColor,
                  isDarkTheme = readerRenderSettings.theme.isDark,
                  maxHeightDp = maxScrollImageDp,
                  mutedTextColor = readerRenderSettings.theme.mutedTextColor,
                  mutedIconColor = readerRenderSettings.theme.mutedIconColor,
                  modifier = Modifier.fillMaxWidth()
                )
              }
              is StyledReaderBlock.Link -> {
                InBookTocLinkRow(
                  label = block.label,
                  targetChapterIndex = block.targetChapterIndex,
                  textColor = readerRenderSettings.theme.textColor,
                  isDarkTheme = readerRenderSettings.theme.isDark,
                  bodyStyle = bodyStyleScroll,
                  onClick = {
                    viewModel.jumpToChapter(block.targetChapterIndex, targetOffset = 0, scrollToEnd = false)
                  }
                )
              }
            }
          }

          item(key = "chapter_nav_footer_$activeChapterIndex", contentType = "chapter_footer") {
            Column(modifier = Modifier.fillMaxWidth()) {
              Spacer(modifier = Modifier.height(48.dp))

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                TextButton(
                  onClick = { viewModel.previousChapter(scrollToEnd = false) },
                  enabled = (chapter?.chapterIndex ?: 0) > 0,
                  modifier = Modifier.testTag("reader_prev_chapter_button")
                ) {
                  Icon(Icons.Default.NavigateBefore, contentDescription = null)
                  Text("上一章")
                }

                TextButton(
                  onClick = { viewModel.nextChapter() },
                  enabled = (chapter?.chapterIndex ?: 0) < chapters.size - 1,
                  modifier = Modifier.testTag("reader_next_chapter_button")
                ) {
                  Text("下一章")
                  Icon(Icons.Default.NavigateNext, contentDescription = null)
                }
              }
            }
          }
        }
      }

      if (chapters.isNotEmpty() && !showControls && settings.showBottomStatusBar) {
        val currentIdx = chapter?.chapterIndex ?: 0
        ScrollReaderStatusBar(
          lazyListState = lazyListState,
          currentChapterIndex = currentIdx,
          totalChapters = chapters.size,
          chapterTitle = displayChapterTitle,
          textColor = settings.theme.textColor,
          horizontalPadding = readerRenderSettings.marginHorizontal,
          showTime = settings.showStatusBarTime,
          showBattery = settings.showStatusBarBattery,
          showPage = settings.showStatusBarPage,
          showProgress = settings.showStatusBarProgress,
          mutedTextColor = settings.theme.mutedTextColor,
          mutedIconColor = settings.theme.mutedIconColor,
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
        )
      }
    } else {
      // --- True Paginated Modes: SLIDE / COVER / SIMULATION / FADE / NONE ---
      val loadedChapter = chapter
      if (loadedChapter == null) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.backgroundColor)
        )
      } else {
        val activeChapIdx = loadedChapter.chapterIndex
        val prevChapter = prevChapterState?.takeIf { it.chapterIndex == activeChapIdx - 1 }
        val nextChapter = nextChapterState?.takeIf { it.chapterIndex == activeChapIdx + 1 }

        val prevChapterHighlights = remember(highlights, activeChapIdx) {
          highlights.filter { it.chapterIndex == activeChapIdx - 1 }
        }
        val nextChapterHighlights = remember(highlights, activeChapIdx) {
          highlights.filter { it.chapterIndex == activeChapIdx + 1 }
        }

        val prevStyledBlocks = remember(
          prevChapter?.content,
          prevChapter?.title,
          prevChapter?.chapterIndex,
          tocLookupIndex,
          prevChapterHighlights,
          readerRenderSettings.effectiveIndentChars,
          readerRenderSettings.dialogueHighlightEnabled,
          readerRenderSettings.dialogueColorHex,
          readerRenderSettings.cycleSpeakerColors,
          readerRenderSettings.speakerColorRules,
          readerRenderSettings.chineseConversionMode,
          readerRenderSettings.theme.isDark
        ) {
          prevChapter?.let {
            buildStyledBlocks(
              rawContent = it.content,
              settings = readerRenderSettings,
              currentChapterTitle = it.title,
              currentChapterIndex = it.chapterIndex,
              allChapters = chapters,
              chapterHighlights = prevChapterHighlights,
              tocLookupIndex = tocLookupIndex
            )
          }
        }

        val nextStyledBlocks = remember(
          nextChapter?.content,
          nextChapter?.title,
          nextChapter?.chapterIndex,
          tocLookupIndex,
          nextChapterHighlights,
          readerRenderSettings.effectiveIndentChars,
          readerRenderSettings.dialogueHighlightEnabled,
          readerRenderSettings.dialogueColorHex,
          readerRenderSettings.cycleSpeakerColors,
          readerRenderSettings.speakerColorRules,
          readerRenderSettings.chineseConversionMode,
          readerRenderSettings.theme.isDark
        ) {
          nextChapter?.let {
            buildStyledBlocks(
              rawContent = it.content,
              settings = readerRenderSettings,
              currentChapterTitle = it.title,
              currentChapterIndex = it.chapterIndex,
              allChapters = chapters,
              chapterHighlights = nextChapterHighlights,
              tocLookupIndex = tocLookupIndex
            )
          }
        }

        val prevTitleConverted = remember(prevChapter?.title, readerRenderSettings.chineseConversionMode) {
          prevChapter?.title?.let { ChineseScriptConverter.convert(it, readerRenderSettings.chineseConversionMode) }
        }
        val nextTitleConverted = remember(nextChapter?.title, readerRenderSettings.chineseConversionMode) {
          nextChapter?.title?.let { ChineseScriptConverter.convert(it, readerRenderSettings.chineseConversionMode) }
        }

        val safeInitialOffset = remember(activeChapIdx, readerRenderSettings.pageTurnMode) {
          when {
            lastPagedCharOffset > 0 -> lastPagedCharOffset
            lastProgressRatio > 0f && renderedContent.isNotEmpty() ->
              (lastProgressRatio * (renderedContent.length - 1)).toInt().coerceIn(0, renderedContent.length - 1)
            activeChapIdx == book.currentChapterIndex -> book.currentScrollOffset.coerceAtLeast(0)
            else -> 0
          }
        }
        PagedReaderView(
          chapterIndex = activeChapIdx,
          totalChapters = chapters.size,
          chapterTitle = displayChapterTitle,
          renderedContent = renderedContent,
          settings = readerRenderSettings,
          customWatermarkBitmap = customWatermarkBitmap,
          initialCharOffset = safeInitialOffset,
          restoreRequest = scrollRestore,
          pageTurnEvents = viewModel.pageTurnEvents,
          onToggleControls = {
            lastInteractionMillis = System.currentTimeMillis()
            if (isAutoReading) {
              isAutoReadPaused = !isAutoReadPaused
              showAutoReadMiniBar = true
            } else {
              showControls = !showControls
            }
          },
          onRequestPrevChapterEnd = {
            lastInteractionMillis = System.currentTimeMillis()
            if (activeChapIdx > 0) {
              viewModel.previousChapter(scrollToEnd = true)
            }
          },
          onRequestNextChapter = {
            lastInteractionMillis = System.currentTimeMillis()
            if (activeChapIdx < chapters.size - 1) {
              lastPagedCharOffset = 0
              lastProgressRatio = 0f
              viewModel.nextChapter()
            } else if (isAutoReading) {
              isAutoReading = false
              showAutoReadMiniBar = false
            }
          },
          onRestoreConsumed = {
            viewModel.consumeScrollRestore()
          },
          onProgressChanged = { _, _, charOffset, ratio ->
            lastInteractionMillis = System.currentTimeMillis()
            lastPagedCharOffset = charOffset
            lastProgressRatio = ratio.coerceIn(0f, 1f)
            viewModel.savePagedProgress(charOffset, ratio)
          },
          prevChapterTitle = prevTitleConverted,
          nextChapterTitle = nextTitleConverted,
          styledBlocks = styledBlocks,
          prevStyledBlocks = prevStyledBlocks,
          nextStyledBlocks = nextStyledBlocks,
          onJumpToChapter = { targetIdx ->
            lastPagedCharOffset = 0
            lastProgressRatio = 0f
            viewModel.jumpToChapter(targetIdx, targetOffset = 0, scrollToEnd = false)
          },
          onLongPressParagraph = { paraText, startOff ->
            val clean = paraText.trim()
            if (clean.isNotEmpty()) {
              isAutoReadPaused = true
              val existing = chapterHighlights.firstOrNull { hl ->
                clean.contains(hl.selectedText) || hl.selectedText.contains(clean)
              }
              highlightTarget = HighlightEditorTarget(
                paragraphText = clean,
                paragraphStartOffset = startOff,
                chapterIndex = loadedChapter.chapterIndex,
                chapterTitle = loadedChapter.title,
                existing = existing
              )
            }
          },
          isAutoReading = isAutoReading,
          isAutoReadPaused = isAutoReadPaused,
          onToggleAutoReadPause = {
            lastInteractionMillis = System.currentTimeMillis()
            isAutoReadPaused = !isAutoReadPaused
          },
          keyboardShortcutsEnabled = !hasModalOpen,
          modifier = Modifier.fillMaxSize()
        )
      }
    }

    // Hairline Auto-Page Progress Indicator in PAGED mode while Auto-Reading
    if (!isComicBook && isAutoReading && settings.pageTurnMode != PageTurnMode.SCROLL) {
      LinearProgressIndicator(
        progress = { autoPageProgress },
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .fillMaxWidth()
          .height(2.5.dp)
          .testTag("autoread_progress_bar"),
        color = accentColor.copy(alpha = 0.72f),
        trackColor = settings.theme.trackColor
      )
    }

    // Floating Auto-Read Mini Control Capsule — always mounted and focusable while isAutoReading is true
    AnimatedVisibility(
      visible = !isComicBook && isAutoReading,
      enter = fadeIn() + slideInVertically { it },
      exit = fadeOut() + slideOutVertically { it },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
      val pixelStyle = com.example.ui.theme.isPixelStyle
      Surface(
        color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shape = CircleShape,
        shadowElevation = if (pixelStyle) 4.dp else 8.dp,
        border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
          .focusable()
          .semantics { contentDescription = autoReadBarDescription }
          .testTag("autoread_mini_bar")
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          IconButton(
            onClick = { isAutoReadPaused = !isAutoReadPaused },
            modifier = Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .testTag("autoread_toggle_pause_button")
          ) {
            Icon(
              imageVector = if (isAutoReadPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
              contentDescription = if (isAutoReadPaused) "继续自动阅读" else "暂停自动阅读",
              tint = MaterialTheme.colorScheme.primary
            )
          }

          IconButton(
            onClick = {
              if (settings.pageTurnMode == PageTurnMode.SCROLL) {
                viewModel.updateReaderSettings { it.copy(autoScrollSpeed = (it.autoScrollSpeed - 1f).coerceIn(1f, 10f)) }
              } else {
                viewModel.updateReaderSettings { it.copy(autoPageIntervalSec = (it.autoPageIntervalSec + 2).coerceIn(3, 60)) }
              }
            },
            modifier = Modifier.testTag("autoread_slower_button")
          ) {
            Icon(Icons.Default.Remove, contentDescription = "减速", modifier = Modifier.size(18.dp))
          }

          Text(
            text = if (settings.pageTurnMode == PageTurnMode.SCROLL) {
              "速度 ${settings.autoScrollSpeed.toInt()}档"
            } else {
              "${settings.autoPageIntervalSec}秒/页"
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp)
          )

          IconButton(
            onClick = {
              if (settings.pageTurnMode == PageTurnMode.SCROLL) {
                viewModel.updateReaderSettings { it.copy(autoScrollSpeed = (it.autoScrollSpeed + 1f).coerceIn(1f, 10f)) }
              } else {
                viewModel.updateReaderSettings { it.copy(autoPageIntervalSec = (it.autoPageIntervalSec - 2).coerceIn(3, 60)) }
              }
            },
            modifier = Modifier.testTag("autoread_faster_button")
          ) {
            Icon(Icons.Default.Add, contentDescription = "加速", modifier = Modifier.size(18.dp))
          }

          IconButton(
            onClick = {
              isAutoReading = false
              isAutoReadPaused = false
              showAutoReadMiniBar = false
            },
            modifier = Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .testTag("autoread_stop_button")
          ) {
            Icon(Icons.Default.Close, contentDescription = "退出自动阅读", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
          }
        }
      }
    }

    // Top Floating Capsule Bar (Apple Books Cool Minimalist) — text books only; comics have dedicated HUD
    AnimatedVisibility(
      visible = !isComicBook && showControls,
      enter = fadeIn() + slideInVertically { -it },
      exit = fadeOut() + slideOutVertically { -it },
      modifier = Modifier
        .align(Alignment.TopCenter)
        .statusBarsPadding()
        .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
      val pixelStyle = com.example.ui.theme.isPixelStyle
      Surface(
        color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(if (pixelStyle) 26.dp else 22.dp),
        shadowElevation = if (pixelStyle) 3.dp else 6.dp,
        border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          IconButton(
            onClick = { viewModel.closeReader(getCurrentReadingOffset()) },
            modifier = Modifier.testTag("reader_back_button")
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
              text = chapter?.title ?: "",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          // In-Book Full-Text Search
          IconButton(
            onClick = {
              showControls = false
              showSearchSheet = true
            },
            modifier = Modifier.testTag("reader_search_button")
          ) {
            Icon(
              Icons.Default.Search,
              contentDescription = "书内全文搜索",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp)
            )
          }

          // Dialogue Highlighting Quick Pill Toggle (48dp touch target)
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(CircleShape)
              .background(
                if (settings.dialogueHighlightEnabled) settings.dialogueColor.copy(alpha = 0.14f)
                else Color.Transparent
              )
              .then(
                if (settings.dialogueHighlightEnabled) {
                  Modifier.border(1.dp, settings.dialogueColor, CircleShape)
                } else {
                  Modifier
                }
              )
              .semantics { contentDescription = "对话高亮开关" }
              .toggleable(
                value = settings.dialogueHighlightEnabled,
                role = Role.Switch,
                onValueChange = { enabled ->
                  viewModel.updateReaderSettings {
                    it.copy(dialogueHighlightEnabled = enabled)
                  }
                }
              )
              .padding(horizontal = 8.dp, vertical = 6.dp)
              .testTag("toggle_dialogue_button"),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              Icons.Default.FormatColorText,
              contentDescription = null,
              tint = if (settings.dialogueHighlightEnabled) settings.dialogueColor else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp)
            )
          }

          // Favorite Book Toggle
          IconButton(
            onClick = { viewModel.toggleFavorite(book) },
            modifier = Modifier.testTag("reader_favorite_button")
          ) {
            Icon(
              if (book.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
              contentDescription = if (book.isFavorite) "取消收藏" else "收藏书籍",
              tint = if (book.isFavorite) {
                if (pixelStyle) MaterialTheme.colorScheme.error else BrandCoral
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
              modifier = Modifier.size(20.dp)
            )
          }

          // Bookmark Toggle
          IconButton(
            onClick = {
              val current = chapter ?: return@IconButton
              val cleanText = ChapterContentEngine.stripImageMarkers(current.content)
              val approxCharIdx = if (settings.pageTurnMode == PageTurnMode.SCROLL) {
                val metrics = computeScrollMetrics(lazyListState)
                if (metrics.hasItems && cleanText.isNotEmpty()) {
                  (metrics.ratio * (cleanText.length - 1))
                    .toInt()
                    .coerceIn(0, (cleanText.length - 1).coerceAtLeast(0))
                } else 0
              } else {
                lastPagedCharOffset.coerceIn(0, (cleanText.length - 1).coerceAtLeast(0))
              }
              val snippet = cleanText.drop(approxCharIdx).take(60)
                .ifBlank { cleanText.take(60) }
                .ifBlank { "[插图页]" }
              viewModel.toggleCurrentChapterBookmark(snippet, getCurrentReadingOffset())
            },
            modifier = Modifier.testTag("add_bookmark_button")
          ) {
            Icon(
              if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
              contentDescription = if (isCurrentBookmarked) "移除书签" else "添加书签",
              tint = if (isCurrentBookmarked) {
                if (pixelStyle) MaterialTheme.colorScheme.primary else BrandGold
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
              modifier = Modifier.size(20.dp)
            )
          }
        }
      }
    }

    // Bottom Floating Capsule Bar (Apple Books Cool Minimalist)
    AnimatedVisibility(
      visible = !isComicBook && showControls,
      enter = fadeIn() + slideInVertically { it },
      exit = fadeOut() + slideOutVertically { it },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
      val pixelStyle = com.example.ui.theme.isPixelStyle
      Surface(
        color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(if (pixelStyle) 28.dp else 24.dp),
        shadowElevation = if (pixelStyle) 4.dp else 8.dp,
        border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
          if (chapters.isNotEmpty()) {
            val currentIndex = chapter?.chapterIndex ?: 0
            val maxIndex = (chapters.size - 1).coerceAtLeast(1)
            var scrubbingFloat by remember(currentIndex) { mutableStateOf<Float?>(null) }
            val sliderFloat = scrubbingFloat ?: currentIndex.toFloat()
            val displayedIndex = kotlin.math.round(sliderFloat).toInt().coerceIn(0, chapters.size - 1)
            val previewTitle = chapters.getOrNull(displayedIndex)?.title

            if (scrubbingFloat != null && !previewTitle.isNullOrBlank()) {
              Text(
                text = previewTitle,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(bottom = 2.dp)
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Surface(
                color = if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape
              ) {
                Text(
                  text = "${displayedIndex + 1} / ${chapters.size}",
                  fontSize = 11.sp,
                  fontWeight = FontWeight.SemiBold,
                  color = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
              }
              Spacer(modifier = Modifier.width(10.dp))
              AccessibleSlider(
                value = sliderFloat.coerceIn(0f, maxIndex.toFloat()),
                onValueChange = { raw ->
                  scrubbingFloat = raw.coerceIn(0f, (chapters.size - 1).toFloat())
                },
                contentDescription = "章节进度",
                stateDescription = if (!previewTitle.isNullOrBlank()) {
                  "第 ${displayedIndex + 1} 章，共 ${chapters.size} 章，$previewTitle"
                } else {
                  "第 ${displayedIndex + 1} 章，共 ${chapters.size} 章"
                },
                onValueChangeFinished = {
                  val target = scrubbingFloat?.let { kotlin.math.round(it).toInt().coerceIn(0, chapters.size - 1) }
                  scrubbingFloat = null
                  if (target != null && target != currentIndex) {
                    viewModel.jumpToChapter(target, targetOffset = 0, scrollToEnd = false)
                  }
                },
                valueRange = 0f..maxIndex.toFloat(),
                steps = 0,
                modifier = Modifier
                  .weight(1f)
                  .testTag("reader_chapter_scrubber"),
                colors = ReaderControlDefaults.sliderColors()
              )
            }
          }

          Spacer(modifier = Modifier.height(4.dp))

          val hudButtonShape = if (pixelStyle) CircleShape else RoundedCornerShape(14.dp)
          val hudButtonColors = ButtonDefaults.buttonColors(
            containerColor = if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Button(
              onClick = { showTocSheet = true },
              shape = hudButtonShape,
              elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
              colors = hudButtonColors,
              contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
              modifier = Modifier
                .weight(1f)
                .testTag("open_toc_button")
            ) {
              Icon(Icons.Default.FormatListBulleted, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("目录", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }

            Button(
              onClick = {
                showControls = false
                isAutoReading = true
                isAutoReadPaused = false
                showAutoReadMiniBar = true
              },
              shape = hudButtonShape,
              elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
              colors = hudButtonColors,
              contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
              modifier = Modifier
                .weight(1f)
                .testTag("reader_autoread_button")
            ) {
              Icon(Icons.Default.AutoMode, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("自动阅读", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }

            Button(
              onClick = { showSettingsSheet = true },
              shape = hudButtonShape,
              elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
              colors = hudButtonColors,
              contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
              modifier = Modifier
                .weight(1f)
                .testTag("open_reader_settings_button")
            ) {
              Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("排版外观", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
          }
        }
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = if (showControls) 120.dp else 20.dp)
    )
  }

  // --- Reader Customization Bottom Sheet ---
  if (showSettingsSheet) {
    ReaderModalBottomSheet(
      onDismissRequest = { showSettingsSheet = false },
      appleShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
      ReaderSettingsSheetContent(
        settings = settings,
        onUpdateSettings = { transform -> viewModel.updateReaderSettings(transform) },
        onPickWatermarkImage = {
          viewModel.suppressNextBackgroundLock()
          watermarkPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
          )
        },
        onClearWatermarkImage = { viewModel.clearCustomWatermark() },
        onImportFont = {
          viewModel.suppressNextBackgroundLock()
          fontPicker.launch(
            arrayOf("font/*", "application/x-font-ttf", "application/x-font-opentype", "application/octet-stream")
          )
        },
        onDeleteCustomFont = { entry -> viewModel.deleteCustomFont(entry) },
        customWatermarkBitmap = customWatermarkBitmap
      )
    }
  }

  // --- Table of Contents, Bookmarks & Notes Bottom Sheet ---
  if (showTocSheet) {
    ReaderModalBottomSheet(
      onDismissRequest = { showTocSheet = false },
      appleShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
      TocBottomSheetContent(
        chapters = chapters,
        currentChapterIndex = chapter?.chapterIndex ?: 0,
        bookmarks = bookmarks,
        highlights = highlights,
        chineseConversionMode = settings.chineseConversionMode,
        bookTitle = book.title,
        onClose = { showTocSheet = false },
        onSelectChapter = { index ->
          viewModel.jumpToChapter(index, targetOffset = 0, scrollToEnd = false)
          showTocSheet = false
        },
        onSelectBookmark = { bm ->
          viewModel.jumpToChapter(bm.chapterIndex, targetOffset = bm.scrollOffset, scrollToEnd = false)
          showTocSheet = false
        },
        onDeleteBookmark = { bm ->
          viewModel.deleteBookmark(bm)
        },
        onSelectHighlight = { hl ->
          viewModel.jumpToChapter(hl.chapterIndex, targetOffset = hl.startOffset, scrollToEnd = false)
          showTocSheet = false
        },
        onEditHighlight = { hl ->
          showTocSheet = false
          highlightTarget = HighlightEditorTarget(
            paragraphText = hl.selectedText,
            paragraphStartOffset = hl.startOffset,
            chapterIndex = hl.chapterIndex,
            chapterTitle = hl.chapterTitle,
            existing = hl
          )
        },
        onDeleteHighlight = { hl ->
          viewModel.deleteHighlight(hl)
        },
        onExportNotes = { asMarkdown ->
          pendingNotesExportMarkdown = asMarkdown
          val safeTitle = book.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(24)
          val ext = if (asMarkdown) "md" else "txt"
          viewModel.suppressNextBackgroundLock()
          notesExportLauncher.launch("${safeTitle}_书摘笔记.$ext")
        }
      )
    }
  }

  // --- In-Book Full-Text Search Sheet ---
  if (showSearchSheet) {
    ReaderModalBottomSheet(
      onDismissRequest = { showSearchSheet = false },
      appleShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
      ReaderSearchSheetContent(
        bookTitle = book.title,
        onSearch = { query -> viewModel.searchInActiveBook(query) },
        onSelectHit = { hit ->
          viewModel.jumpToChapter(hit.chapterIndex, targetOffset = hit.charOffset, scrollToEnd = false)
          showSearchSheet = false
        },
        onClose = { showSearchSheet = false }
      )
    }
  }

  // --- Long-Press Sentence Picker Highlight & Note Sheet ---
  highlightTarget?.let { target ->
    ReaderModalBottomSheet(
      onDismissRequest = { highlightTarget = null },
      appleShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
      HighlightActionSheetContent(
        paragraphText = target.paragraphText,
        paragraphStartOffset = target.paragraphStartOffset,
        existingHighlight = target.existing,
        onSave = { startOff, endOff, selectedText, colorHex, note, existingId ->
          viewModel.saveHighlight(
            chapterIndex = target.chapterIndex,
            chapterTitle = target.chapterTitle,
            startOffset = startOff,
            endOffset = endOff,
            selectedText = selectedText,
            note = note,
            colorHex = colorHex,
            existingId = existingId
          )
          highlightTarget = null
        },
        onDelete = { hl ->
          viewModel.deleteHighlight(hl)
          highlightTarget = null
        },
        onCopied = {
          scope.launch { snackbarHostState.showSnackbar("已复制选中句子") }
        },
        onDismiss = { highlightTarget = null }
      )
    }
  }
}

/**
 * Absorbs residual vertical scroll/fling inside bottom-sheet lists so scrolling to the top
 * of a list never accidentally drags down or dismisses the parent ModalBottomSheet.
 */
@Composable
private fun rememberSheetScrollGuard(): NestedScrollConnection = remember {
  object : NestedScrollConnection {
    override fun onPostScroll(
      consumed: Offset,
      available: Offset,
      source: NestedScrollSource
    ): Offset {
      return if (source == NestedScrollSource.UserInput) Offset(0f, available.y) else Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
      return Velocity(0f, available.y)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderSettingsSheetContent(
  settings: ReaderSettings,
  onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
  onPickWatermarkImage: () -> Unit,
  onClearWatermarkImage: () -> Unit,
  onImportFont: () -> Unit,
  onDeleteCustomFont: (CustomFontEntry) -> Unit,
  customWatermarkBitmap: ImageBitmap? = null
) {
  val accent = MaterialTheme.colorScheme.primary
  val onAccent = MaterialTheme.colorScheme.onPrimary
  val hairline = MaterialTheme.colorScheme.outlineVariant
  val dialogueColors = listOf(
    "#D97706" to "琥珀金",
    "#059669" to "翡翠竹",
    "#2563EB" to "黛蓝墨",
    "#E11D48" to "珊瑚朱",
    "#7C3AED" to "紫玉毫"
  )

  // Default to Tab 0 ("排版") so typography & paragraph indent are immediately accessible
  var selectedTab by remember { mutableIntStateOf(0) }
  var newSpeakerName by remember { mutableStateOf("") }
  var newSpeakerColorHex by remember { mutableStateOf("#059669") }
  val tabs = listOf("排版", "外观", "翻页", "对话")

  val switchColors = ReaderControlDefaults.switchColors(
    appleUncheckedBorderColor = MaterialTheme.colorScheme.outline
  )

  val sheetScrollGuard = rememberSheetScrollGuard()

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .fillMaxHeight(0.68f)
      .padding(horizontal = 20.dp)
      .navigationBarsPadding()
      .testTag("reader_settings_sheet_container")
  ) {
    Text(
      text = "阅读设置",
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier
        .padding(bottom = 12.dp)
        .semanticHeading()
    )

    // Unified fully-rounded capsule tab bar with smooth gliding indicator
    PillSegmentedTabBar(
      tabs = tabs,
      selectedIndex = selectedTab,
      onSelect = { selectedTab = it },
      testTagPrefix = "reader_settings_tab",
      modifier = Modifier.padding(bottom = 14.dp)
    )

    // Synchronized directional slide + fade transition inside a unified consistent height
    AnimatedContent(
      targetState = selectedTab,
      transitionSpec = {
        val forward = targetState > initialState
        val enter = slideInHorizontally(animationSpec = tween(220)) { w -> if (forward) w / 5 else -w / 5 } +
          fadeIn(animationSpec = tween(200))
        val exit = slideOutHorizontally(animationSpec = tween(180)) { w -> if (forward) -w / 5 else w / 5 } +
          fadeOut(animationSpec = tween(160))
        enter togetherWith exit
      },
      label = "reader_settings_tab_transition",
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
    ) { activeTab ->
      Column(
        modifier = Modifier
          .fillMaxSize()
          .nestedScroll(sheetScrollGuard)
          .verticalScroll(rememberScrollState())
      ) {
        when (activeTab) {
        // ==================== TAB 0: 排版 ====================
        0 -> {
          // Live Typography Preview Card
          val previewAnnotated = remember(
            settings.effectiveIndentChars,
            settings.dialogueHighlightEnabled,
            settings.dialogueColorHex,
            settings.chineseConversionMode
          ) {
            val sampleRaw = ChineseScriptConverter.convert(
              "晚风拂过书页，“字重、字号与首行缩进会在这里实时生效。”",
              settings.chineseConversionMode
            )
            val indentedSample = ChapterContentEngine.formatParagraphIndentation(
              rawText = sampleRaw,
              indentChars = settings.effectiveIndentChars
            )
            DialogueEngine.renderText(
              text = indentedSample,
              dialogueEnabled = settings.dialogueHighlightEnabled,
              primaryDialogueColor = settings.dialogueColor,
              cycleSpeakerColors = false
            )
          }
          Surface(
            color = settings.theme.backgroundColor,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.5.dp, hairline),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 16.dp)
              .testTag("typography_live_preview")
          ) {
            val previewMarginDp = (settings.marginHorizontalDp * 0.65f).coerceIn(6f, 48f).dp
            val previewFontSize = settings.fontSizeSp.coerceAtMost(56f)
            val previewLineFactor = settings.lineHeightFactor.coerceAtMost(3.5f)
            val previewLetterSpacing = settings.letterSpacingSp.coerceAtMost(8f)
            Column(modifier = Modifier.padding(horizontal = previewMarginDp, vertical = 12.dp)) {
              val indentSummary = if (settings.effectiveIndentChars > 0) "缩进${settings.effectiveIndentChars}字" else "无缩进"
              Text(
                text = "实时预览 · ${settings.fontSizeSp.toInt()}sp · ${settings.fontWeightLabel} · ${String.format(Locale.getDefault(), "%.1f", settings.lineHeightFactor)}x · $indentSummary",
                fontSize = 10.sp,
                letterSpacing = 0.2.sp,
                color = settings.theme.mutedTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp)
              )
              val previewBodyFontFamily = rememberResolvedFontFamily(
                fontId = settings.selectedFontId,
                customFonts = settings.customFonts,
                weight = settings.fontWeightValue
              )
              WavyDialogueText(
                text = previewAnnotated,
                style = TextStyle(
                  fontSize = previewFontSize.sp,
                  fontWeight = settings.bodyFontWeight,
                  lineHeight = (previewFontSize * previewLineFactor).sp,
                  letterSpacing = previewLetterSpacing.sp,
                  fontFamily = previewBodyFontFamily,
                  color = settings.theme.textColor
                ),
                isDarkTheme = settings.theme.isDark,
                modifier = Modifier.fillMaxWidth()
              )
            }
          }

          // Font Selection Row
          Text(
            text = "字体",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(8.dp))
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
          ) {
            item(key = SYSTEM_FONT_ID) {
              val selected = settings.selectedFontId == SYSTEM_FONT_ID
              FilterChip(
                selected = selected,
                onClick = { onUpdateSettings { it.copy(selectedFontId = SYSTEM_FONT_ID) } },
                label = { Text("系统自带", fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
                shape = ReaderControlDefaults.filterChipShape(appleShape = CircleShape),
                border = ReaderControlDefaults.filterChipBorder(
                  enabled = true,
                  selected = selected,
                  appleBorder = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = hairline,
                    selectedBorderColor = Color.Transparent,
                    borderWidth = 0.5.dp
                  )
                ),
                colors = ReaderControlDefaults.filterChipColors(
                  appleContainerColor = MaterialTheme.colorScheme.surface,
                  appleLabelColor = MaterialTheme.colorScheme.onSurface,
                  appleSelectedContainerColor = accent,
                  appleSelectedLabelColor = onAccent
                ),
                modifier = Modifier.testTag("font_chip_system")
              )
            }

            items(settings.customFonts, key = { it.id }) { fontEntry ->
              val entryFamily = rememberResolvedFontEntry(fontEntry)
              val selected = settings.selectedFontId == fontEntry.id
              Row(verticalAlignment = Alignment.CenterVertically) {
                InputChip(
                  selected = selected,
                  onClick = { onUpdateSettings { it.copy(selectedFontId = fontEntry.id) } },
                  shape = ReaderControlDefaults.inputChipShape(appleShape = CircleShape),
                  border = ReaderControlDefaults.inputChipBorder(
                    enabled = true,
                    selected = selected
                  ),
                  label = {
                    Text(
                      text = fontEntry.displayName,
                      fontSize = 12.sp,
                      fontFamily = entryFamily,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  },
                  colors = ReaderControlDefaults.inputChipColors(
                    appleContainerColor = MaterialTheme.colorScheme.surface,
                    appleLabelColor = MaterialTheme.colorScheme.onSurface,
                    appleSelectedContainerColor = accent,
                    appleSelectedLabelColor = onAccent
                  )
                )
                IconButton(
                  onClick = { onDeleteCustomFont(fontEntry) },
                  modifier = Modifier.testTag("delete_custom_font_${fontEntry.id}")
                ) {
                  Icon(
                    Icons.Default.Close,
                    contentDescription = "删除字体 ${fontEntry.displayName}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                  )
                }
              }
            }

            item(key = "import_font_action") {
              OutlinedButton(
                onClick = onImportFont,
                shape = CircleShape,
                border = BorderStroke(0.5.dp, hairline),
                modifier = Modifier.testTag("import_font_button")
              ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("导入字体", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
              }
            }
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "支持导入本地 .ttf / .otf / .ttc 字体，导入后与系统字体并列切换",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )

          Spacer(modifier = Modifier.height(14.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(14.dp))

          Text(
            text = "数值调节 · 点击右侧上限可自定义最大值，点击当前值可输入",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
          )

          EditableRangeSlider(
            label = "字号大小",
            value = settings.fontSizeSp,
            minValue = 12f,
            currentMax = settings.effectiveSliderMax("font_size", defaultMax = 30f, minAllowed = 16f, hardMax = 120f),
            defaultMax = 30f,
            hardMax = 120f,
            stepIncrement = 1f,
            unitSuffix = " sp",
            isDecimal = false,
            accentColor = accent,
            testTagPrefix = "font_size",
            onValueChange = { onUpdateSettings { s -> s.copy(fontSizeSp = it) } },
            onMaxChange = { newMax ->
              onUpdateSettings { s -> s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("font_size" to newMax)) }
            }
          )

          Spacer(modifier = Modifier.height(6.dp))

          EditableRangeSlider(
            label = "字体粗细",
            value = settings.fontWeightValue.toFloat(),
            minValue = 100f,
            currentMax = settings.effectiveSliderMax("font_weight", defaultMax = 700f, minAllowed = 300f, hardMax = 1000f),
            defaultMax = 700f,
            hardMax = 1000f,
            stepIncrement = 50f,
            unitSuffix = "",
            isDecimal = false,
            accentColor = accent,
            valueFormatter = { v -> ReaderSettings.formatFontWeightLabel(v.toInt()) },
            testTagPrefix = "font_weight",
            onValueChange = { onUpdateSettings { s -> s.copy(fontWeightValue = it.toInt().coerceIn(100, 1000)) } },
            onMaxChange = { newMax ->
              onUpdateSettings { s -> s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("font_weight" to newMax)) }
            }
          )

          Spacer(modifier = Modifier.height(6.dp))

          EditableRangeSlider(
            label = "行高间距",
            value = settings.lineHeightFactor,
            minValue = 1.2f,
            currentMax = settings.effectiveSliderMax("line_height", defaultMax = 2.5f, minAllowed = 1.5f, hardMax = 6.0f),
            defaultMax = 2.5f,
            hardMax = 6.0f,
            stepIncrement = 0.1f,
            unitSuffix = "x",
            isDecimal = true,
            accentColor = accent,
            testTagPrefix = "line_height",
            onValueChange = { onUpdateSettings { s -> s.copy(lineHeightFactor = it) } },
            onMaxChange = { newMax ->
              onUpdateSettings { s -> s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("line_height" to newMax)) }
            }
          )

          Spacer(modifier = Modifier.height(6.dp))

          EditableRangeSlider(
            label = "字距",
            value = settings.letterSpacingSp,
            minValue = 0f,
            currentMax = settings.effectiveSliderMax("letter_spacing", defaultMax = 2.0f, minAllowed = 0.5f, hardMax = 20.0f),
            defaultMax = 2.0f,
            hardMax = 20.0f,
            stepIncrement = 0.1f,
            unitSuffix = " sp",
            isDecimal = true,
            accentColor = accent,
            testTagPrefix = "letter_spacing",
            onValueChange = { onUpdateSettings { s -> s.copy(letterSpacingSp = it) } },
            onMaxChange = { newMax ->
              onUpdateSettings { s -> s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("letter_spacing" to newMax)) }
            }
          )

          Spacer(modifier = Modifier.height(6.dp))

          EditableRangeSlider(
            label = "页面边距",
            value = settings.marginHorizontalDp,
            minValue = 8f,
            currentMax = settings.effectiveSliderMax("margin_horizontal", defaultMax = 36f, minAllowed = 16f, hardMax = 120f),
            defaultMax = 36f,
            hardMax = 120f,
            stepIncrement = 2f,
            unitSuffix = " dp",
            isDecimal = false,
            accentColor = accent,
            testTagPrefix = "page_margin",
            onValueChange = { onUpdateSettings { s -> s.copy(marginHorizontalDp = it) } },
            onMaxChange = { newMax ->
              onUpdateSettings { s -> s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("margin_horizontal" to newMax)) }
            }
          )

          Spacer(modifier = Modifier.height(6.dp))

          EditableRangeSlider(
            label = "段落间距",
            value = settings.paragraphSpacingDp,
            minValue = 0f,
            currentMax = settings.effectiveSliderMax("paragraph_spacing", defaultMax = 28f, minAllowed = 12f, hardMax = 48f),
            defaultMax = 28f,
            hardMax = 48f,
            stepIncrement = 2f,
            unitSuffix = " dp",
            isDecimal = false,
            accentColor = accent,
            testTagPrefix = "paragraph_spacing",
            onValueChange = { onUpdateSettings { s -> s.copy(paragraphSpacingDp = it.coerceIn(0f, 48f)) } },
            onMaxChange = { newMax ->
              onUpdateSettings { s -> s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("paragraph_spacing" to newMax)) }
            }
          )

          Spacer(modifier = Modifier.height(14.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(14.dp))

          // Paragraph First-Line Indentation (at bottom of Typography tab)
          Text(
            text = "段落首行缩进",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(6.dp))

          AccessibleSwitchRow(
            title = "开启首行缩进",
            subtitle = if (settings.effectiveIndentChars > 0) {
              "每段首行缩进 ${settings.effectiveIndentChars} 个字符（默认 2 字符）"
            } else {
              "已关闭首行缩进，段落顶格对齐"
            },
            checked = settings.effectiveIndentChars > 0,
            onCheckedChange = { isChecked ->
              onUpdateSettings { s ->
                if (isChecked) {
                  s.copy(
                    paragraphIndentEnabled = true,
                    paragraphIndentChars = if (s.paragraphIndentChars <= 0) 2 else s.paragraphIndentChars
                  )
                } else {
                  s.copy(paragraphIndentEnabled = false)
                }
              }
            },
            colors = switchColors,
            switchTestTag = "paragraph_indent_switch"
          )

          Spacer(modifier = Modifier.height(6.dp))

          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            val indentPresets = listOf(0 to "不缩进", 2 to "2 字符", 3 to "3 字符", 4 to "4 字符")
            indentPresets.forEach { (chars, label) ->
              val selected = settings.effectiveIndentChars == chars
              FilterChip(
                selected = selected,
                onClick = {
                  onUpdateSettings { s ->
                    if (chars == 0) {
                      s.copy(paragraphIndentEnabled = false)
                    } else {
                      s.copy(paragraphIndentEnabled = true, paragraphIndentChars = chars)
                    }
                  }
                },
                label = { Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
                shape = ReaderControlDefaults.filterChipShape(appleShape = CircleShape),
                border = ReaderControlDefaults.filterChipBorder(
                  enabled = true,
                  selected = selected,
                  appleBorder = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = hairline,
                    selectedBorderColor = Color.Transparent,
                    borderWidth = 0.5.dp
                  )
                ),
                colors = ReaderControlDefaults.filterChipColors(
                  appleContainerColor = MaterialTheme.colorScheme.surface,
                  appleLabelColor = MaterialTheme.colorScheme.onSurface,
                  appleSelectedContainerColor = accent,
                  appleSelectedLabelColor = onAccent
                ),
                modifier = Modifier.testTag("paragraph_indent_preset_$chars")
              )
            }
          }

          Spacer(modifier = Modifier.height(6.dp))

          EditableRangeSlider(
            label = "缩进字符数",
            value = settings.effectiveIndentChars.toFloat(),
            minValue = 0f,
            currentMax = settings.effectiveSliderMax("paragraph_indent", defaultMax = 4f, minAllowed = 2f, hardMax = 12f),
            defaultMax = 4f,
            hardMax = 12f,
            stepIncrement = 1f,
            unitSuffix = " 字符",
            isDecimal = false,
            accentColor = accent,
            valueFormatter = { v ->
              val count = v.toInt()
              if (count <= 0) "不缩进" else "$count 字符"
            },
            testTagPrefix = "paragraph_indent",
            onValueChange = { raw ->
              val chars = raw.toInt().coerceIn(0, 12)
              onUpdateSettings { s ->
                if (chars == 0) {
                  s.copy(paragraphIndentEnabled = false, paragraphIndentChars = 0)
                } else {
                  s.copy(paragraphIndentEnabled = true, paragraphIndentChars = chars)
                }
              }
            },
            onMaxChange = { newMax ->
              onUpdateSettings { s -> s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("paragraph_indent" to newMax)) }
            }
          )

          Spacer(modifier = Modifier.height(14.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(14.dp))

          // Traditional <-> Simplified Chinese Conversion
          Text(
            text = "繁简转换（离线实时渲染，不修改原书文件）",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(8.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            ChineseConversionMode.entries.forEach { mode ->
              val selected = settings.chineseConversionMode == mode
              FilterChip(
                selected = selected,
                onClick = { onUpdateSettings { s -> s.copy(chineseConversionMode = mode) } },
                label = {
                  Text(
                    mode.label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                  )
                },
                shape = ReaderControlDefaults.filterChipShape(appleShape = CircleShape),
                border = ReaderControlDefaults.filterChipBorder(
                  enabled = true,
                  selected = selected,
                  appleBorder = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = hairline,
                    selectedBorderColor = Color.Transparent,
                    borderWidth = 0.5.dp
                  )
                ),
                colors = ReaderControlDefaults.filterChipColors(
                  appleContainerColor = MaterialTheme.colorScheme.surface,
                  appleLabelColor = MaterialTheme.colorScheme.onSurface,
                  appleSelectedContainerColor = accent,
                  appleSelectedLabelColor = onAccent
                ),
                modifier = Modifier.testTag("chinese_conv_${mode.name.lowercase()}")
              )
            }
          }
        }

        // ==================== TAB 1: 外观 ====================
        1 -> {
          // Live Paper & Watermark Atmosphere Preview Card for balanced visual rhythm
          Surface(
            color = settings.theme.backgroundColor,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(0.5.dp, hairline),
            modifier = Modifier
              .fillMaxWidth()
              .height(112.dp)
              .padding(bottom = 14.dp)
          ) {
            Box(modifier = Modifier.fillMaxSize()) {
              if (settings.theme == ReaderTheme.WATERMARK) {
                PageWatermarkLayer(
                  bitmap = customWatermarkBitmap,
                  alpha = settings.watermarkAlpha
                )
              }
              Column(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween
              ) {
                Text(
                  text = "纸张预览 · ${settings.theme.label}",
                  fontSize = 10.sp,
                  letterSpacing = 0.2.sp,
                  color = settings.theme.mutedTextColor
                )
                val paperPreviewFontFamily = rememberResolvedFontFamily(
                  fontId = settings.selectedFontId,
                  customFonts = settings.customFonts,
                  weight = settings.fontWeightValue
                )
                WavyDialogueText(
                  text = androidx.compose.ui.text.AnnotatedString("静夜清光映素纸，一卷好书伴灯眠。"),
                  style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = settings.bodyFontWeight,
                    fontFamily = paperPreviewFontFamily,
                    color = settings.theme.textColor
                  ),
                  isDarkTheme = settings.theme.isDark
                )
              }
            }
          }

          Text(
            text = "阅读纸张",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(10.dp))

          // Apple Books style mini paper preview cards
          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .selectableGroup()
          ) {
            ReaderTheme.entries.forEach { theme ->
              val selected = settings.theme == theme
              AccessibleSelectableCard(
                selected = selected,
                onClick = { onUpdateSettings { it.copy(theme = theme) } },
                mode = SelectableCardMode.SINGLE_RADIO,
                shape = RoundedCornerShape(14.dp),
                containerColor = theme.backgroundColor,
                borderColor = if (selected) accent else hairline,
                selectedBorderWidth = 2.dp,
                unselectedBorderWidth = 0.5.dp,
                testTag = "reader_theme_${theme.name.lowercase()}",
                modifier = Modifier.defaultMinSize(minWidth = 86.dp, minHeight = 92.dp)
              ) {
                Column(
                  modifier = Modifier.padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                  horizontalAlignment = Alignment.CenterHorizontally
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                  ) {
                    Text(
                      text = "Aa",
                      fontFamily = FontFamily.Serif,
                      fontSize = 24.sp,
                      fontWeight = FontWeight.SemiBold,
                      color = theme.textColor
                    )
                    if (selected) {
                      Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                      )
                    }
                  }
                  Text(
                    text = theme.label,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = theme.textColor.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }

          if (settings.theme == ReaderTheme.WATERMARK) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(0.5.dp, hairline),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(modifier = Modifier.padding(14.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Button(
                    onClick = onPickWatermarkImage,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                      containerColor = accent,
                      contentColor = onAccent
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("pick_watermark_image_button")
                  ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      if (settings.customWatermarkPath != null) "更换水印图片" else "从相册选择水印图",
                      fontSize = 12.sp
                    )
                  }

                  if (settings.customWatermarkPath != null) {
                    OutlinedButton(
                      onClick = onClearWatermarkImage,
                      shape = RoundedCornerShape(12.dp),
                      border = BorderStroke(0.5.dp, hairline),
                      modifier = Modifier.testTag("clear_watermark_image_button")
                    ) {
                      Text("清除", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                  }
                }

                Spacer(modifier = Modifier.height(10.dp))
                EditableRangeSlider(
                  label = "水印透明度",
                  value = (settings.watermarkAlpha * 100f),
                  minValue = 4f,
                  currentMax = settings.effectiveSliderMax("watermark_alpha", defaultMax = 40f, minAllowed = 10f, hardMax = 100f),
                  defaultMax = 40f,
                  hardMax = 100f,
                  stepIncrement = 1f,
                  unitSuffix = "%",
                  isDecimal = false,
                  accentColor = accent,
                  testTagPrefix = "watermark_alpha",
                  onValueChange = { pct -> onUpdateSettings { it.copy(watermarkAlpha = (pct / 100f).coerceIn(0.02f, 1.0f)) } },
                  onMaxChange = { newMax ->
                    onUpdateSettings { it.copy(sliderMaxOverrides = it.sliderMaxOverrides + ("watermark_alpha" to newMax)) }
                  }
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(14.dp))

          // Independent Reader Brightness Control
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(
                Icons.Default.Brightness6,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
              )
              Column {
                Text("阅读亮度", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                  text = if (settings.useSystemBrightness) "当前跟随系统亮度" else "阅读页独立亮度 ${(settings.readerBrightness * 100).toInt()}%",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
            AccessibleSwitchRow(
              title = "跟随系统",
              checked = settings.useSystemBrightness,
              onCheckedChange = { follow ->
                onUpdateSettings { it.copy(useSystemBrightness = follow) }
              },
              compact = true,
              colors = switchColors,
              switchTestTag = "brightness_system_switch"
            )
          }

          val clampedBrightness = settings.readerBrightness.coerceIn(0.05f, 1.0f)
          AccessibleSlider(
            value = clampedBrightness,
            onValueChange = { level ->
              onUpdateSettings {
                it.copy(
                  useSystemBrightness = false,
                  readerBrightness = level.coerceIn(0.05f, 1.0f)
                )
              }
            },
            contentDescription = "阅读亮度",
            stateDescription = if (settings.useSystemBrightness) {
              "跟随系统亮度"
            } else {
              "${(clampedBrightness * 100).toInt()}%"
            },
            valueRange = 0.05f..1.0f,
            colors = SliderDefaults.colors(
              thumbColor = accent,
              activeTrackColor = accent,
              inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("reader_brightness_slider")
          )

          Spacer(modifier = Modifier.height(10.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(14.dp))

          // Keep Screen On Timeout
          Text(
            text = "阅读防息屏",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(8.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            val keepOptions = listOf(0 to "跟随系统", 5 to "5 分钟", 10 to "10 分钟", -1 to "始终常亮")
            keepOptions.forEach { (mins, label) ->
              val selected = settings.keepScreenOnMinutes == mins
              FilterChip(
                selected = selected,
                onClick = { onUpdateSettings { it.copy(keepScreenOnMinutes = mins) } },
                label = {
                  Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                },
                shape = ReaderControlDefaults.filterChipShape(appleShape = CircleShape),
                border = ReaderControlDefaults.filterChipBorder(
                  enabled = true,
                  selected = selected,
                  appleBorder = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = hairline,
                    selectedBorderColor = Color.Transparent,
                    borderWidth = 0.5.dp
                  )
                ),
                colors = ReaderControlDefaults.filterChipColors(
                  appleContainerColor = MaterialTheme.colorScheme.surface,
                  appleLabelColor = MaterialTheme.colorScheme.onSurface,
                  appleSelectedContainerColor = accent,
                  appleSelectedLabelColor = onAccent
                ),
                modifier = Modifier.testTag("keep_screen_on_$mins")
              )
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(10.dp))

          // Full-screen Immersive Toggle
          AccessibleSwitchRow(
            title = "全屏沉浸模式",
            subtitle = "阅读时隐藏顶部系统状态栏，轻触屏幕中央呼出菜单时恢复",
            checked = settings.fullScreenImmersive,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(fullScreenImmersive = enabled) }
            },
            colors = switchColors,
            switchTestTag = "fullscreen_immersive_switch"
          )

          Spacer(modifier = Modifier.height(6.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(10.dp))

          // Bottom Persistent Status Bar Master + 4 Individual Toggles
          AccessibleSwitchRow(
            title = "底部常驻信息栏",
            subtitle = "全屏阅读时在页脚展示时间、电量、页码与全书进度",
            checked = settings.showBottomStatusBar,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(showBottomStatusBar = enabled) }
            },
            colors = switchColors,
            switchTestTag = "bottom_status_bar_switch"
          )

          if (settings.showBottomStatusBar) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              val statusOptions = listOf(
                Triple("时间", settings.showStatusBarTime, "status_bar_opt_time") to { s: ReaderSettings -> s.copy(showStatusBarTime = !s.showStatusBarTime) },
                Triple("电量", settings.showStatusBarBattery, "status_bar_opt_battery") to { s: ReaderSettings -> s.copy(showStatusBarBattery = !s.showStatusBarBattery) },
                Triple("本章页码", settings.showStatusBarPage, "status_bar_opt_page") to { s: ReaderSettings -> s.copy(showStatusBarPage = !s.showStatusBarPage) },
                Triple("全书进度", settings.showStatusBarProgress, "status_bar_opt_progress") to { s: ReaderSettings -> s.copy(showStatusBarProgress = !s.showStatusBarProgress) }
              )
              statusOptions.forEach { (meta, toggleTransform) ->
                val (label, checked, tag) = meta
                FilterChip(
                  selected = checked,
                  onClick = { onUpdateSettings(toggleTransform) },
                  label = { Text(label, fontSize = 12.sp, fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal) },
                  shape = ReaderControlDefaults.filterChipShape(appleShape = CircleShape),
                  border = ReaderControlDefaults.filterChipBorder(
                    enabled = true,
                    selected = checked,
                    appleBorder = FilterChipDefaults.filterChipBorder(
                      enabled = true,
                      selected = checked,
                      borderColor = hairline,
                      selectedBorderColor = Color.Transparent,
                      borderWidth = 0.5.dp
                    )
                  ),
                  colors = ReaderControlDefaults.filterChipColors(
                    appleContainerColor = MaterialTheme.colorScheme.surface,
                    appleLabelColor = MaterialTheme.colorScheme.onSurface,
                    appleSelectedContainerColor = accent,
                    appleSelectedLabelColor = onAccent
                  ),
                  modifier = Modifier.testTag(tag)
                )
              }
            }
          }
        }

        // ==================== TAB 2: 翻页 ====================
        2 -> {
          Text(
            text = "翻页动画",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(10.dp))

          // Crisp 2-column grid of page turn modes
          val modeRows = PageTurnMode.entries.chunked(2)
          Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .selectableGroup()
              .testTag("page_turn_mode_row")
          ) {
            modeRows.forEach { rowModes ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                rowModes.forEach { mode ->
                  val selected = settings.pageTurnMode == mode
                  AccessibleSelectableCard(
                    selected = selected,
                    onClick = { onUpdateSettings { it.copy(pageTurnMode = mode) } },
                    mode = SelectableCardMode.SINGLE_RADIO,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface,
                    borderColor = if (selected) accent else hairline,
                    selectedBorderWidth = 1.5.dp,
                    unselectedBorderWidth = 0.5.dp,
                    testTag = "page_turn_mode_${mode.name.lowercase()}",
                    modifier = Modifier.weight(1f)
                  ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                      ) {
                        Text(
                          text = mode.label,
                          style = MaterialTheme.typography.bodyMedium,
                          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                          color = MaterialTheme.colorScheme.onSurface
                        )
                        if (selected) {
                          Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(15.dp)
                          )
                        }
                      }
                      Spacer(modifier = Modifier.height(3.dp))
                      Text(
                        text = mode.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                      )
                    }
                  }
                }
                if (rowModes.size == 1) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(14.dp))

          Text(
            text = "翻页交互",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(6.dp))

          AccessibleSwitchRow(
            title = "音量键翻页",
            subtitle = "音量加向上前翻，音量减向后翻页",
            checked = settings.volumeKeyPagingEnabled,
            onCheckedChange = { isChecked ->
              onUpdateSettings { it.copy(volumeKeyPagingEnabled = isChecked) }
            },
            colors = switchColors
          )

          AccessibleSwitchRow(
            title = "点击屏幕两侧翻页",
            subtitle = settings.tapZonePreset.description,
            checked = settings.tapToTurnPageEnabled,
            onCheckedChange = { isChecked ->
              onUpdateSettings { it.copy(tapToTurnPageEnabled = isChecked) }
            },
            colors = switchColors
          )

          if (settings.tapToTurnPageEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = "单手点击热区预设",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(
              verticalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
            ) {
              TapZonePreset.entries.forEach { preset ->
                val selected = settings.tapZonePreset == preset
                AccessibleSelectableCard(
                  selected = selected,
                  onClick = { onUpdateSettings { it.copy(tapZonePreset = preset) } },
                  mode = SelectableCardMode.SINGLE_RADIO,
                  shape = RoundedCornerShape(14.dp),
                  containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                  borderColor = if (selected) accent else hairline,
                  selectedBorderWidth = 1.5.dp,
                  unselectedBorderWidth = 0.5.dp,
                  testTag = "tap_zone_preset_${preset.name.lowercase()}",
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = preset.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                      )
                      Spacer(modifier = Modifier.height(2.dp))
                      Text(
                        text = preset.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                      )
                    }
                    if (selected) {
                      Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // ==================== TAB 3: 对话 ====================
        else -> {
          AccessibleSwitchRow(
            title = "角色对话彩笔波浪高亮",
            subtitle = "柔和水彩笔波浪涂色 · 支持引号与 「」『』 括号",
            checked = settings.dialogueHighlightEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(dialogueHighlightEnabled = enabled) }
            },
            titleFontWeight = FontWeight.SemiBold,
            contentPadding = PaddingValues(0.dp),
            colors = switchColors
          )

          if (settings.dialogueHighlightEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 0.5.dp, color = hairline)
            Spacer(modifier = Modifier.height(10.dp))

            AccessibleSwitchRow(
              title = "多角色自动轮换配色",
              subtitle = "按对话顺序轮换颜色，便于区分说话人",
              checked = settings.cycleSpeakerColors,
              onCheckedChange = { cycle ->
                onUpdateSettings { it.copy(cycleSpeakerColors = cycle) }
              },
              contentPadding = PaddingValues(0.dp),
              colors = switchColors,
              switchTestTag = "cycle_speaker_colors_switch"
            )

            Spacer(modifier = Modifier.height(12.dp))
            Text(
              if (settings.cycleSpeakerColors) "默认单色备选" else "统一对话色彩",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            val dialogueColorOptions = remember(dialogueColors) {
              dialogueColors.map { (hex, label) ->
                ColorSwatchOption(
                  value = hex,
                  label = label,
                  color = Color(android.graphics.Color.parseColor(hex))
                )
              }
            }
            AccessibleColorSwatchRow(
              options = dialogueColorOptions,
              selectedValue = settings.dialogueColorHex,
              onSelect = { hex -> onUpdateSettings { it.copy(dialogueColorHex = hex) } },
              swatchSize = 34.dp,
              spacing = 12.dp,
              checkmarkSize = 16.dp,
              modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(thickness = 0.5.dp, color = hairline)
            Spacer(modifier = Modifier.height(12.dp))

            Text("指定角色专属配色（可选）", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))

            if (settings.speakerColorRules.isNotEmpty()) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                settings.speakerColorRules.forEach { (speaker, hex) ->
                  val ruleColor = ReaderSettings.parseColorSafe(hex)
                  InputChip(
                    selected = false,
                    onClick = {
                      onUpdateSettings { s ->
                        s.copy(speakerColorRules = s.speakerColorRules - speaker)
                      }
                    },
                    shape = ReaderControlDefaults.inputChipShape(appleShape = CircleShape),
                    border = ReaderControlDefaults.inputChipBorder(
                      enabled = true,
                      selected = false
                    ),
                    colors = ReaderControlDefaults.inputChipColors(
                      appleContainerColor = Color.Transparent,
                      appleLabelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    label = { Text(speaker, fontSize = 11.sp) },
                    leadingIcon = {
                      Box(
                        modifier = Modifier
                          .size(10.dp)
                          .clip(CircleShape)
                          .background(ruleColor)
                      )
                    },
                    trailingIcon = {
                      Icon(Icons.Default.Close, contentDescription = "移除角色规则", modifier = Modifier.size(14.dp))
                    }
                  )
                }
              }
              Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedTextField(
                value = newSpeakerName,
                onValueChange = { newSpeakerName = it },
                label = { Text("角色名称") },
                placeholder = { Text("例如：狐狸、小王子", fontSize = 12.sp) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .weight(1f)
                  .testTag("speaker_rule_input")
              )
              Button(
                onClick = {
                  val trimmed = newSpeakerName.trim()
                  if (trimmed.isNotEmpty()) {
                    onUpdateSettings { s ->
                      s.copy(speakerColorRules = s.speakerColorRules + (trimmed to newSpeakerColorHex))
                    }
                    newSpeakerName = ""
                  }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = accent,
                  contentColor = onAccent
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                modifier = Modifier.testTag("add_speaker_rule_button")
              ) {
                Icon(Icons.Default.Add, contentDescription = "添加角色", modifier = Modifier.size(16.dp))
                Text("添加", fontSize = 12.sp)
              }
            }

            Spacer(modifier = Modifier.height(8.dp))
            AccessibleColorSwatchRow(
              options = dialogueColorOptions,
              selectedValue = newSpeakerColorHex,
              onSelect = { hex -> newSpeakerColorHex = hex },
              swatchSize = 26.dp,
              spacing = 10.dp,
              checkmarkSize = 14.dp
            )
          }
        }
      }

        Spacer(modifier = Modifier.height(24.dp))
      }
    }
  }
}

private const val MAX_WATERMARK_SOURCE_PIXELS = 100_000_000L

internal fun decodeWatermarkBitmapSafely(
  filePath: String,
  maxDimPx: Int = 1280
): ImageBitmap? {
  return try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(filePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val totalPixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
    if (totalPixels > MAX_WATERMARK_SOURCE_PIXELS) return null

    val safeMaxDim = maxDimPx.coerceAtLeast(64)
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > safeMaxDim ||
      bounds.outHeight / sampleSize > safeMaxDim
    ) {
      sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    try {
      BitmapFactory.decodeFile(filePath, decodeOpts)?.asImageBitmap()
    } catch (_: OutOfMemoryError) {
      val retryOpts = BitmapFactory.Options().apply {
        inSampleSize = (sampleSize * 2).coerceAtLeast(2)
      }
      BitmapFactory.decodeFile(filePath, retryOpts)?.asImageBitmap()
    }
  } catch (_: Throwable) {
    null
  }
}

private val TOC_LEADING_PUNCT_REGEX = Regex("^[\\s　·•\\-—_]+")
private val TOC_STRIP_PUNCT_REGEX = Regex("[\\s　·\\-—_:：、.．【】\\[\\]《》()（）…]+")
private val TOC_TRAILING_PAGE_NUM_REGEX = Regex("[.\\s·…\\-—]+\\d{1,5}$")

private fun normalizeTocMatchKey(raw: String): String {
  return raw
    .replace(TOC_LEADING_PUNCT_REGEX, "")
    .replace(TOC_STRIP_PUNCT_REGEX, "")
    .lowercase()
}

private fun isTocLikeChapterTitle(title: String): Boolean {
  val t = title.trim().lowercase()
  return t == "目录" || t == "目錄" || t == "目录页" ||
    t == "contents" || t == "table of contents" ||
    t.contains("目录") || t.contains("目錄") || t.contains("contents")
}

/**
 * Memoized lookup index from normalized chapter titles/suffixes to up to two chapter indices,
 * preserving exact `putIfAbsent` tie-breaking while excluding `currentChapterIndex`.
 */
internal class TocLookupIndex private constructor(
  private val titleLookup: Map<String, Pair<Int, Int?>>,
  private val suffixLookup: Map<String, Pair<Int, Int?>>
) {
  val isEmpty: Boolean
    get() = titleLookup.isEmpty()

  fun lookup(key: String, excludeChapterIndex: Int): Int? {
    val fromTitle = resolveExcluding(titleLookup[key], excludeChapterIndex)
    if (fromTitle != null) return fromTitle
    return resolveExcluding(suffixLookup[key], excludeChapterIndex)
  }

  private fun resolveExcluding(pair: Pair<Int, Int?>?, excludeChapterIndex: Int): Int? {
    if (pair == null) return null
    if (pair.first != excludeChapterIndex) return pair.first
    val second = pair.second
    return if (second != null && second != excludeChapterIndex) second else null
  }

  companion object {
    val EMPTY = TocLookupIndex(emptyMap(), emptyMap())

    private fun record(map: HashMap<String, Pair<Int, Int?>>, key: String, chapterIndex: Int) {
      val existing = map[key]
      if (existing == null) {
        map[key] = chapterIndex to null
      } else if (existing.second == null && existing.first != chapterIndex) {
        map[key] = existing.first to chapterIndex
      }
    }

    fun build(allChapters: List<ChapterSummary>): TocLookupIndex {
      if (allChapters.size < 2) return EMPTY
      val titleMap = HashMap<String, Pair<Int, Int?>>(allChapters.size)
      val suffixMap = HashMap<String, Pair<Int, Int?>>()
      for (ch in allChapters) {
        val fullKey = normalizeTocMatchKey(ch.title)
        if (fullKey.length >= 2) {
          record(titleMap, fullKey, ch.chapterIndex)
        }
        if (ch.title.contains("·")) {
          val sub = normalizeTocMatchKey(ch.title.substringAfterLast("·"))
          if (sub.length >= 2) {
            record(suffixMap, sub, ch.chapterIndex)
          }
        }
      }
      return if (titleMap.isEmpty()) EMPTY else TocLookupIndex(titleMap, suffixMap)
    }
  }
}

/**
 * Promotes plain-text chapter title lines inside an in-book TOC page into clickable `[[LINK:idx|line]]`
 * entries at render time, so even previously imported EPUB/TXT books without `<a>` markers become
 * directly jumpable when flipping to their in-book TOC page.
 */
internal fun enrichPlainTextTocLinks(
  rawContent: String,
  currentChapterTitle: String,
  currentChapterIndex: Int,
  allChapters: List<ChapterSummary>,
  tocLookupIndex: TocLookupIndex? = null
): String {
  if (rawContent.isBlank() || (tocLookupIndex == null && allChapters.size < 2)) return rawContent
  if (ChapterContentEngine.hasLinkBlocks(rawContent)) return rawContent

  val isExplicitTocPage = isTocLikeChapterTitle(currentChapterTitle)
  val lines = rawContent.replace("\r\n", "\n").replace("\r", "\n").split('\n')
  val candidateIndices = ArrayList<Int>()
  var nonEmptyLines = 0
  for (i in lines.indices) {
    val trimmed = lines[i].trim()
    if (trimmed.isEmpty()) continue
    nonEmptyLines++
    if (trimmed.startsWith("[[IMG:") || trimmed.startsWith("[[PDF:") || trimmed.startsWith("[[LINK:")) continue
    if (trimmed.length <= 68) {
      candidateIndices.add(i)
    }
  }

  if (candidateIndices.isEmpty()) return rawContent
  if (!isExplicitTocPage) {
    val maxPossibleRatio = candidateIndices.size.toFloat() / nonEmptyLines.coerceAtLeast(1).toFloat()
    if (candidateIndices.size < 3 || maxPossibleRatio < 0.35f) {
      return rawContent
    }
  }

  val index = tocLookupIndex ?: TocLookupIndex.build(allChapters)
  if (index.isEmpty) return rawContent

  val matchedByLine = HashMap<Int, Int>()
  for (i in candidateIndices) {
    val trimmed = lines[i].trim()
    // Strip trailing page numbers like "第一章 序幕 ...... 12"
    val stripped = trimmed.replace(TOC_TRAILING_PAGE_NUM_REGEX, "").trim()
    val key = normalizeTocMatchKey(stripped.ifEmpty { trimmed })
    if (key.length < 2) continue
    val targetIdx = index.lookup(key, excludeChapterIndex = currentChapterIndex)
    if (targetIdx != null) {
      matchedByLine[i] = targetIdx
    }
  }

  val matchRatio = matchedByLine.size.toFloat() / nonEmptyLines.coerceAtLeast(1).toFloat()
  val shouldPromote = (isExplicitTocPage && matchedByLine.isNotEmpty()) ||
    (matchedByLine.size >= 3 && matchRatio >= 0.35f)

  if (!shouldPromote) return rawContent

  return lines.mapIndexed { idx, line ->
    val target = matchedByLine[idx]
    if (target != null) {
      ChapterContentEngine.buildLinkMarker(target, line.trim())
    } else {
      line
    }
  }.joinToString("\n")
}

private data class PreparedHighlight(
  val originalIndex: Int,
  val needle: String,
  val color: Color,
  val startOffset: Int,
  val endOffset: Int,
  val hasValidRange: Boolean
)

private fun applyHighlightSpans(
  base: AnnotatedString,
  paragraphStartOffset: Int,
  paragraphEndOffset: Int,
  preparedHighlights: List<PreparedHighlight>,
  matchedFlags: BooleanArray? = null
): AnnotatedString {
  if (preparedHighlights.isEmpty() || base.text.isEmpty()) return base
  val matches = mutableListOf<Triple<Int, Int, Color>>()
  val text = base.text
  for (hl in preparedHighlights) {
    val needle = hl.needle
    val overlapsRange = hl.hasValidRange && hl.endOffset > paragraphStartOffset && hl.startOffset < paragraphEndOffset
    val idx = if (overlapsRange) {
      val hintStart = (hl.startOffset - paragraphStartOffset - 16).coerceIn(0, text.length)
      val foundNear = text.indexOf(needle, startIndex = hintStart)
      if (foundNear >= 0) foundNear else text.indexOf(needle)
    } else {
      text.indexOf(needle)
    }
    if (idx >= 0) {
      val end = (idx + needle.length).coerceAtMost(text.length)
      if (end > idx) {
        matches.add(Triple(idx, end, hl.color))
        matchedFlags?.set(hl.originalIndex, true)
      }
    }
  }
  if (matches.isEmpty()) return base

  return buildAnnotatedString {
    append(base)
    matches.forEach { (start, end, bgColor) ->
      addStyle(SpanStyle(background = bgColor), start, end)
    }
  }
}

internal fun buildStyledBlocks(
  rawContent: String,
  settings: ReaderSettings,
  currentChapterTitle: String = "",
  currentChapterIndex: Int = -1,
  allChapters: List<ChapterSummary> = emptyList(),
  chapterHighlights: List<HighlightEntity> = emptyList(),
  tocLookupIndex: TocLookupIndex? = null
): List<StyledReaderBlock> {
  val enrichedContent = enrichPlainTextTocLinks(
    rawContent = rawContent,
    currentChapterTitle = currentChapterTitle,
    currentChapterIndex = currentChapterIndex,
    allChapters = allChapters,
    tocLookupIndex = tocLookupIndex
  )
  val mode = settings.chineseConversionMode
  val bgAlpha = if (settings.theme.isDark) 0.34f else 0.52f
  val preparedHighlights = ArrayList<PreparedHighlight>(chapterHighlights.size)
  for (idx in chapterHighlights.indices) {
    val hl = chapterHighlights[idx]
    val needle = ChineseScriptConverter.convert(hl.selectedText, mode).trim()
    if (needle.isEmpty()) continue
    val color = ReaderSettings.parseColorSafe(hl.colorHex, Color(0xFFFDE68A)).copy(alpha = bgAlpha)
    preparedHighlights.add(
      PreparedHighlight(
        originalIndex = preparedHighlights.size,
        needle = needle,
        color = color,
        startOffset = hl.startOffset,
        endOffset = hl.endOffset,
        hasValidRange = hl.endOffset > hl.startOffset
      )
    )
  }

  val matchedFlags = BooleanArray(preparedHighlights.size)
  val rangedHighlights = preparedHighlights
    .filter { it.hasValidRange }
    .sortedBy { it.startOffset }
  var nextRangeIdx = 0
  val activeRanged = ArrayList<PreparedHighlight>()
  val paragraphCandidates = ArrayList<PreparedHighlight>()

  val result = mutableListOf<StyledReaderBlock>()

  ChapterContentEngine.parseBlocks(enrichedContent, settings.effectiveIndentChars).forEach { block ->
    when (block) {
      is ReaderContentBlock.TextBlock -> {
        val rawParagraphs = block.text.split('\n')
        var runningOffset = block.startOffset
        rawParagraphs.forEach { rawPara ->
          val paraLen = rawPara.length
          if (rawPara.isNotBlank()) {
            val converted = ChineseScriptConverter.convert(rawPara, mode)
            val baseAnnotated = DialogueEngine.renderText(
              text = converted,
              dialogueEnabled = settings.dialogueHighlightEnabled,
              primaryDialogueColor = settings.dialogueColor,
              cycleSpeakerColors = settings.cycleSpeakerColors,
              speakerColorRules = settings.speakerColorRules
            )
            val paraStart = runningOffset
            val paraEnd = (runningOffset + paraLen).coerceAtMost(block.endOffset.coerceAtLeast(runningOffset + paraLen))

            val styledAnnotated = if (rangedHighlights.isNotEmpty()) {
              while (nextRangeIdx < rangedHighlights.size && rangedHighlights[nextRangeIdx].startOffset < paraEnd) {
                activeRanged.add(rangedHighlights[nextRangeIdx])
                nextRangeIdx++
              }
              if (activeRanged.isNotEmpty()) {
                activeRanged.removeAll { it.endOffset <= paraStart }
              }
              if (activeRanged.isNotEmpty()) {
                paragraphCandidates.clear()
                paragraphCandidates.addAll(activeRanged)
                if (paragraphCandidates.size > 1) {
                  paragraphCandidates.sortBy { it.originalIndex }
                }
                applyHighlightSpans(
                  base = baseAnnotated,
                  paragraphStartOffset = paraStart,
                  paragraphEndOffset = paraEnd,
                  preparedHighlights = paragraphCandidates,
                  matchedFlags = matchedFlags
                )
              } else {
                baseAnnotated
              }
            } else {
              baseAnnotated
            }

            result.add(
              StyledReaderBlock.Text(
                content = styledAnnotated,
                startOffset = paraStart,
                endOffset = paraEnd
              )
            )
          }
          runningOffset += paraLen + 1
        }
      }
      is ReaderContentBlock.ImageBlock -> result.add(
        StyledReaderBlock.Image(
          imagePath = block.imagePath,
          altText = ChineseScriptConverter.convert(block.altText, mode),
          startOffset = block.startOffset,
          endOffset = block.endOffset
        )
      )
      is ReaderContentBlock.LinkBlock -> result.add(
        StyledReaderBlock.Link(
          targetChapterIndex = block.targetChapterIndex,
          label = ChineseScriptConverter.convert(block.label, mode),
          startOffset = block.startOffset,
          endOffset = block.endOffset
        )
      )
      is ReaderContentBlock.PdfPageBlock -> Unit
    }
  }

  // Fallback substring scan only for highlights with invalid offsets or drifted offsets that missed range matching
  if (preparedHighlights.isNotEmpty()) {
    val unmatchedHighlights = preparedHighlights.filter { !matchedFlags[it.originalIndex] }
    if (unmatchedHighlights.isNotEmpty()) {
      for (i in result.indices) {
        val block = result[i]
        if (block is StyledReaderBlock.Text) {
          val updated = applyHighlightSpans(
            base = block.content,
            paragraphStartOffset = block.startOffset,
            paragraphEndOffset = block.endOffset,
            preparedHighlights = unmatchedHighlights
          )
          if (updated !== block.content) {
            result[i] = block.copy(content = updated)
          }
        }
      }
    }
  }

  return result
}

@Composable
fun TocBottomSheetContent(
  chapters: List<ChapterSummary>,
  currentChapterIndex: Int,
  bookmarks: List<BookmarkEntity>,
  onSelectChapter: (Int) -> Unit,
  onSelectBookmark: (BookmarkEntity) -> Unit,
  onDeleteBookmark: (BookmarkEntity) -> Unit,
  bookTitle: String = "",
  onClose: (() -> Unit)? = null,
  highlights: List<HighlightEntity> = emptyList(),
  chineseConversionMode: ChineseConversionMode = ChineseConversionMode.ORIGINAL,
  onSelectHighlight: (HighlightEntity) -> Unit = {},
  onEditHighlight: (HighlightEntity) -> Unit = {},
  onDeleteHighlight: (HighlightEntity) -> Unit = {},
  onExportNotes: (Boolean) -> Unit = {}
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  var isReversed by remember { mutableStateOf(false) }
  var sortToggleCount by remember { mutableIntStateOf(0) }
  val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
  val accent = MaterialTheme.colorScheme.primary
  val hairline = MaterialTheme.colorScheme.outlineVariant
  val pixelStyle = isPixelStyle
  val scope = rememberCoroutineScope()
  val chapterListState = rememberLazyListState()
  val bookmarkListState = rememberLazyListState()
  val notesListState = rememberLazyListState()
  val sheetScrollGuard = rememberSheetScrollGuard()

  val displayedChapters = remember(chapters, isReversed) {
    if (isReversed) chapters.asReversed() else chapters
  }

  // Scroll to current reading position when opening TOC
  LaunchedEffect(chapters.size, currentChapterIndex) {
    if (chapters.isNotEmpty()) {
      val displayIdx = if (isReversed) {
        (chapters.lastIndex - currentChapterIndex).coerceIn(0, chapters.lastIndex)
      } else {
        currentChapterIndex.coerceIn(0, chapters.lastIndex)
      }
      chapterListState.scrollToItem((displayIdx - 2).coerceAtLeast(0))
    }
  }

  // Scroll to top AFTER displayedChapters recomposes whenever user toggles ascending/descending sort
  LaunchedEffect(sortToggleCount) {
    if (sortToggleCount > 0 && displayedChapters.isNotEmpty()) {
      chapterListState.scrollToItem(0)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .fillMaxHeight(0.86f)
      .navigationBarsPadding()
      .testTag("toc_sheet_container")
  ) {
    // Spacious TOC Header with book title, Locate Current, Reverse Order, and Close button
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = ChineseScriptConverter.convert(bookTitle.ifBlank { "目录与书签" }, chineseConversionMode),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.semanticHeading()
        )
        Text(
          text = "共 ${chapters.size} 章 · 当前第 ${(currentChapterIndex + 1).coerceAtMost(chapters.size.coerceAtLeast(1))} 章",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }

      if (selectedTab == 0 && chapters.isNotEmpty()) {
        // Locate current chapter
        IconButton(
          onClick = {
            val targetIdx = if (isReversed) {
              (chapters.lastIndex - currentChapterIndex).coerceIn(0, chapters.lastIndex)
            } else {
              currentChapterIndex.coerceIn(0, chapters.lastIndex)
            }
            scope.launch {
              chapterListState.animateScrollToItem((targetIdx - 2).coerceAtLeast(0))
            }
          },
          modifier = Modifier.testTag("toc_locate_current_button")
        ) {
          Icon(
            imageVector = Icons.Default.MyLocation,
            contentDescription = "定位到当前章节",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
          )
        }

        // Toggle Ascending / Descending chapter order (scrolls to top after recomposition)
        IconButton(
          onClick = {
            isReversed = !isReversed
            sortToggleCount++
          },
          modifier = Modifier.testTag("toc_reverse_order_button")
        ) {
          Icon(
            imageVector = Icons.Default.SwapVert,
            contentDescription = if (isReversed) "切换正序" else "切换倒序",
            tint = if (isReversed) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
          )
        }
      }

      if (onClose != null) {
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("toc_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "关闭目录",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
          )
        }
      }
    }

    // Unified fully-rounded capsule tab bar matching Reader Settings (Chapters / Bookmarks / Notes)
    PillSegmentedTabBar(
      tabs = listOf("目录 (${chapters.size})", "书签 (${bookmarks.size})", "笔记 (${highlights.size})"),
      selectedIndex = selectedTab,
      onSelect = { selectedTab = it },
      testTagPrefix = "toc_tab",
      modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
    )

    Spacer(modifier = Modifier.height(6.dp))

    // Synchronized directional slide + fade transition between Chapters, Bookmarks, and Notes
    AnimatedContent(
      targetState = selectedTab,
      transitionSpec = {
        val forward = targetState > initialState
        val enter = slideInHorizontally(animationSpec = tween(220)) { w -> if (forward) w / 5 else -w / 5 } +
          fadeIn(animationSpec = tween(200))
        val exit = slideOutHorizontally(animationSpec = tween(180)) { w -> if (forward) -w / 5 else w / 5 } +
          fadeOut(animationSpec = tween(160))
        enter togetherWith exit
      },
      label = "toc_tab_transition",
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
    ) { activeTab ->
      when (activeTab) {
        0 -> {
          Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
              state = chapterListState,
              modifier = Modifier
                .fillMaxSize()
                .nestedScroll(sheetScrollGuard)
                .padding(vertical = 4.dp)
                .testTag("toc_chapter_list")
            ) {
              itemsIndexed(
                items = displayedChapters,
                key = { _, ch -> ch.id.takeIf { it != 0L } ?: ch.chapterIndex }
              ) { _, chapter ->
                val originalIndex = chapter.chapterIndex
                val isCurrent = originalIndex == currentChapterIndex
                val displayTitle = ChineseScriptConverter.convert(chapter.title, chineseConversionMode)
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .then(
                      if (pixelStyle && isCurrent) {
                        Modifier
                          .padding(horizontal = 12.dp, vertical = 2.dp)
                          .clip(RoundedCornerShape(16.dp))
                          .background(MaterialTheme.colorScheme.secondaryContainer)
                      } else {
                        Modifier.background(
                          if (isCurrent) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f) else Color.Transparent
                        )
                      }
                    )
                    .heightIn(min = 48.dp)
                    .semantics { selected = isCurrent }
                    .clickable { onSelectChapter(originalIndex) }
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(
                        start = if (pixelStyle && isCurrent) 12.dp else 20.dp,
                        end = if (pixelStyle && isCurrent) 16.dp else 28.dp,
                        top = 14.dp,
                        bottom = 14.dp
                      ),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    if (isCurrent) {
                      Box(
                        modifier = Modifier
                          .size(6.dp)
                          .clip(CircleShape)
                          .background(if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else accent)
                      )
                      Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                      text = displayTitle,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                      color = when {
                        isCurrent && pixelStyle -> MaterialTheme.colorScheme.onSecondaryContainer
                        isCurrent -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                      },
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f)
                    )
                    if (isCurrent) {
                      Spacer(modifier = Modifier.width(8.dp))
                      Text(
                        text = "在读",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                      )
                    }
                  }
                  if (!(pixelStyle && isCurrent)) {
                    HorizontalDivider(
                      modifier = Modifier.padding(start = 20.dp, end = 28.dp),
                      thickness = 0.5.dp,
                      color = hairline.copy(alpha = 0.6f)
                    )
                  }
                }
              }
            }

            // Interactive right-edge fast scrollbar with live chapter preview bubble
            InteractiveFastScrollbar(
              listState = chapterListState,
              itemCount = displayedChapters.size,
              labelForIndex = { idx ->
                val ch = displayedChapters.getOrNull(idx)
                if (ch != null) {
                  "${ch.chapterIndex + 1}. ${ChineseScriptConverter.convert(ch.title, chineseConversionMode)}"
                } else ""
              },
              modifier = Modifier.align(Alignment.CenterEnd)
            )
          }
        }

        1 -> {
          if (bookmarks.isEmpty()) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(
                text = "暂无书签，阅读时点击右上角书签图标即可保存",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          } else {
            LazyColumn(
              state = bookmarkListState,
              modifier = Modifier
                .fillMaxSize()
                .nestedScroll(sheetScrollGuard)
                .padding(vertical = 6.dp)
            ) {
              items(bookmarks) { bm ->
                Card(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp)
                    .clickable { onSelectBookmark(bm) },
                  shape = RoundedCornerShape(if (pixelStyle) 20.dp else 14.dp),
                  border = if (pixelStyle) null else BorderStroke(0.5.dp, hairline),
                  elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                  colors = CardDefaults.cardColors(
                    containerColor = if (pixelStyle) {
                      MaterialTheme.colorScheme.surfaceContainer
                    } else {
                      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    }
                  )
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = ChineseScriptConverter.convert(bm.chapterTitle, chineseConversionMode),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                      )
                      Spacer(modifier = Modifier.height(4.dp))
                      Text(
                        text = ChineseScriptConverter.convert(bm.snippet, chineseConversionMode),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                      )
                      Spacer(modifier = Modifier.height(4.dp))
                      Text(
                        text = dateFormat.format(Date(bm.createdAt)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                      )
                    }
                    IconButton(onClick = { onDeleteBookmark(bm) }) {
                      Icon(
                        Icons.Default.Delete,
                        contentDescription = "删除书签",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                      )
                    }
                  }
                }
              }
            }
          }
        }

        else -> {
          if (highlights.isEmpty()) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(
                text = "暂无划线笔记，阅读时长按任意段落即可选句划线并记录想法",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          } else {
            Column(modifier = Modifier.fillMaxSize()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                if (pixelStyle) {
                  Button(
                    onClick = { onExportNotes(true) },
                    shape = CircleShape,
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                      containerColor = MaterialTheme.colorScheme.secondaryContainer,
                      contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("export_notes_md_button")
                  ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出 Markdown", fontSize = 12.sp)
                  }
                  Button(
                    onClick = { onExportNotes(false) },
                    shape = CircleShape,
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                      containerColor = MaterialTheme.colorScheme.secondaryContainer,
                      contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("export_notes_txt_button")
                  ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出 TXT", fontSize = 12.sp)
                  }
                } else {
                  OutlinedButton(
                    onClick = { onExportNotes(true) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("export_notes_md_button")
                  ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出 Markdown", fontSize = 12.sp)
                  }
                  OutlinedButton(
                    onClick = { onExportNotes(false) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("export_notes_txt_button")
                  ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出 TXT", fontSize = 12.sp)
                  }
                }
              }

              LazyColumn(
                state = notesListState,
                modifier = Modifier
                  .fillMaxSize()
                  .nestedScroll(sheetScrollGuard)
                  .padding(vertical = 4.dp)
                  .testTag("toc_notes_list")
              ) {
                items(highlights, key = { it.id }) { hl ->
                  val stripeColor = ReaderSettings.parseColorSafe(hl.colorHex, Color(0xFFFDE68A))
                  Card(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 16.dp, vertical = 5.dp)
                      .clickable { onSelectHighlight(hl) }
                      .testTag("toc_note_card_${hl.id}"),
                    shape = RoundedCornerShape(if (pixelStyle) 20.dp else 14.dp),
                    border = if (pixelStyle) null else BorderStroke(0.5.dp, hairline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    colors = CardDefaults.cardColors(
                      containerColor = if (pixelStyle) {
                        MaterialTheme.colorScheme.surfaceContainer
                      } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                      }
                    )
                  ) {
                    Column(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                    ) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                      ) {
                        Box(
                          modifier = Modifier
                            .width(4.dp)
                            .height(22.dp)
                            .clip(CircleShape)
                            .background(stripeColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                          text = ChineseScriptConverter.convert(hl.chapterTitle.ifBlank { "第 ${hl.chapterIndex + 1} 章" }, chineseConversionMode),
                          style = MaterialTheme.typography.labelMedium,
                          fontWeight = FontWeight.SemiBold,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onEditHighlight(hl) }) {
                          Icon(
                            Icons.Default.Edit,
                            contentDescription = "编辑笔记",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                          )
                        }
                        IconButton(onClick = { onDeleteHighlight(hl) }) {
                          Icon(
                            Icons.Default.Delete,
                            contentDescription = "删除划线",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                          )
                        }
                      }

                      Spacer(modifier = Modifier.height(4.dp))
                      Text(
                        text = "「${ChineseScriptConverter.convert(hl.selectedText, chineseConversionMode)}」",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                      )

                      if (hl.note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                          color = MaterialTheme.colorScheme.surface,
                          shape = RoundedCornerShape(10.dp),
                          border = BorderStroke(0.5.dp, hairline)
                        ) {
                          Text(
                            text = hl.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                            modifier = Modifier
                              .fillMaxWidth()
                              .padding(horizontal = 10.dp, vertical = 8.dp)
                          )
                        }
                      }

                      Spacer(modifier = Modifier.height(6.dp))
                      Text(
                        text = dateFormat.format(Date(hl.createdAt)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
