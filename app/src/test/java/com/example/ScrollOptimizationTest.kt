package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.BookDao
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.preferences.PageTurnMode
import com.example.preferences.PreferencesManager
import com.example.preferences.PrivacyLockConfig
import com.example.preferences.ReaderSettings
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.ScrollReaderStatusBar
import com.example.ui.screens.computeScrollMetrics
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.ReaderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

private data class ProgressWriteRecord(
  val bookId: Long,
  val chapterIndex: Int,
  val offset: Int,
  val timestamp: Long
)

private class CountingBookDao(private val delegate: BookDao) : BookDao by delegate {
  val updateProgressCalls = CopyOnWriteArrayList<ProgressWriteRecord>()

  override suspend fun updateProgress(bookId: Long, chapterIndex: Int, offset: Int, timestamp: Long) {
    updateProgressCalls.add(ProgressWriteRecord(bookId, chapterIndex, offset, timestamp))
    delegate.updateProgress(bookId, chapterIndex, offset, timestamp)
  }

  fun resetCounts() {
    updateProgressCalls.clear()
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ScrollOptimizationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var database: AppDatabase
  private lateinit var countingDao: CountingBookDao
  private lateinit var prefsManager: PreferencesManager
  private val createdViewModels = mutableListOf<ReaderViewModel>()

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    countingDao = CountingBookDao(database.bookDao())
    prefsManager = PreferencesManager(app)
    prefsManager.savePrivacyLockConfig(PrivacyLockConfig())
    prefsManager.saveSettings(
      ReaderSettings(
        pageTurnMode = PageTurnMode.SCROLL,
        showBottomStatusBar = true,
        showStatusBarProgress = true,
        showStatusBarPage = true
      )
    )
  }

  @After
  fun tearDown() {
    createdViewModels.forEach { it.closeReader() }
    createdViewModels.clear()
    Thread.sleep(50)
    database.close()
  }

  private fun createViewModel(debounceMs: Long = ReaderViewModel.SCROLL_PROGRESS_DEBOUNCE_MS): ReaderViewModel {
    return ReaderViewModel(
      application = app,
      db = database,
      bookDao = countingDao,
      ioDispatcher = Dispatchers.Unconfined,
      seedSampleBooksOnInit = false,
      progressDebounceMs = debounceMs
    ).also { createdViewModels.add(it) }
  }

  private suspend fun seedBookWithChapters(
    title: String,
    chapterCount: Int,
    blocksPerChapter: Int
  ): BookEntity {
    val chapterBody = buildString {
      repeat(blocksPerChapter) { i ->
        append("第${i + 1}段：这是一段用于测试连续滚动虚拟化与防抖持久化的正文内容，包含足够文字以形成多行排版效果。\n")
      }
    }
    val bookId = countingDao.insertBook(
      BookEntity(
        title = title,
        author = "测试作者",
        format = "TXT",
        totalCharacters = chapterBody.length * chapterCount,
        currentChapterIndex = 0,
        currentScrollOffset = 0
      )
    )
    val chapters = (0 until chapterCount).map { idx ->
      ChapterEntity(
        bookId = bookId,
        chapterIndex = idx,
        title = "第${idx + 1}章 测试章节",
        content = chapterBody,
        characterCount = chapterBody.length
      )
    }
    countingDao.insertChapters(chapters)
    return countingDao.getBookById(bookId)!!
  }

  private fun idleMainLooper(advanceMs: Long = 0L) {
    val shadowLooper = Shadows.shadowOf(Looper.getMainLooper())
    if (advanceMs > 0L) {
      shadowLooper.idleFor(Duration.ofMillis(advanceMs))
    } else {
      shadowLooper.idle()
    }
  }

  private fun openBookAndAwaitChapter(vm: ReaderViewModel, book: BookEntity) {
    vm.openBook(book)
    val deadline = System.currentTimeMillis() + 5_000L
    while (vm.activeChapter.value == null && System.currentTimeMillis() < deadline) {
      idleMainLooper(10L)
      Thread.sleep(10L)
    }
    idleMainLooper()
    assertTrue("Active chapter should load", vm.activeChapter.value != null)
  }

  // --- 1. Debounced Scroll Progress Persistence & Benchmark Tests ---

  @Test
  fun rapidScrollBurst_3000pxFling_debouncesToAtMostOneWriteAndTracksExactSessionChars() {
    val book = runBlocking { seedBookWithChapters("防抖测试书籍", chapterCount = 2, blocksPerChapter = 80) }
    val vm = createViewModel(debounceMs = 500L)
    openBookAndAwaitChapter(vm, book)
    countingDao.resetCounts()

    val maxScroll = 3000
    val chapterChars = vm.activeChapter.value!!.characterCount
    var expectedScrolledChars = 0
    var prevRatio: Float? = null

    // Simulate a 3000px fling: 50 scroll offsets spaced 10 ms apart (+60px each)
    for (step in 1..50) {
      val offset = step * 60
      val ratio = (offset.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
      val p = prevRatio ?: ratio
      if (ratio > p) {
        expectedScrolledChars += ((ratio - p) * chapterChars).toInt()
      }
      prevRatio = maxOf(p, ratio)

      vm.saveReadingProgress(scrollOffset = offset, maxScroll = maxScroll, force = false)
      idleMainLooper(10L)
    }

    // During the burst (before 500ms debounce settles), zero DB writes and zero _activeBook updates
    assertEquals(
      "No DB writes should execute mid-fling before debounce window expires",
      0,
      countingDao.updateProgressCalls.size
    )
    assertEquals(
      "activeBook should not mutate mid-fling",
      0,
      vm.activeBook.value!!.currentScrollOffset
    )
    // Reading stats must remain synchronous and exact
    assertEquals(
      "sessionScrolledChars must match baseline synchronous calculation",
      expectedScrolledChars,
      vm.currentSessionScrolledChars
    )

    // Advance past debounce window (500ms) + margin
    idleMainLooper(650L)

    assertEquals(
      "50 rapid scroll events (3000px fling) should coalesce into <= 1 BookDao.updateProgress write",
      1,
      countingDao.updateProgressCalls.size
    )
    assertEquals(3000, countingDao.updateProgressCalls.single().offset)
    assertEquals(3000, vm.activeBook.value!!.currentScrollOffset)
    println("[Benchmark] 3000px fling (50x60px @10ms): baseline=50 updateProgress writes -> optimized=${countingDao.updateProgressCalls.size} write")
  }

  @Test
  fun closeReader_flushesPendingScrollOffsetImmediately() {
    val book = runBlocking { seedBookWithChapters("退出刷新测试", chapterCount = 2, blocksPerChapter = 40) }
    val vm = createViewModel(debounceMs = 500L)
    openBookAndAwaitChapter(vm, book)
    countingDao.resetCounts()

    vm.saveReadingProgress(scrollOffset = 1200, maxScroll = 4000, force = false)
    vm.saveReadingProgress(scrollOffset = 2400, maxScroll = 4000, force = false)
    idleMainLooper(10L)
    assertEquals(0, countingDao.updateProgressCalls.size)

    // Close immediately without waiting 500ms
    vm.closeReader(currentScrollOffset = 2400)
    idleMainLooper()

    assertEquals("closeReader must flush immediately", 1, countingDao.updateProgressCalls.size)
    assertEquals(2400, countingDao.updateProgressCalls.single().offset)

    // Advance past debounce window to ensure cancelled job never fires a duplicate write
    idleMainLooper(650L)
    assertEquals("No duplicate stale write after closeReader", 1, countingDao.updateProgressCalls.size)
  }

  @Test
  fun pauseAndFlushTimer_flushesPendingScrollOffsetImmediately() {
    val book = runBlocking { seedBookWithChapters("后台暂停刷新测试", chapterCount = 2, blocksPerChapter = 40) }
    val vm = createViewModel(debounceMs = 500L)
    openBookAndAwaitChapter(vm, book)
    countingDao.resetCounts()

    vm.saveReadingProgress(scrollOffset = 900, maxScroll = 3000, force = false)
    vm.saveReadingProgress(scrollOffset = 1800, maxScroll = 3000, force = false)
    idleMainLooper(10L)
    assertEquals(0, countingDao.updateProgressCalls.size)

    vm.pauseAndFlushTimer(currentScrollOffset = 1800)
    idleMainLooper()

    assertEquals("pauseAndFlushTimer must flush immediately", 1, countingDao.updateProgressCalls.size)
    assertEquals(1800, countingDao.updateProgressCalls.single().offset)
    assertEquals(1800, vm.activeBook.value!!.currentScrollOffset)

    idleMainLooper(650L)
    assertEquals("No duplicate stale write after pauseAndFlushTimer", 1, countingDao.updateProgressCalls.size)
  }

  @Test
  fun jumpToChapter_cancelsPendingScrollDebounceSoStaleOffsetNeverOverwritesNewChapter() {
    val book = runBlocking { seedBookWithChapters("切章取消防抖测试", chapterCount = 3, blocksPerChapter = 40) }
    val vm = createViewModel(debounceMs = 500L)
    openBookAndAwaitChapter(vm, book)
    countingDao.resetCounts()

    // Scroll on chapter 0, queuing a debounced save
    vm.saveReadingProgress(scrollOffset = 1500, maxScroll = 3000, force = false)
    idleMainLooper(10L)
    assertEquals(0, countingDao.updateProgressCalls.size)

    // Immediately jump to chapter 1
    vm.jumpToChapter(index = 1, targetOffset = 0, scrollToEnd = false)
    idleMainLooper()
    assertEquals(1, countingDao.updateProgressCalls.size)
    assertEquals(1, countingDao.updateProgressCalls.last().chapterIndex)
    assertEquals(0, countingDao.updateProgressCalls.last().offset)

    // Advance past debounce window: stale chapter-0 offset must NOT overwrite chapter 1
    idleMainLooper(650L)
    assertEquals(1, countingDao.updateProgressCalls.size)
    assertEquals(1, vm.activeBook.value!!.currentChapterIndex)
    assertEquals(0, vm.activeBook.value!!.currentScrollOffset)
    val dbBook = runBlocking { countingDao.getBookById(book.id)!! }
    assertEquals(1, dbBook.currentChapterIndex)
    assertEquals(0, dbBook.currentScrollOffset)
  }

  @Test
  fun openBook_cancelsPendingScrollDebounceFromPreviousBook() {
    val book1 = runBlocking { seedBookWithChapters("旧书", chapterCount = 2, blocksPerChapter = 30) }
    val book2 = runBlocking { seedBookWithChapters("新书", chapterCount = 2, blocksPerChapter = 30) }
    val vm = createViewModel(debounceMs = 500L)
    openBookAndAwaitChapter(vm, book1)
    countingDao.resetCounts()

    vm.saveReadingProgress(scrollOffset = 1200, maxScroll = 3000, force = false)
    openBookAndAwaitChapter(vm, book2)

    idleMainLooper(650L)
    assertTrue(
      "Pending scroll save from book1 must be cancelled on openBook(book2)",
      countingDao.updateProgressCalls.none { it.bookId == book1.id }
    )
  }

  // --- 2. LazyColumn Virtualization, Recomposition Isolation & ScrollRestoreRequest Tests ---

  @Test
  fun longChapter500Blocks_lazyColumnMountsOnlyViewportItemsAndZeroTopLevelRecompositionsOnScroll() {
    val book = runBlocking { seedBookWithChapters("长章节虚拟化测试", chapterCount = 2, blocksPerChapter = 500) }
    val vm = createViewModel(debounceMs = 500L)
    runBlocking { openBookAndAwaitChapter(vm, book) }

    val lazyListState = LazyListState()
    val hostRecompositions = AtomicInteger(0)

    val startNanos = System.nanoTime()
    composeTestRule.setContent {
      ReaderLifeTheme {
        val activeBook by vm.activeBook.collectAsState()
        val currentBook = activeBook ?: book
        SideEffect { hostRecompositions.incrementAndGet() }
        ReaderScreen(
          viewModel = vm,
          book = currentBook,
          lazyListState = lazyListState
        )
      }
    }
    composeTestRule.waitForIdle()
    val initialFrameMs = (System.nanoTime() - startNanos) / 1_000_000.0

    val layoutInfo = lazyListState.layoutInfo
    assertEquals("Expected title + 500 blocks + footer = 502 items", 502, layoutInfo.totalItemsCount)
    assertTrue(
      "LazyColumn must mount only viewport blocks (found ${layoutInfo.visibleItemsInfo.size} of ${layoutInfo.totalItemsCount})",
      layoutInfo.visibleItemsInfo.size in 1..80 && layoutInfo.visibleItemsInfo.size < layoutInfo.totalItemsCount / 5
    )

    // Record recomposition baseline after initial settle, then scroll continuously
    val recompositionsBeforeScroll = hostRecompositions.get()
    runBlocking {
      repeat(15) {
        composeTestRule.runOnUiThread { }
        lazyListState.scrollBy(120f)
      }
    }
    composeTestRule.waitForIdle()

    val recompositionsDuringScroll = hostRecompositions.get() - recompositionsBeforeScroll
    assertEquals(
      "Scrolling LazyListState must trigger 0 top-level ReaderScreen recompositions",
      0,
      recompositionsDuringScroll
    )
    assertTrue("LazyListState should have scrolled forward", lazyListState.firstVisibleItemIndex > 0)
    println(
      "[Benchmark] 500-block chapter: mounted=${layoutInfo.visibleItemsInfo.size}/${layoutInfo.totalItemsCount} items, " +
        "initialCompositionMs=${"%.1f".format(initialFrameMs)}, scrollRecompositions=$recompositionsDuringScroll"
    )
  }

  @Test
  fun scrollReaderStatusBar_recomposesOnlyWhenIntegerBookProgressChanges() {
    val lazyListState = LazyListState()
    val statusBarRecompositions = AtomicInteger(0)
    val observedPercents = CopyOnWriteArrayList<Int>()

    composeTestRule.setContent {
      ReaderLifeTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          LazyColumn(state = lazyListState, modifier = Modifier.fillMaxSize()) {
            items(500) { idx ->
              Text(
                text = "Block $idx",
                modifier = Modifier
                  .fillMaxWidth()
                  .height(60.dp)
              )
            }
          }
          ScrollReaderStatusBar(
            lazyListState = lazyListState,
            currentChapterIndex = 0,
            totalChapters = 10,
            chapterTitle = "第一章",
            textColor = Color.Black,
            horizontalPadding = 16.dp,
            showTime = false,
            showBattery = false,
            showPage = true,
            showProgress = true,
            onProgressRecomposed = { pct ->
              statusBarRecompositions.incrementAndGet()
              observedPercents.add(pct)
            }
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    val initialRecomp = statusBarRecompositions.get()
    val initialPct = observedPercents.last()

    // Small scrolls within the same integer percentage (10 chapters => each chapter is 10%, so 1% = ~50 items)
    runBlocking {
      repeat(10) {
        lazyListState.scrollBy(5f)
      }
    }
    composeTestRule.waitForIdle()

    assertEquals(
      "Small scroll within same integer percent ($initialPct%) must not recompose ScrollReaderStatusBar",
      initialRecomp,
      statusBarRecompositions.get()
    )

    // Large scroll crossing multiple integer percent boundaries
    runBlocking {
      lazyListState.scrollToItem(250)
    }
    composeTestRule.waitForIdle()

    assertTrue(
      "Crossing integer percent boundary must update ScrollReaderStatusBar (observed=$observedPercents)",
      observedPercents.last() > initialPct
    )
    assertTrue(
      "ScrollReaderStatusBar should recompose once for the new integer percent",
      statusBarRecompositions.get() > initialRecomp
    )
  }

  @Test
  fun scrollRestoreRequest_restoresPersistedOffsetAndToEndAccurately() {
    val book = runBlocking { seedBookWithChapters("滚动恢复测试", chapterCount = 2, blocksPerChapter = 120) }
    val vm = createViewModel(debounceMs = 500L)
    runBlocking { openBookAndAwaitChapter(vm, book) }

    val lazyListState = LazyListState()
    composeTestRule.setContent {
      ReaderLifeTheme {
        val activeBook by vm.activeBook.collectAsState()
        ReaderScreen(
          viewModel = vm,
          book = activeBook ?: book,
          lazyListState = lazyListState
        )
      }
    }
    composeTestRule.waitForIdle()

    // 1. Restore a persisted integer pixel offset via jumpToChapter(0, targetOffset = 3500, scrollToEnd = false)
    vm.jumpToChapter(index = 0, targetOffset = 3500, scrollToEnd = false)
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()

    val restoredMetrics = computeScrollMetrics(lazyListState)
    assertTrue(
      "Restoring offset=3500 should move past top (firstVisible=${lazyListState.firstVisibleItemIndex}, offsetPx=${restoredMetrics.offsetPx})",
      lazyListState.firstVisibleItemIndex > 5 && restoredMetrics.offsetPx > 1500
    )

    // 2. Restore to end via ScrollRestoreRequest(toEnd = true)
    vm.jumpToChapter(index = 0, targetOffset = 0, scrollToEnd = true)
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()

    assertFalse(
      "ScrollRestoreRequest(toEnd = true) must scroll to the end of the chapter",
      lazyListState.canScrollForward
    )
    composeTestRule.onNodeWithTag("reader_next_chapter_button").assertExists()
  }
}
