package com.example

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderSettings
import com.example.reader.engine.PagePaginator
import com.example.reader.engine.ReaderPage
import com.example.reader.engine.StyledReaderBlock
import com.example.ui.components.ChapterPageCache
import com.example.ui.components.ChapterPaginationKey
import com.example.ui.components.EpubImageCache
import com.example.ui.components.LocalPagedPaginationCoordinator
import com.example.ui.components.PagedPaginationCoordinator
import com.example.ui.components.PagedReaderView
import com.example.ui.components.PaginationLayoutMetrics
import com.example.viewmodel.ScrollRestoreRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class PagedPaginationAsyncAndCacheTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createTempPng(dir: File, name: String, width: Int, height: Int): File {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.rgb(80, 120, 200))
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return File(dir, name).apply { writeBytes(out.toByteArray()) }
  }

  private fun buildIllustratedChapterBlocks(
    chapterIdx: Int,
    imageFiles: List<File>,
    paragraphCount: Int = 80
  ): List<StyledReaderBlock> {
    val blocks = mutableListOf<StyledReaderBlock>()
    var offset = 0
    for (p in 0 until paragraphCount) {
      val text = "\u3000\u3000第${chapterIdx + 1}章第${p + 1}段：海风吹过灯塔前的石阶，浪花拍打着堤岸，“今晚我们一定要把航线核对清楚。”船长低声说道。\n"
      blocks.add(StyledReaderBlock.Text(AnnotatedString(text), offset, offset + text.length))
      offset += text.length
      if (p % 15 == 5 && imageFiles.isNotEmpty()) {
        val img = imageFiles[(chapterIdx + p) % imageFiles.size]
        blocks.add(StyledReaderBlock.Image(img.absolutePath, "插图_${chapterIdx}_$p", offset, offset + 1))
        offset += 1
      }
    }
    return blocks
  }

  private fun sampleMetrics(fontSizeSp: Float = 18f): PaginationLayoutMetrics {
    return PaginationLayoutMetrics(
      titleStyle = TextStyle(fontSize = (fontSizeSp + 6f).sp),
      bodyStyle = TextStyle(fontSize = fontSizeSp.sp, lineHeight = (fontSizeSp * 1.6f).sp),
      maxWidthPx = 900,
      maxHeightPx = 1600,
      titleBottomSpacingPx = 36,
      imageVerticalPaddingPx = 32,
      captionReservePx = 52,
      linkRowHeightPx = 104,
      paragraphSpacingPx = 12
    )
  }

  @Test
  fun imageAspectRatioProvider_readsMemoryOnly_andPreloadsOnIoDispatcher() = runBlocking {
    val tempDir = Files.createTempDirectory("epub_ratio_nonblocking_").toFile()
    try {
      val wideImg = createTempPng(tempDir, "wide.png", 400, 200) // ratio = 2.0f
      EpubImageCache.clearAll()

      // Before preload, getCachedAspectRatioOrDefault must NOT touch disk or populate cache
      assertEquals(
        EpubImageCache.DEFAULT_ASPECT_RATIO,
        EpubImageCache.getCachedAspectRatioOrDefault(wideImg.absolutePath),
        0.0001f
      )
      assertNull(
        "Non-blocking lookup must not decode file from disk on cache miss",
        EpubImageCache.getCachedAspectRatio(wideImg.absolutePath)
      )

      val callerThread = Thread.currentThread()
      var preloadThread: Thread? = null
      val trackingDispatcher = Dispatchers.IO
      EpubImageCache.preloadAspectRatios(listOf(wideImg.absolutePath), trackingDispatcher)
      // Verify preload populated exact aspect ratio
      assertEquals(2.0f, EpubImageCache.getCachedAspectRatioOrDefault(wideImg.absolutePath), 0.01f)
      assertEquals(2.0f, EpubImageCache.getCachedAspectRatio(wideImg.absolutePath) ?: -1f, 0.01f)

      // Also verify coordinator invokes preload on IO dispatcher off caller thread
      EpubImageCache.clearAll()
      val coordinator = PagedPaginationCoordinator(
        ioDispatcher = Dispatchers.IO,
        preloadImageRatios = { paths, dispatcher ->
          kotlinx.coroutines.withContext(dispatcher) {
            preloadThread = Thread.currentThread()
          }
          EpubImageCache.preloadAspectRatios(paths, dispatcher)
        }
      )
      var measurer: TextMeasurer? = null
      composeTestRule.setContent { measurer = rememberTextMeasurer() }
      composeTestRule.waitForIdle()

      val key = ChapterPaginationKey.create(
        title = "插图章",
        styledBlocks = listOf(
          StyledReaderBlock.Image(wideImg.absolutePath, "宽图", 0, 1)
        ),
        renderedContent = null,
        metrics = sampleMetrics()
      )
      coordinator.paginateChapter(key, measurer!!)
      assertNotEquals("Image bounds preload must run off caller/main thread", callerThread, preloadThread)
      assertEquals(2.0f, EpubImageCache.getCachedAspectRatioOrDefault(wideImg.absolutePath), 0.01f)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun pagedReaderView_neverRunsImagePreloadOrPaginationOnMainThread() {
    val tempDir = Files.createTempDirectory("paged_off_main_").toFile()
    try {
      val images = listOf(
        createTempPng(tempDir, "a.png", 360, 240),
        createTempPng(tempDir, "b.png", 200, 400)
      )
      val ch0 = buildIllustratedChapterBlocks(0, images, paragraphCount = 30)
      val ch1 = buildIllustratedChapterBlocks(1, images, paragraphCount = 30)
      val ch2 = buildIllustratedChapterBlocks(2, images, paragraphCount = 30)
      EpubImageCache.clearAll()

      val mainThread = Looper.getMainLooper().thread
      val preloadThreads = Collections.synchronizedList(mutableListOf<Thread>())
      val computeThreads = Collections.synchronizedList(mutableListOf<Thread>())

      val coordinator = PagedPaginationCoordinator(
        preloadImageRatios = { paths, dispatcher ->
          kotlinx.coroutines.withContext(dispatcher) {
            preloadThreads.add(Thread.currentThread())
          }
          EpubImageCache.preloadAspectRatios(paths, dispatcher)
        },
        onPaginateCompute = {
          computeThreads.add(Thread.currentThread())
        }
      )

      var settledCount by mutableIntStateOf(0)
      composeTestRule.setContent {
        CompositionLocalProvider(LocalPagedPaginationCoordinator provides coordinator) {
          PagedReaderView(
            chapterIndex = 1,
            totalChapters = 3,
            chapterTitle = "第二章",
            renderedContent = AnnotatedString(""),
            settings = ReaderSettings(pageTurnMode = PageTurnMode.SLIDE, fontSizeSp = 18f),
            customWatermarkBitmap = null,
            initialCharOffset = 0,
            restoreRequest = null,
            pageTurnEvents = MutableSharedFlow(),
            onToggleControls = {},
            onRequestPrevChapterEnd = {},
            onRequestNextChapter = {},
            onRestoreConsumed = {},
            onProgressChanged = { _, count, _, _ -> settledCount = count },
            prevChapterTitle = "第一章",
            nextChapterTitle = "第三章",
            styledBlocks = ch1,
            prevStyledBlocks = ch0,
            nextStyledBlocks = ch2
          )
        }
      }

      composeTestRule.waitForIdle()
      composeTestRule.waitUntil(timeoutMillis = 5_000) { computeThreads.size >= 3 }
      assertTrue("Expected multi-page active chapter", settledCount >= 2)
      assertTrue("Expected image preload calls", preloadThreads.isNotEmpty())
      assertTrue("Expected pagination compute calls", computeThreads.size >= 3)
      assertTrue(
        "Image bounds preload must never run on main thread",
        preloadThreads.none { it === mainThread }
      )
      assertTrue(
        "Pagination compute must never run on main thread",
        computeThreads.none { it === mainThread }
      )
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun asyncPagination_matchesSynchronousPagePaginatorRichExactly() {
    val tempDir = Files.createTempDirectory("paged_parity_").toFile()
    try {
      val images = listOf(
        createTempPng(tempDir, "wide.png", 420, 210),
        createTempPng(tempDir, "tall.png", 210, 420),
        createTempPng(tempDir, "square.png", 300, 300)
      )
      val blocks = buildIllustratedChapterBlocks(0, images, paragraphCount = 45) +
        StyledReaderBlock.Link(targetChapterIndex = 2, label = "跳转到第三章", startOffset = 9999, endOffset = 10005)
      val metrics = sampleMetrics(fontSizeSp = 18f)

      var measurer: TextMeasurer? = null
      composeTestRule.setContent { measurer = rememberTextMeasurer() }
      composeTestRule.waitForIdle()
      val textMeasurer = measurer!!

      EpubImageCache.clearAll()
      val syncPages = PagePaginator.paginateRich(
        title = "图文校验章",
        blocks = blocks,
        titleStyle = metrics.titleStyle,
        bodyStyle = metrics.bodyStyle,
        textMeasurer = textMeasurer,
        maxWidthPx = metrics.maxWidthPx,
        maxHeightPx = metrics.maxHeightPx,
        titleBottomSpacingPx = metrics.titleBottomSpacingPx,
        imageVerticalPaddingPx = metrics.imageVerticalPaddingPx,
        captionReservePx = metrics.captionReservePx,
        linkRowHeightPx = metrics.linkRowHeightPx,
        paragraphSpacingPx = metrics.paragraphSpacingPx,
        imageAspectRatioProvider = { EpubImageCache.readAspectRatio(it) }
      )

      // Clear cache so async path must preload aspect ratios on Dispatchers.IO from scratch
      EpubImageCache.clearAll()
      val coordinator = PagedPaginationCoordinator()
      val key = ChapterPaginationKey.create(
        title = "图文校验章",
        styledBlocks = blocks,
        renderedContent = null,
        metrics = metrics
      )
      val asyncPages = runBlocking { coordinator.paginateChapter(key, textMeasurer) }

      assertTrue("Expected multi-page chapter", syncPages.size >= 3)
      assertEquals("Async pagination must produce exact ReaderPage parity with sync paginateRich", syncPages, asyncPages)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun chapterPageCache_enforcesMaxEntriesWithLruEviction() {
    val cache = ChapterPageCache(maxEntries = 3)
    val metrics = sampleMetrics()
    fun keyFor(title: String) = ChapterPaginationKey.create(
      title = title,
      styledBlocks = null,
      renderedContent = AnnotatedString("正文 $title"),
      metrics = metrics
    )
    fun dummyPages(title: String) = listOf(ReaderPage(0, true, 0, title.length, AnnotatedString(title)))

    val kA = keyFor("A")
    val kB = keyFor("B")
    val kC = keyFor("C")
    val kD = keyFor("D")

    cache.put(kA, dummyPages("A"))
    cache.put(kB, dummyPages("B"))
    cache.put(kC, dummyPages("C"))
    assertEquals(3, cache.size())

    // Touch A so B becomes least recently used
    assertEquals(dummyPages("A"), cache.get(kA))

    // Insert D -> must evict B and keep cache bounded at 3
    cache.put(kD, dummyPages("D"))
    assertEquals(3, cache.size())
    assertNull("LRU entry B should be evicted", cache.get(kB))
    assertEquals(dummyPages("A"), cache.get(kA))
    assertEquals(dummyPages("C"), cache.get(kC))
    assertEquals(dummyPages("D"), cache.get(kD))
  }

  @Test
  fun crossChapterTurn_reusesCachedPagesWithZeroRepagination() {
    val tempDir = Files.createTempDirectory("paged_cache_reuse_").toFile()
    try {
      val images = listOf(createTempPng(tempDir, "img.png", 320, 240))
      val ch0 = buildIllustratedChapterBlocks(0, images, paragraphCount = 30)
      val ch1 = buildIllustratedChapterBlocks(1, images, paragraphCount = 30)
      val ch2 = buildIllustratedChapterBlocks(2, images, paragraphCount = 30)
      EpubImageCache.clearAll()

      val cache = ChapterPageCache(maxEntries = 8)
      val paginatedTitles = Collections.synchronizedList(mutableListOf<String>())
      val coordinator = PagedPaginationCoordinator(
        cache = cache,
        onPaginateCompute = { key -> paginatedTitles.add(key.title) }
      )

      var chapterIndex by mutableIntStateOf(0)
      val titles = listOf("第一章 启程", "第二章 归航", "第三章 彼岸")
      val chapters = listOf(ch0, ch1, ch2)

      composeTestRule.setContent {
        CompositionLocalProvider(LocalPagedPaginationCoordinator provides coordinator) {
          PagedReaderView(
            chapterIndex = chapterIndex,
            totalChapters = 3,
            chapterTitle = titles[chapterIndex],
            // Active chapter passes non-empty renderedContent just like ReaderScreen does
            renderedContent = AnnotatedString("active_fallback_text_$chapterIndex"),
            settings = ReaderSettings(pageTurnMode = PageTurnMode.SLIDE, fontSizeSp = 18f),
            customWatermarkBitmap = null,
            initialCharOffset = 0,
            restoreRequest = null,
            pageTurnEvents = MutableSharedFlow(),
            onToggleControls = {},
            onRequestPrevChapterEnd = {},
            onRequestNextChapter = {},
            onRestoreConsumed = {},
            onProgressChanged = { _, _, _, _ -> },
            prevChapterTitle = titles.getOrNull(chapterIndex - 1),
            nextChapterTitle = titles.getOrNull(chapterIndex + 1),
            styledBlocks = chapters[chapterIndex],
            prevStyledBlocks = chapters.getOrNull(chapterIndex - 1),
            nextStyledBlocks = chapters.getOrNull(chapterIndex + 1)
          )
        }
      }

      // Wait for Chapter 0 (active) + Chapter 1 (nextBoundarySlot) to be paginated & cached
      composeTestRule.waitForIdle()
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        paginatedTitles.contains("第一章 启程") &&
          paginatedTitles.contains("第二章 归航") &&
          cache.size() >= 2
      }
      assertEquals(1, paginatedTitles.count { it == "第一章 启程" })
      assertEquals(1, paginatedTitles.count { it == "第二章 归航" })

      // Turn to Chapter 1: Chapter 1 (now active) and Chapter 0 (now prev) must both hit cache!
      chapterIndex = 1
      composeTestRule.waitForIdle()
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        paginatedTitles.contains("第三章 彼岸") && cache.size() >= 3
      }

      assertEquals("Turning into pre-paginated Chapter 1 must not re-paginate it", 1, paginatedTitles.count { it == "第二章 归航" })
      assertEquals("Previous Chapter 0 must be reused from cache as prevBoundarySlot", 1, paginatedTitles.count { it == "第一章 启程" })
      assertEquals("Adjacent Chapter 2 should be pre-paginated once", 1, paginatedTitles.count { it == "第三章 彼岸" })
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun paginateChapter_deduplicatesConcurrentInFlightRequestsForSameKey() {
    var measurer: TextMeasurer? = null
    composeTestRule.setContent { measurer = rememberTextMeasurer() }
    composeTestRule.waitForIdle()
    val textMeasurer = measurer!!

    val started = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val computeCount = AtomicInteger(0)
    val coordinator = PagedPaginationCoordinator(
      preloadImageRatios = { _, _ -> },
      onPaginateCompute = {
        computeCount.incrementAndGet()
        started.complete(Unit)
        runBlocking { release.await() }
      }
    )

    val key = ChapterPaginationKey.create(
      title = "并发去重测试",
      styledBlocks = null,
      renderedContent = AnnotatedString("第一段：验证同一章节并发分页时只计算一次并复用结果。\n\n".repeat(40)),
      metrics = sampleMetrics()
    )

    runBlocking {
      val first = async(Dispatchers.Default) {
        coordinator.paginateChapter(key, textMeasurer)
      }
      started.await()
      val second = async(Dispatchers.Default) {
        coordinator.paginateChapter(key, textMeasurer)
      }
      // Give the second caller a moment to attach to the in-flight request before releasing
      delay(50)
      release.complete(Unit)

      val pages1 = first.await()
      val pages2 = second.await()
      assertEquals("Concurrent requests for the same key must compute only once", 1, computeCount.get())
      assertEquals(pages1, pages2)
      assertEquals(pages1, coordinator.getCached(key))
    }
  }

  private fun assertRapidLayoutChangeCancelsAndPreservesAnchor(mode: PageTurnMode) {
    val chapter = AnnotatedString(
      buildString {
        repeat(90) { idx ->
          append("第${idx + 1}段：海风吹过灯塔前的石阶，“我们今晚一定要把这条航线彻底核对清楚。”船长低声说道。\n\n")
        }
      }
    )

    var fontSize by mutableStateOf(18f)
    var settledPage by mutableIntStateOf(-1)
    var savedOffset by mutableIntStateOf(0)
    val gate = CompletableDeferred<Unit>()
    val gatedStarted = AtomicInteger(0)
    val completedFontSizes = Collections.synchronizedList(mutableListOf<Float>())

    val coordinator = PagedPaginationCoordinator(
      preloadImageRatios = { _, _ -> },
      onPaginateCompute = { key ->
        val sz = key.metrics.bodyStyle.fontSize.value
        if (sz == 20f || sz == 22f) {
          gatedStarted.incrementAndGet()
          // Simulate slow intermediate layout so rapid updates cancel stale work
          runBlocking { gate.await() }
        }
        completedFontSizes.add(sz)
      }
    )

    composeTestRule.setContent {
      CompositionLocalProvider(LocalPagedPaginationCoordinator provides coordinator) {
        PagedReaderView(
          chapterIndex = 0,
          totalChapters = 2,
          chapterTitle = "排版变更测试",
          renderedContent = chapter,
          settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = fontSize, tapToTurnPageEnabled = true),
          customWatermarkBitmap = null,
          initialCharOffset = 0,
          restoreRequest = null,
          pageTurnEvents = MutableSharedFlow(),
          onToggleControls = {},
          onRequestPrevChapterEnd = {},
          onRequestNextChapter = {},
          onRestoreConsumed = {},
          onProgressChanged = { idx, _, charOffset, _ ->
            settledPage = idx
            savedOffset = charOffset
          }
        )
      }
    }

    composeTestRule.waitForIdle()
    val node = composeTestRule.onNodeWithTag("paged_reader_area")
    node.performTouchInput { click(Offset(width * 0.88f, height * 0.5f)) }
    composeTestRule.waitForIdle()
    node.performTouchInput { click(Offset(width * 0.88f, height * 0.5f)) }
    composeTestRule.waitForIdle()
    assertEquals("Should be on page 2 before typography changes in $mode", 2, settledPage)
    val offsetBeforeFontChange = savedOffset
    assertTrue("Expected positive char offset on page 2", offsetBeforeFontChange > 0)

    // Rapidly change font size 18 -> 20 -> 22 -> 24 before intermediate jobs settle
    composeTestRule.mainClock.autoAdvance = false
    fontSize = 20f
    composeTestRule.mainClock.advanceTimeByFrame()
    fontSize = 22f
    composeTestRule.mainClock.advanceTimeByFrame()
    fontSize = 24f
    gate.complete(Unit)
    composeTestRule.mainClock.autoAdvance = true
    composeTestRule.waitForIdle()

    assertTrue("Final fontSize=24f must complete pagination in $mode", completedFontSizes.contains(24f))
    assertTrue(
      "Anchor offset must stay near page 2+ after font size increase in $mode (settledPage=$settledPage, savedOffset=$savedOffset)",
      settledPage >= 2 && savedOffset > 0
    )
  }

  @Test
  fun rapidLayoutChanges_slide_cancelStaleAndPreserveAnchor() =
    assertRapidLayoutChangeCancelsAndPreservesAnchor(PageTurnMode.SLIDE)

  @Test
  fun rapidLayoutChanges_cover_cancelStaleAndPreserveAnchor() =
    assertRapidLayoutChangeCancelsAndPreservesAnchor(PageTurnMode.COVER)

  private fun assertPlaceholderGuardAndRestoreAfterAsyncPagination(mode: PageTurnMode) {
    val chapter = AnnotatedString(
      buildString {
        repeat(75) { idx ->
          append("第${idx + 1}段：恢复位置与占位帧测试正文，确保在分页完成前不会写入虚假进度。\n\n")
        }
      }
    )

    val paginationGate = CompletableDeferred<Unit>()
    val coordinator = PagedPaginationCoordinator(
      preloadImageRatios = { _, _ -> },
      onPaginateCompute = {
        runBlocking { paginationGate.await() }
      }
    )

    var restore by mutableStateOf<ScrollRestoreRequest?>(
      ScrollRestoreRequest(chapterIndex = 0, offset = 0, toEnd = true)
    )
    var restoreConsumed = false
    var progressCallbacks = 0
    var settledPage = -1
    var settledCount = 0

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      CompositionLocalProvider(LocalPagedPaginationCoordinator provides coordinator) {
        PagedReaderView(
          chapterIndex = 0,
          totalChapters = 2,
          chapterTitle = "占位帧保护测试",
          renderedContent = chapter,
          settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = 18f),
          customWatermarkBitmap = null,
          initialCharOffset = 0,
          restoreRequest = restore,
          pageTurnEvents = MutableSharedFlow(),
          onToggleControls = {},
          onRequestPrevChapterEnd = {},
          onRequestNextChapter = {},
          onRestoreConsumed = {
            restoreConsumed = true
            restore = null
          },
          onProgressChanged = { idx, count, _, _ ->
            progressCallbacks++
            settledPage = idx
            settledCount = count
          }
        )
      }
    }

    // Pump several placeholder frames while pagination is blocked
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    assertEquals("Placeholder frames must never emit fake progress in $mode", 0, progressCallbacks)
    assertFalse("ScrollRestoreRequest must wait until active pagination completes in $mode", restoreConsumed)

    // Release pagination and let reader settle
    paginationGate.complete(Unit)
    composeTestRule.mainClock.autoAdvance = true
    composeTestRule.waitForIdle()

    assertTrue("ScrollRestoreRequest should be consumed once pagination settles in $mode", restoreConsumed)
    assertTrue("Expected multi-page chapter in $mode, got $settledCount", settledCount >= 3)
    assertEquals("toEnd restore must land on last page in $mode", settledCount - 1, settledPage)
  }

  @Test
  fun placeholderFrame_slide_doesNotEmitFakeProgress_andRestoreWaits() =
    assertPlaceholderGuardAndRestoreAfterAsyncPagination(PageTurnMode.SLIDE)

  @Test
  fun placeholderFrame_cover_doesNotEmitFakeProgress_andRestoreWaits() =
    assertPlaceholderGuardAndRestoreAfterAsyncPagination(PageTurnMode.COVER)

  @Test
  fun benchmark_threeChapterIllustratedOpen_mainThreadCompositionLatency() {
    val tempDir = Files.createTempDirectory("paged_bench_").toFile()
    try {
      val images = listOf(
        createTempPng(tempDir, "img0.png", 320, 240),
        createTempPng(tempDir, "img1.png", 240, 360),
        createTempPng(tempDir, "img2.png", 400, 200),
        createTempPng(tempDir, "img3.png", 300, 300)
      )
      val ch0 = buildIllustratedChapterBlocks(0, images)
      val ch1 = buildIllustratedChapterBlocks(1, images)
      val ch2 = buildIllustratedChapterBlocks(2, images)

      EpubImageCache.clearAll()

      var showReader by mutableStateOf(false)
      var settledCount by mutableIntStateOf(0)
      composeTestRule.setContent {
        if (showReader) {
          PagedReaderView(
            chapterIndex = 1,
            totalChapters = 3,
            chapterTitle = "第二章 归航",
            renderedContent = AnnotatedString(""),
            settings = ReaderSettings(pageTurnMode = PageTurnMode.SLIDE, fontSizeSp = 18f),
            customWatermarkBitmap = null,
            initialCharOffset = 0,
            restoreRequest = null,
            pageTurnEvents = MutableSharedFlow(),
            onToggleControls = {},
            onRequestPrevChapterEnd = {},
            onRequestNextChapter = {},
            onRestoreConsumed = {},
            onProgressChanged = { _, count, _, _ -> settledCount = count },
            prevChapterTitle = "第一章 启程",
            nextChapterTitle = "第三章 彼岸",
            styledBlocks = ch1,
            prevStyledBlocks = ch0,
            nextStyledBlocks = ch2
          )
        }
      }
      composeTestRule.waitForIdle()

      // Measure first-frame main-thread composition time (no synchronous pagination)
      composeTestRule.mainClock.autoAdvance = false
      val startNs = System.nanoTime()
      showReader = true
      composeTestRule.mainClock.advanceTimeByFrame()
      val firstFrameMainThreadMs = (System.nanoTime() - startNs) / 1_000_000.0

      // Now let async pagination settle active chapter
      composeTestRule.mainClock.autoAdvance = true
      composeTestRule.waitForIdle()
      val activeSettledMs = (System.nanoTime() - startNs) / 1_000_000.0

      assertTrue("Active chapter should paginate cleanly", settledCount >= 3)
      println(
        "BENCHMARK_RESULT first_frame_main_thread_ms=${"%.2f".format(firstFrameMainThreadMs)} " +
          "active_settled_ms=${"%.2f".format(activeSettledMs)}"
      )
    } finally {
      tempDir.deleteRecursively()
    }
  }
}
