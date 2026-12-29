package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.BookDao
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.ChapterSummary
import com.example.preferences.ChineseConversionMode
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.ChineseScriptConverter
import com.example.ui.components.extractComicPages
import com.example.viewmodel.BookSearchHit
import com.example.viewmodel.ReaderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.system.measureNanoTime

/**
 * Verifies lightweight chapter metadata loading, bounded 3-chapter active window,
 * adjacent chapter preloading, rapid jump cancellation, comic book preservation,
 * batched in-book search hit parity, and 500-chapter open-time memory/latency benchmark.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChapterWindowLoadingTest {

  private lateinit var app: Application
  private lateinit var db: AppDatabase
  private lateinit var recordingDao: RecordingBookDao
  private val createdViewModels = mutableListOf<ReaderViewModel>()

  @Before
  fun setUp() {
    Dispatchers.setMain(Dispatchers.Unconfined)
    app = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    recordingDao = RecordingBookDao(db.bookDao())
  }

  @After
  fun tearDown() {
    createdViewModels.forEach { vm ->
      vm.closeReader()
    }
    createdViewModels.clear()
    Thread.sleep(50)
    db.close()
    Dispatchers.resetMain()
  }

  private fun createViewModel(): ReaderViewModel {
    return ReaderViewModel(
      application = app,
      db = db,
      bookDao = recordingDao,
      ioDispatcher = Dispatchers.IO,
      defaultDispatcher = Dispatchers.Default,
      seedSampleBooksOnInit = false
    ).also { createdViewModels.add(it) }
  }

  private suspend fun seedTextBook(
    chapterCount: Int,
    bytesPerChapter: Int = 512,
    initialChapterIndex: Int = 0,
    contentBuilder: ((Int) -> String)? = null
  ): BookEntity {
    val bookId = db.bookDao().insertBook(
      BookEntity(
        title = "长篇测试小说",
        author = "测试作者",
        format = "TXT",
        totalCharacters = chapterCount * bytesPerChapter,
        currentChapterIndex = initialChapterIndex,
        currentScrollOffset = 0
      )
    )
    val baseBody = "A".repeat(bytesPerChapter)
    val chapters = (0 until chapterCount).map { idx ->
      val body = contentBuilder?.invoke(idx) ?: "Chapter-$idx:$baseBody".take(bytesPerChapter)
      ChapterEntity(
        bookId = bookId,
        chapterIndex = idx,
        title = "第${idx + 1}章 标题$idx",
        content = body,
        characterCount = body.length
      )
    }
    chapters.chunked(200).forEach { db.bookDao().insertChapters(it) }
    return db.bookDao().getBookById(bookId)!!
  }

  private suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    withTimeout(timeoutMs) {
      while (!predicate()) {
        delay(10)
      }
    }
  }

  @Test
  fun `openBook on 500-chapter text book uses getChapterSummariesForBook and retains at most 3 full chapters`() = runBlocking {
    val book = seedTextBook(chapterCount = 500, bytesPerChapter = 5 * 1024, initialChapterIndex = 120)
    val vm = createViewModel()
    recordingDao.resetCounters()

    vm.openBook(book)
    awaitCondition { vm.activeChapter.value?.chapterIndex == 120 }

    // Regression assertions: never call getChaptersForBook or getChaptersForBookOnce for a text book
    assertEquals("openBook for text book must NOT call getChaptersForBook", 0, recordingDao.getChaptersForBookCalls.get())
    assertEquals("openBook for text book must NOT call getChaptersForBookOnce", 0, recordingDao.getChaptersForBookOnceCalls.get())
    assertTrue("openBook must call getChapterSummariesForBook", recordingDao.getChapterSummariesForBookCalls.get() >= 1)

    // Metadata list has all 500 chapters
    assertEquals(500, vm.activeBookChapters.value.size)
    assertEquals("第121章 标题120", vm.activeBookChapters.value[120].title)

    // Active window retains at most 3 full ChapterEntity rows: 119, 120, 121
    val window = vm.activeChapterWindow.value
    assertTrue("Window must hold at most 3 full chapters, found ${window.size}", window.size <= 3)
    assertEquals(setOf(119, 120, 121), window.keys)
    assertEquals(119, vm.previousChapter.value?.chapterIndex)
    assertEquals(120, vm.activeChapter.value?.chapterIndex)
    assertEquals(121, vm.nextChapter.value?.chapterIndex)
    assertTrue("Text book must not populate activeComicChapters", vm.activeComicChapters.value.isEmpty())

    vm.closeReader()
    assertTrue(vm.activeChapterWindow.value.isEmpty())
    assertNull(vm.activeChapter.value)
    assertNull(vm.previousChapter.value)
    assertNull(vm.nextChapter.value)
  }

  @Test
  fun `adjacent chapter preloading works across nextChapter previousChapter and boundaries`() = runBlocking {
    val book = seedTextBook(chapterCount = 10, bytesPerChapter = 256, initialChapterIndex = 0)
    val vm = createViewModel()

    vm.openBook(book)
    awaitCondition { vm.activeChapter.value?.chapterIndex == 0 }

    // Boundary: chapter 0
    assertNull(vm.previousChapter.value)
    assertEquals(0, vm.activeChapter.value?.chapterIndex)
    assertEquals(1, vm.nextChapter.value?.chapterIndex)
    assertEquals(setOf(0, 1), vm.activeChapterWindow.value.keys)

    // Transition to chapter 1 (preloaded!) -> should immediately switch active to 1 and preload 2
    vm.nextChapter()
    assertEquals("Preloaded next chapter should activate immediately", 1, vm.activeChapter.value?.chapterIndex)
    awaitCondition { vm.nextChapter.value?.chapterIndex == 2 }
    assertEquals(0, vm.previousChapter.value?.chapterIndex)
    assertEquals(1, vm.activeChapter.value?.chapterIndex)
    assertEquals(2, vm.nextChapter.value?.chapterIndex)
    assertEquals(setOf(0, 1, 2), vm.activeChapterWindow.value.keys)

    // Transition back to chapter 0 via previousChapter()
    vm.previousChapter(scrollToEnd = true)
    assertEquals(0, vm.activeChapter.value?.chapterIndex)
    assertNull(vm.previousChapter.value)
    assertEquals(1, vm.nextChapter.value?.chapterIndex)
    assertEquals(setOf(0, 1), vm.activeChapterWindow.value.keys)

    // Jump to last chapter (9) -> boundary check
    vm.jumpToChapter(9)
    awaitCondition { vm.activeChapter.value?.chapterIndex == 9 }
    assertEquals(8, vm.previousChapter.value?.chapterIndex)
    assertEquals(9, vm.activeChapter.value?.chapterIndex)
    assertNull(vm.nextChapter.value)
    assertEquals(setOf(8, 9), vm.activeChapterWindow.value.keys)

    vm.closeReader()
  }

  @Test
  fun `rapid jumpToChapter calls cancel superseded loads and settle on final target`() = runBlocking {
    val book = seedTextBook(chapterCount = 100, bytesPerChapter = 256, initialChapterIndex = 0)
    val vm = createViewModel()

    vm.openBook(book)
    awaitCondition { vm.activeChapter.value?.chapterIndex == 0 }

    val cancelledCount = AtomicInteger(0)
    recordingDao.rangeQueryDelayMs = 80L
    recordingDao.onRangeQueryCancelled = { cancelledCount.incrementAndGet() }

    // Simulate rapid scrubbing across distant chapters
    vm.jumpToChapter(20)
    delay(15)
    vm.jumpToChapter(55)
    delay(15)
    vm.jumpToChapter(88)

    awaitCondition(timeoutMs = 5_000L) {
      vm.activeChapter.value?.chapterIndex == 88 &&
        vm.previousChapter.value?.chapterIndex == 87 &&
        vm.nextChapter.value?.chapterIndex == 89
    }

    assertTrue("Superseded rapid jump loads must be cancelled", cancelledCount.get() >= 1)
    assertEquals(88, vm.activeChapter.value?.chapterIndex)
    assertEquals(setOf(87, 88, 89), vm.activeChapterWindow.value.keys)
    assertTrue(vm.activeChapterWindow.value.size <= 3)

    vm.closeReader()
  }

  @Test
  fun `comic book openBook loads comic chapters and preserves extractComicPages`() = runBlocking {
    val comicId = db.bookDao().insertBook(
      BookEntity(
        title = "测试漫画",
        author = "画师",
        format = "CBZ_COMIC",
        totalCharacters = 0,
        currentChapterIndex = 0,
        currentScrollOffset = 0
      )
    )
    db.bookDao().insertChapters(
      listOf(
        ChapterEntity(bookId = comicId, chapterIndex = 0, title = "第1页", content = "[[IMG:/tmp/p1.png|P1]]", characterCount = 0),
        ChapterEntity(bookId = comicId, chapterIndex = 1, title = "第2页", content = "[[IMG:/tmp/p2.png|P2]]", characterCount = 0),
        ChapterEntity(bookId = comicId, chapterIndex = 2, title = "第3页", content = "[[PDF:/tmp/c.pdf|0]]", characterCount = 0)
      )
    )
    val comicBook = db.bookDao().getBookById(comicId)!!
    val vm = createViewModel()
    recordingDao.resetCounters()

    vm.openBook(comicBook)
    awaitCondition { vm.activeComicChapters.value.size == 3 }

    assertEquals(3, vm.activeBookChapters.value.size)
    assertEquals(3, vm.activeComicChapters.value.size)
    val pages = extractComicPages(vm.activeComicChapters.value)
    assertEquals(3, pages.size)
    assertEquals(0, pages[0].chapterIndex)
    assertEquals(1, pages[1].chapterIndex)
    assertEquals(2, pages[2].chapterIndex)

    vm.jumpToChapter(2)
    assertEquals(2, vm.activeChapter.value?.chapterIndex)
    vm.saveComicProgress(chapterIndex = 1, pageInChapter = 0, ratio = 0.5f)
    assertEquals(1, vm.activeChapter.value?.chapterIndex)

    vm.closeReader()
    assertTrue(vm.activeComicChapters.value.isEmpty())
  }

  @Test
  fun `searchInActiveBook streams chapters in bounded batches and matches baseline hit parity`() = runBlocking {
    val chapterCount = 65
    val book = seedTextBook(chapterCount = chapterCount, bytesPerChapter = 300) { idx ->
      val imgMarker = if (idx % 5 == 0) "[[IMG:/tmp/pic_$idx.png|图$idx]]\n" else ""
      val keywordBlock = when {
        idx % 3 == 0 -> "星河之下，青锋出鞘。第${idx}节再现星河光芒。"
        idx % 7 == 0 -> "遠方傳來星河的低語。"
        else -> "平静的日常段落内容，没有任何目标词。"
      }
      "${imgMarker}前文铺垫内容。$keywordBlock 后文收束内容。"
    }
    val allChapters = db.bookDao().getChaptersForBookOnce(book.id)

    val vm = createViewModel()
    vm.openBook(book)
    awaitCondition { vm.activeChapter.value?.chapterIndex == 0 }
    recordingDao.resetCounters()

    val actualHits = vm.searchInActiveBook("星河")
    val expectedHits = baselineSearch(allChapters, "星河", ChineseConversionMode.ORIGINAL)

    assertEquals("Batched search must match baseline hit list exactly", expectedHits, actualHits)
    assertTrue("Expected non-empty hits", actualHits.isNotEmpty())
    assertEquals("searchInActiveBook must not call getChaptersForBookOnce", 0, recordingDao.getChaptersForBookOnceCalls.get())
    assertTrue("searchInActiveBook must query SQLite in multiple bounded batches", recordingDao.rangeQueries.size >= 4)
    recordingDao.rangeQueries.forEach { (start, end) ->
      assertTrue("Each search batch must be bounded (<= 20 chapters), got $start..$end", (end - start + 1) <= 20)
    }

    // Verify maxHits = 200 cap parity
    val denseBook = seedTextBook(chapterCount = 50, bytesPerChapter = 200) { _ ->
      "目标词 ".repeat(10)
    }
    val denseChapters = db.bookDao().getChaptersForBookOnce(denseBook.id)
    vm.openBook(denseBook)
    awaitCondition { vm.activeBook.value?.id == denseBook.id && vm.activeChapter.value?.chapterIndex == 0 }
    val cappedActual = vm.searchInActiveBook("目标词")
    val cappedExpected = baselineSearch(denseChapters, "目标词", ChineseConversionMode.ORIGINAL)
    assertEquals(200, cappedActual.size)
    assertEquals(cappedExpected, cappedActual)

    vm.closeReader()
  }

  @Test
  fun `benchmark 500-chapter book open reduces bytes loaded from 2_5MB to under 50KB plus 3 chapters and lowers latency`() = runBlocking {
    val chapterCount = 500
    val chapterBytes = 5 * 1024 // 5 KB per chapter -> ~2.5 MB total
    val book = seedTextBook(
      chapterCount = chapterCount,
      bytesPerChapter = chapterBytes,
      initialChapterIndex = 250
    )

    // Warm up SQLite page cache so timing comparison is fair
    db.bookDao().getChaptersForBookOnce(book.id)
    db.bookDao().getChapterSummariesForBook(book.id).first()

    // Measure baseline: SELECT * FROM chapters (getChaptersForBook)
    val baselineRuns = 5
    var baselineBytes = 0L
    var baselineTotalNanos = 0L
    repeat(baselineRuns) {
      recordingDao.resetCounters()
      baselineTotalNanos += measureNanoTime {
        val all = recordingDao.getChaptersForBook(book.id).first()
        assertEquals(chapterCount, all.size)
      }
      baselineBytes = recordingDao.fullEntityBytesLoaded.get()
    }
    val baselineAvgMs = (baselineTotalNanos / baselineRuns) / 1_000_000.0

    // Measure optimized: metadata list + 3-chapter active window via ReaderViewModel.openBook
    val vm = createViewModel()
    var optimizedMetadataBytes = 0L
    var optimizedWindowBytes = 0L
    var optimizedTotalNanos = 0L
    repeat(baselineRuns) {
      recordingDao.resetCounters()
      optimizedTotalNanos += measureNanoTime {
        vm.openBook(book)
        vm.activeChapter.first { it?.chapterIndex == 250 }
      }
      assertEquals(chapterCount, vm.activeBookChapters.value.size)
      optimizedMetadataBytes = recordingDao.summaryBytesLoaded.get()
      optimizedWindowBytes = recordingDao.rangeEntityBytesLoaded.get()
      assertEquals(0, recordingDao.getChaptersForBookCalls.get())
      assertTrue(vm.activeChapterWindow.value.size <= 3)
      vm.closeReader()
    }
    val optimizedAvgMs = (optimizedTotalNanos / baselineRuns) / 1_000_000.0
    val optimizedTotalBytes = optimizedMetadataBytes + optimizedWindowBytes

    println(
      "BENCHMARK 500-chapter book (5 KB/chapter): " +
        "baseline=${baselineBytes}B (${String.format("%.2f", baselineAvgMs)}ms) vs " +
        "optimized=${optimizedTotalBytes}B (metadata=${optimizedMetadataBytes}B + 3-chapter window=${optimizedWindowBytes}B, " +
        "${String.format("%.2f", optimizedAvgMs)}ms)"
    )

    assertTrue("Baseline should load ~2.5 MB (>= 2,500,000 B), got $baselineBytes", baselineBytes >= 2_500_000L)
    assertTrue("Metadata bytes loaded should be under 50 KB (< 50,000 B), got $optimizedMetadataBytes", optimizedMetadataBytes < 50_000L)
    assertTrue("Window bytes loaded should be ~3 chapters (< 20,000 B), got $optimizedWindowBytes", optimizedWindowBytes < 20_000L)
    assertTrue("Total optimized open bytes must be < 50 KB + 3 chapters, got $optimizedTotalBytes", optimizedTotalBytes < 50_000L + 3 * 6_000L)
    assertTrue(
      "Optimized open latency (${String.format("%.2f", optimizedAvgMs)}ms) should be lower than baseline (${String.format("%.2f", baselineAvgMs)}ms)",
      optimizedAvgMs < baselineAvgMs
    )
  }

  private fun baselineSearch(
    chapters: List<ChapterEntity>,
    rawQuery: String,
    convMode: ChineseConversionMode
  ): List<BookSearchHit> {
    val query = rawQuery.trim()
    if (query.isEmpty()) return emptyList()
    val queryConverted = ChineseScriptConverter.convert(query, convMode)
    val querySimp = ChineseScriptConverter.convert(query, ChineseConversionMode.TO_SIMPLIFIED)
    val hits = mutableListOf<BookSearchHit>()
    val maxHits = 200
    for (ch in chapters) {
      if (hits.size >= maxHits) break
      val plain = ChapterContentEngine.stripImageMarkers(ch.content)
      if (plain.isBlank()) continue
      val displayText = ChineseScriptConverter.convert(plain, convMode)
      val displayTitle = ChineseScriptConverter.convert(ch.title, convMode)
      val searchTarget = if (convMode == ChineseConversionMode.ORIGINAL) plain else displayText
      var searchPos = 0
      while (hits.size < maxHits) {
        var foundIdx = searchTarget.indexOf(queryConverted, startIndex = searchPos, ignoreCase = true)
        var effectiveLen = queryConverted.length
        if (foundIdx < 0 && querySimp != queryConverted) {
          val simpText = ChineseScriptConverter.convert(plain, ChineseConversionMode.TO_SIMPLIFIED)
          foundIdx = simpText.indexOf(querySimp, startIndex = searchPos, ignoreCase = true)
          effectiveLen = querySimp.length
        }
        if (foundIdx < 0) break
        val snipStart = (foundIdx - 22).coerceAtLeast(0)
        val snipEnd = (foundIdx + effectiveLen + 38).coerceAtMost(displayText.length)
        val prefix = if (snipStart > 0) "…" else ""
        val suffix = if (snipEnd < displayText.length) "…" else ""
        val snippetBody = displayText.substring(snipStart, snipEnd).replace('\n', ' ')
        val snippet = "$prefix$snippetBody$suffix"
        val matchStartInSnippet = prefix.length + (foundIdx - snipStart)
        hits.add(
          BookSearchHit(
            chapterIndex = ch.chapterIndex,
            chapterTitle = displayTitle,
            charOffset = foundIdx,
            snippet = snippet,
            matchStartInSnippet = matchStartInSnippet,
            matchLength = effectiveLen.coerceAtMost((snippet.length - matchStartInSnippet).coerceAtLeast(0))
          )
        )
        searchPos = foundIdx + effectiveLen.coerceAtLeast(1)
      }
    }
    return hits
  }

  private class RecordingBookDao(private val delegate: BookDao) : BookDao by delegate {
    val getChaptersForBookCalls = AtomicInteger(0)
    val getChaptersForBookOnceCalls = AtomicInteger(0)
    val getChapterSummariesForBookCalls = AtomicInteger(0)
    val rangeQueries = CopyOnWriteArrayList<Pair<Int, Int>>()

    val fullEntityBytesLoaded = AtomicLong(0)
    val summaryBytesLoaded = AtomicLong(0)
    val rangeEntityBytesLoaded = AtomicLong(0)

    @Volatile
    var rangeQueryDelayMs: Long = 0L

    @Volatile
    var onRangeQueryCancelled: (() -> Unit)? = null

    fun resetCounters() {
      getChaptersForBookCalls.set(0)
      getChaptersForBookOnceCalls.set(0)
      getChapterSummariesForBookCalls.set(0)
      rangeQueries.clear()
      fullEntityBytesLoaded.set(0)
      summaryBytesLoaded.set(0)
      rangeEntityBytesLoaded.set(0)
      rangeQueryDelayMs = 0L
      onRangeQueryCancelled = null
    }

    override fun getChaptersForBook(bookId: Long): Flow<List<ChapterEntity>> {
      getChaptersForBookCalls.incrementAndGet()
      return delegate.getChaptersForBook(bookId).onEach { list ->
        fullEntityBytesLoaded.addAndGet(estimateEntitiesBytes(list))
      }
    }

    override suspend fun getChaptersForBookOnce(bookId: Long): List<ChapterEntity> {
      getChaptersForBookOnceCalls.incrementAndGet()
      val list = delegate.getChaptersForBookOnce(bookId)
      fullEntityBytesLoaded.addAndGet(estimateEntitiesBytes(list))
      return list
    }

    override fun getChapterSummariesForBook(bookId: Long): Flow<List<ChapterSummary>> {
      getChapterSummariesForBookCalls.incrementAndGet()
      return delegate.getChapterSummariesForBook(bookId).onEach { list ->
        summaryBytesLoaded.addAndGet(estimateSummariesBytes(list))
      }
    }

    override suspend fun getChaptersInRange(bookId: Long, startIndex: Int, endIndex: Int): List<ChapterEntity> {
      rangeQueries.add(startIndex to endIndex)
      val delayMs = rangeQueryDelayMs
      if (delayMs > 0L) {
        try {
          delay(delayMs)
        } catch (e: kotlinx.coroutines.CancellationException) {
          onRangeQueryCancelled?.invoke()
          throw e
        }
      }
      val list = delegate.getChaptersInRange(bookId, startIndex, endIndex)
      rangeEntityBytesLoaded.addAndGet(estimateEntitiesBytes(list))
      return list
    }

    private fun estimateEntitiesBytes(list: List<ChapterEntity>): Long =
      list.sumOf { ch ->
        24L + ch.title.toByteArray(Charsets.UTF_8).size + ch.content.toByteArray(Charsets.UTF_8).size
      }

    private fun estimateSummariesBytes(list: List<ChapterSummary>): Long =
      list.sumOf { s ->
        24L + s.title.toByteArray(Charsets.UTF_8).size
      }
  }
}
