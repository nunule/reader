package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.backup.RestoreMode
import com.example.data.AppDatabase
import com.example.data.BookEntity
import com.example.data.BookSummary
import com.example.data.DatabaseMigrations
import com.example.data.ReadingSessionEntity
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.preferences.UserProfile
import com.example.ui.components.BookCoverCache
import com.example.ui.components.BookCoverView
import com.example.ui.screens.calculateStats
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.ReaderViewModel
import com.example.viewmodel.StatsPeriod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class BookSummaryAndCoverCacheTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: AppDatabase

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
      .build()
    BookCoverCache.evictAll()
  }

  @After
  fun tearDown() {
    BookCoverCache.evictAll()
    database.close()
  }

  private fun createValidPngBytes(width: Int = 8, height: Int = 12, color: Int = 0xFF336699.toInt()): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(color)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun estimateRowPayloadBytes(book: BookEntity): Long {
    var bytes = 64L // primitive columns (Longs, Ints, Booleans)
    bytes += book.title.toByteArray().size
    bytes += book.author.toByteArray().size
    bytes += book.format.toByteArray().size
    bytes += book.coverColorHex.toByteArray().size
    bytes += book.coverPattern.toByteArray().size
    bytes += book.category.toByteArray().size
    bytes += (book.coverImageData?.size ?: 0)
    return bytes
  }

  private fun estimateSummaryPayloadBytes(summary: BookSummary): Long {
    var bytes = 65L // primitive columns + hasCoverImage boolean
    bytes += summary.title.toByteArray().size
    bytes += summary.author.toByteArray().size
    bytes += summary.format.toByteArray().size
    bytes += summary.coverColorHex.toByteArray().size
    bytes += summary.coverPattern.toByteArray().size
    bytes += summary.category.toByteArray().size
    return bytes
  }

  @Test
  fun `benchmark 50 books with 200KB covers confirms over 95 percent byte reduction`() = runBlocking {
    val dao = database.bookDao()
    val bookCount = 50
    val coverBlobSize = 200 * 1024 // 200 KB per book (~10 MB total)
    val coverBlob = ByteArray(coverBlobSize) { (it % 251).toByte() }

    val insertedIds = mutableListOf<Long>()
    val baseTime = 1_700_000_000_000L
    for (i in 0 until bookCount) {
      val id = dao.insertBook(
        BookEntity(
          title = "测试书目_$i",
          author = "作者_${i % 10}",
          format = "EPUB",
          coverColorHex = "#2B313B",
          coverPattern = "MINIMAL",
          coverImageData = coverBlob,
          totalCharacters = 120_000 + i * 100,
          currentChapterIndex = i % 5,
          currentScrollOffset = 250,
          createdAt = baseTime + i * 1000L,
          lastReadAt = baseTime + i * 2000L,
          category = "文学",
          isFavorite = i % 3 == 0,
          isPinned = i == 0
        )
      )
      insertedIds.add(id)
    }

    val iterations = 5
    var fullQueryTotalNanos = 0L
    var fullBytesPerUpdate = 0L

    // Before: getAllBooks() on every books table invalidation (e.g. reading progress update)
    for (iter in 0 until iterations) {
      dao.updateProgress(insertedIds[iter], chapterIndex = iter + 1, offset = 500 + iter, timestamp = baseTime + 500_000L + iter)
      val t0 = System.nanoTime()
      val fullRows = dao.getAllBooks().first()
      fullQueryTotalNanos += (System.nanoTime() - t0)
      assertEquals(bookCount, fullRows.size)
      fullBytesPerUpdate = fullRows.sumOf { estimateRowPayloadBytes(it) }
    }

    var summaryQueryTotalNanos = 0L
    var summaryBytesPerUpdate = 0L

    // After: getAllBookSummaries() on every books table invalidation
    for (iter in 0 until iterations) {
      dao.updateProgress(insertedIds[iter], chapterIndex = iter + 2, offset = 800 + iter, timestamp = baseTime + 600_000L + iter)
      val t0 = System.nanoTime()
      val summaries = dao.getAllBookSummaries().first()
      summaryQueryTotalNanos += (System.nanoTime() - t0)
      assertEquals(bookCount, summaries.size)
      assertTrue("All 50 summaries should report hasCoverImage = true", summaries.all { it.hasCoverImage })
      summaryBytesPerUpdate = summaries.sumOf { estimateSummaryPayloadBytes(it) }
    }

    val byteReductionPct = (1.0 - summaryBytesPerUpdate.toDouble() / fullBytesPerUpdate.toDouble()) * 100.0
    println(
      "50-Book Benchmark (200KB cover each): " +
        "getAllBooks avg=${fullQueryTotalNanos / iterations / 1_000_000.0}ms bytes/update=$fullBytesPerUpdate | " +
        "getAllBookSummaries avg=${summaryQueryTotalNanos / iterations / 1_000_000.0}ms bytes/update=$summaryBytesPerUpdate | " +
        "reduction=${"%.2f".format(byteReductionPct)}%"
    )

    assertTrue(
      "Expected >95% query payload byte reduction, actual was ${"%.2f".format(byteReductionPct)}%",
      byteReductionPct > 95.0
    )
    assertTrue(
      "Full query payload should exceed 10 MB for 50x200KB books",
      fullBytesPerUpdate >= bookCount.toLong() * coverBlobSize
    )
    assertTrue(
      "Summary query payload should be under 50 KB for 50 books",
      summaryBytesPerUpdate < 50 * 1024L
    )
  }

  @Test
  fun `getAllBookSummaries computes hasCoverImage accurately and excludes ByteArray fields`() = runBlocking {
    val dao = database.bookDao()
    val coverBytes = createValidPngBytes()

    val withCoverId = dao.insertBook(
      BookEntity(
        title = "有封面之书",
        author = "甲",
        coverImageData = coverBytes,
        lastReadAt = 3000L
      )
    )
    val nullCoverId = dao.insertBook(
      BookEntity(
        title = "无封面之书",
        author = "乙",
        coverImageData = null,
        lastReadAt = 2000L
      )
    )
    val emptyCoverId = dao.insertBook(
      BookEntity(
        title = "空封面之书",
        author = "丙",
        coverImageData = ByteArray(0),
        lastReadAt = 1000L
      )
    )

    // Verify BookSummary has no ByteArray fields for O(1) equality/hashCode
    val byteArrayFields = BookSummary::class.java.declaredFields.filter { it.type == ByteArray::class.java }
    assertTrue("BookSummary must not declare any ByteArray fields", byteArrayFields.isEmpty())

    val summaries = dao.getAllBookSummaries().first()
    assertEquals(3, summaries.size)
    assertEquals(withCoverId, summaries[0].id)
    assertTrue(summaries[0].hasCoverImage)
    assertEquals(nullCoverId, summaries[1].id)
    assertFalse(summaries[1].hasCoverImage)
    assertEquals(emptyCoverId, summaries[2].id)
    assertFalse(summaries[2].hasCoverImage)

    // Verify getBookCoverData fetches exact cover bytes on demand
    assertArrayEquals(coverBytes, dao.getBookCoverData(withCoverId))
    assertNull(dao.getBookCoverData(nullCoverId))
  }

  private fun waitForCondition(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(25)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
  }

  @Test
  fun `ReaderViewModel allBooks emits BookSummary and StatsScreen calculateStats works without cover blobs`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val appDb = AppDatabase.getDatabase(app)
    val dao = appDb.bookDao()
    val coverBytes = createValidPngBytes()
    val bookId = runBlocking(Dispatchers.IO) {
      dao.deleteAllBooks()
      dao.insertBook(
        BookEntity(
          title = "统计回归测试书",
          author = "林深",
          category = "科幻",
          coverImageData = coverBytes,
          currentChapterIndex = 2,
          lastReadAt = System.currentTimeMillis()
        )
      )
    }

    val viewModel = ReaderViewModel(app)
    val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val collectorJob = collectorScope.launch {
      viewModel.allBooks.collect { }
    }
    try {
      waitForCondition { viewModel.allBooks.value.any { it.id == bookId } }
      val emittedBooks = viewModel.allBooks.value
      val summary = emittedBooks.firstOrNull { it.id == bookId }
      assertNotNull("ReaderViewModel.allBooks should emit inserted BookSummary", summary)
      assertEquals("统计回归测试书", summary!!.title)
      assertTrue(summary.hasCoverImage)

      val now = System.currentTimeMillis()
      val sessions = listOf(
        ReadingSessionEntity(
          bookId = bookId,
          bookTitle = summary.title,
          startTimeMillis = now - 600_000L,
          endTimeMillis = now,
          durationSeconds = 600L,
          charactersRead = 4500
        )
      )
      val stats = calculateStats(
        sessions = sessions,
        period = StatsPeriod.TOTAL,
        allBooks = emittedBooks,
        chapterCounts = mapOf(bookId to 3)
      )
      assertEquals(1, stats.completedBooksCount)
      assertEquals(1, stats.distinctBooksCount)
      assertEquals(10, stats.totalMinutes)

      // Verify metadata edit preserves coverImageData in SQLite
      viewModel.saveBookMetadata(summary, "新书名", "新作者", "历史")
      var updatedEntity: BookEntity? = null
      waitForCondition {
        val candidate = runBlocking(Dispatchers.IO) { dao.getBookById(bookId) }
        if (candidate?.title == "新书名") {
          updatedEntity = candidate
          true
        } else {
          false
        }
      }
      assertNotNull(updatedEntity)
      assertEquals("新书名", updatedEntity?.title)
      assertArrayEquals("Metadata update must not wipe coverImageData", coverBytes, updatedEntity?.coverImageData)
    } finally {
      collectorJob.cancel()
      collectorScope.cancel()
      runBlocking(Dispatchers.IO) { dao.deleteBooksByIds(listOf(bookId)) }
    }
  }

  @Test
  fun `BookCoverCache evicts stale entries on saveCoverChanges deleteBook batchDelete and backup restore`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val appDb = AppDatabase.getDatabase(app)
    val dao = appDb.bookDao()

    val originalCover = createValidPngBytes(color = 0xFFAA2233.toInt())
    val updatedCover = createValidPngBytes(color = 0xFF22AA55.toInt())
    val bookId = runBlocking(Dispatchers.IO) {
      dao.deleteAllBooks()
      dao.insertBook(
        BookEntity(
          title = "缓存驱逐测试",
          author = "测试者",
          coverImageData = originalCover
        )
      )
    }

    val viewModel = ReaderViewModel(app)

    // Populate BookCoverCache via getOrLoad and verify off-main-thread execution
    val loaderCalls = AtomicInteger(0)
    val ranOffMainThread = AtomicBoolean(false)
    val loadedBitmap = runBlocking(Dispatchers.Default) {
      BookCoverCache.getOrLoad(bookId) {
        loaderCalls.incrementAndGet()
        ranOffMainThread.set(Looper.myLooper() != Looper.getMainLooper())
        viewModel.loadBookCoverData(bookId)
      }
    }
    assertNotNull(loadedBitmap)
    assertTrue("Cover decode/load must run off main thread", ranOffMainThread.get())
    assertEquals(1, loaderCalls.get())
    assertNotNull(BookCoverCache.get(bookId))

    // Second call hits cache without invoking loader
    val cachedBitmap = runBlocking(Dispatchers.Default) {
      BookCoverCache.getOrLoad(bookId) {
        loaderCalls.incrementAndGet()
        viewModel.loadBookCoverData(bookId)
      }
    }
    assertNotNull(cachedBitmap)
    assertEquals(1, loaderCalls.get())

    // 1. openCoverEditor loads full BookEntity and saveCoverChanges evicts cache
    val versionBeforeSave = BookCoverCache.invalidationVersion.value
    viewModel.openCoverEditor(bookId)
    waitForCondition { viewModel.editingCoverBook.value?.id == bookId }
    val editingBook = viewModel.editingCoverBook.value
    assertNotNull("openCoverEditor should load full BookEntity via getBookById", editingBook)
    assertArrayEquals(originalCover, editingBook?.coverImageData)

    viewModel.saveCoverChanges(
      colorHex = "#1E293B",
      pattern = "CLASSIC",
      customImageBytes = updatedCover,
      resetCustomImage = false
    )
    waitForCondition {
      BookCoverCache.invalidationVersion.value > versionBeforeSave && BookCoverCache.get(bookId) == null
    }
    assertNull("saveCoverChanges must evict stale cover from BookCoverCache", BookCoverCache.get(bookId))
    assertArrayEquals(updatedCover, runBlocking(Dispatchers.IO) { dao.getBookCoverData(bookId) })

    // 2. deleteBook evicts cache entry
    val dummyBmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()
    BookCoverCache.put(bookId, dummyBmp)
    assertNotNull(BookCoverCache.get(bookId))

    val summary = runBlocking(Dispatchers.IO) {
      dao.getAllBookSummaries().first().first { it.id == bookId }
    }
    val versionBeforeDelete = BookCoverCache.invalidationVersion.value
    viewModel.deleteBook(summary)
    waitForCondition {
      BookCoverCache.invalidationVersion.value > versionBeforeDelete && BookCoverCache.get(bookId) == null
    }
    assertNull("deleteBook must evict cover from BookCoverCache", BookCoverCache.get(bookId))

    // 3. batchDeleteSelectedBooks evicts cache entries
    val batchId = runBlocking(Dispatchers.IO) {
      dao.insertBook(BookEntity(title = "批量删除书", author = "作者", coverImageData = originalCover))
    }
    BookCoverCache.put(batchId, dummyBmp)
    assertNotNull(BookCoverCache.get(batchId))
    val versionBeforeBatch = BookCoverCache.invalidationVersion.value
    viewModel.enterSelectionMode(batchId)
    viewModel.batchDeleteSelectedBooks()
    waitForCondition {
      BookCoverCache.invalidationVersion.value > versionBeforeBatch && BookCoverCache.get(batchId) == null
    }
    assertNull("batchDeleteSelectedBooks must evict deleted book from BookCoverCache", BookCoverCache.get(batchId))

    // 4. Backup restore evicts all cached covers
    val restoredBookId = runBlocking(Dispatchers.IO) {
      dao.insertBook(
        BookEntity(title = "备份恢复书", author = "作者", coverImageData = originalCover)
      )
    }
    val backupBytes = ByteArrayOutputStream()
    runBlocking(Dispatchers.IO) {
      BackupManager.exportFullBackup(
        context = app,
        database = appDb,
        settings = ReaderSettings(),
        profile = UserProfile(),
        outputStream = backupBytes
      )
    }
    BookCoverCache.put(restoredBookId, dummyBmp)
    assertNotNull(BookCoverCache.get(restoredBookId))

    runBlocking(Dispatchers.IO) {
      BackupManager.restoreFullBackup(
        context = app,
        database = appDb,
        prefsManager = PreferencesManager(app),
        inputStream = ByteArrayInputStream(backupBytes.toByteArray()),
        mode = RestoreMode.REPLACE_ALL
      )
    }
    assertNull("Backup restore must evict all entries from BookCoverCache", BookCoverCache.get(restoredBookId))

    runBlocking(Dispatchers.IO) { dao.deleteAllBooks() }
  }

  @Test
  fun `BookCoverView falls back to editorial gradient when hasCoverImage is false without invoking loader`() {
    val loaderCalled = AtomicBoolean(false)
    val summaryWithoutCover = BookSummary(
      id = 42L,
      title = "挪威的森林",
      author = "村上春树",
      format = "EPUB",
      coverColorHex = "#1E824C",
      coverPattern = "CLASSIC",
      hasCoverImage = false
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        BookCoverView(
          book = summaryWithoutCover,
          loadCoverData = {
            loaderCalled.set(true)
            null
          }
        )
      }
    }

    composeTestRule.waitForIdle()
    assertFalse("loadCoverData must not be called when hasCoverImage is false", loaderCalled.get())
    composeTestRule.onNodeWithText("挪威的森林").assertIsDisplayed()
    composeTestRule.onNodeWithText("村上春树").assertIsDisplayed()
    composeTestRule.onNodeWithText("EPUB").assertIsDisplayed()
  }

  @Test
  fun `BookCoverView loads cover asynchronously off main thread when hasCoverImage is true`() {
    val coverBytes = createValidPngBytes(width = 16, height = 24)
    val ranOffMainThread = AtomicBoolean(false)
    val summaryWithCover = BookSummary(
      id = 99L,
      title = "三体",
      author = "刘慈欣",
      format = "EPUB",
      coverColorHex = "#1E293B",
      coverPattern = "MINIMAL",
      hasCoverImage = true
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        BookCoverView(
          book = summaryWithCover,
          loadCoverData = {
            ranOffMainThread.set(Looper.myLooper() != Looper.getMainLooper())
            coverBytes
          }
        )
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      BookCoverCache.get(99L) != null
    }
    composeTestRule.waitForIdle()

    assertTrue("BookCoverView must load and decode cover off the main thread", ranOffMainThread.get())
    composeTestRule.onNodeWithContentDescription("三体").assertIsDisplayed()
  }

  @Test
  fun `BookCoverCache downsamples high-res covers with power-of-two inSampleSize and cuts bitmap memory`() {
    assertEquals(1, BookCoverCache.calculateInSampleSize(16, 24, 300, 450))
    assertEquals(2, BookCoverCache.calculateInSampleSize(1200, 1800, 315, 456))
    assertEquals(4, BookCoverCache.calculateInSampleSize(1200, 1800, 300, 450))
    assertEquals(8, BookCoverCache.calculateInSampleSize(2400, 3600, 300, 450))
    assertEquals(1, BookCoverCache.calculateInSampleSize(0, 0, 300, 450))

    val highResWidth = 800
    val highResHeight = 1200
    val highResBytes = createValidPngBytes(width = highResWidth, height = highResHeight, color = 0xFF446688.toInt())
    val fullResBytesCount = highResWidth.toLong() * highResHeight.toLong() * 4L

    val cacheKey = BookCoverCache.buildContentCacheKey(
      bookId = 101L,
      bytes = highResBytes,
      targetWidthPx = 200,
      targetHeightPx = 300
    )
    val decoded = BookCoverCache.decodeCoverBitmap(
      cacheKey = cacheKey,
      bytes = highResBytes,
      targetWidthPx = 200,
      targetHeightPx = 300
    )
    assertNotNull(decoded)
    decoded!!

    assertTrue("Decoded width (${decoded.width}) should be downsampled below $highResWidth", decoded.width <= 400)
    assertTrue("Decoded height (${decoded.height}) should be downsampled below $highResHeight", decoded.height <= 600)
    val decodedBytesCount = decoded.width.toLong() * decoded.height.toLong() * 4L
    assertTrue(
      "Downsampled bitmap bytes ($decodedBytesCount) should be at most 25% of full-res ($fullResBytesCount)",
      decodedBytesCount <= fullResBytesCount / 4L
    )
  }

  @Test
  fun `BookCoverCache hits across fresh ByteArray copies misses on changed bytes and ignores corrupt data`() {
    val coverA1 = createValidPngBytes(width = 32, height = 48, color = 0xFF112233.toInt())
    val coverA2 = coverA1.copyOf() // distinct JVM reference, identical content
    val coverB = createValidPngBytes(width = 32, height = 48, color = 0xFF994422.toInt())

    val keyA1 = BookCoverCache.buildContentCacheKey(bookId = 7L, bytes = coverA1, targetWidthPx = 200, targetHeightPx = 300)
    val keyA2 = BookCoverCache.buildContentCacheKey(bookId = 7L, bytes = coverA2, targetWidthPx = 200, targetHeightPx = 300)
    val keyB = BookCoverCache.buildContentCacheKey(bookId = 7L, bytes = coverB, targetWidthPx = 200, targetHeightPx = 300)

    assertEquals("Fresh ByteArray copy with identical bytes must produce same cache key", keyA1, keyA2)
    assertNotEquals("Modified cover bytes for same bookId must produce different cache key", keyA1, keyB)

    val firstDecoded = BookCoverCache.decodeCoverBitmap(keyA1, coverA1, 200, 300)
    assertNotNull(firstDecoded)
    val secondDecoded = BookCoverCache.decodeCoverBitmap(keyA2, coverA2, 200, 300)
    assertSame("Identical bytes in a fresh ByteArray must hit the cached ImageBitmap", firstDecoded, secondDecoded)

    assertNull("Changed cover bytes must miss cache before decode", BookCoverCache.getCached(keyB))
    val updatedDecoded = BookCoverCache.decodeCoverBitmap(keyB, coverB, 200, 300)
    assertNotNull(updatedDecoded)
    assertNotEquals(firstDecoded, updatedDecoded)

    // Evicting bookId must also clear content-keyed entries for that bookId
    BookCoverCache.evict(7L)
    assertNull(BookCoverCache.getCached(keyA1))
    assertNull(BookCoverCache.getCached(keyB))

    // Empty bytes and failing loaders must return null without caching failures
    assertNull(BookCoverCache.decodeCoverBitmap("empty-key", ByteArray(0), 200, 300))
    assertNull(BookCoverCache.getCached("empty-key"))
    val failedLoad = runBlocking(Dispatchers.Default) {
      BookCoverCache.getOrLoad(8L) { throw IllegalStateException("Simulated corrupt stream") }
    }
    assertNull(failedLoad)
    assertNull(BookCoverCache.get(8L))
  }

  @Test
  fun `BookCoverView BookEntity overload decodes downsampled cover off main thread and caches by content`() {
    val coverBytes = createValidPngBytes(width = 640, height = 960, color = 0xFF225588.toInt())
    var entity by mutableStateOf(
      BookEntity(
        id = 77L,
        title = "百年孤独",
        author = "加西亚·马尔克斯",
        format = "EPUB",
        coverColorHex = "#1E293B",
        coverPattern = "CLASSIC",
        coverImageData = coverBytes
      )
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        BookCoverView(
          book = entity,
          width = 105.dp,
          height = 152.dp
        )
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      BookCoverCache.size() > 0
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithContentDescription("百年孤独").assertIsDisplayed()

    val sizeAfterFirstLoad = BookCoverCache.size()
    // Re-emit BookEntity with a fresh ByteArray copy of identical bytes -> must reuse existing cache entry
    entity = entity.copy(coverImageData = coverBytes.copyOf())
    composeTestRule.waitForIdle()
    assertEquals(sizeAfterFirstLoad, BookCoverCache.size())
    composeTestRule.onNodeWithContentDescription("百年孤独").assertIsDisplayed()
  }

  @Test
  fun `BookCoverCache downsamples high-res cover safely without evicting cached covers`() {
    // Pre-populate cache with a normal cover
    val normalCover = createValidPngBytes(width = 160, height = 240, color = 0xFF336699.toInt())
    val normalKey = BookCoverCache.buildContentCacheKey(101L, normalCover, 200, 300)
    assertNotNull(BookCoverCache.decodeCoverBitmap(normalKey, normalCover, 200, 300))

    // Large 2048x2048 PNG cover should be decoded with inJustDecodeBounds downsampling
    val largeCover = createValidPngBytes(width = 2048, height = 2048, color = 0xFF884422.toInt())
    val largeKey = BookCoverCache.buildContentCacheKey(102L, largeCover, 200, 300)
    val decoded = BookCoverCache.decodeCoverBitmap(largeKey, largeCover, 200, 300)
    assertNotNull("Large cover should decode safely via downsampling", decoded)
    assertTrue("Decoded cover width should be bounded (got ${decoded!!.width})", decoded.width <= 1024)
    assertTrue("Decoded cover height should be bounded (got ${decoded.height})", decoded.height <= 1024)
    assertNotNull("Existing cached cover must not be evicted by downsampled large cover", BookCoverCache.getCached(normalKey))
  }

  @Test
  fun `watermark safe decode and backup image sanitization downsample oversized images`() {
    val largeWatermarkBytes = createValidPngBytes(width = 2048, height = 2048, color = 0xFF4477AA.toInt())
    val wmFile = java.io.File(context.cacheDir, "test_large_watermark_${System.nanoTime()}.png")
    try {
      wmFile.writeBytes(largeWatermarkBytes)
      val decodedWm = com.example.ui.screens.decodeWatermarkBitmapSafely(
        filePath = wmFile.absolutePath,
        maxDimPx = 960
      )
      assertNotNull("Large watermark should decode via downsampling", decodedWm)
      assertTrue("Watermark width must be downsampled (got ${decodedWm!!.width})", decodedWm.width <= 1024)
      assertTrue("Watermark height must be downsampled (got ${decodedWm.height})", decodedWm.height <= 1024)
    } finally {
      wmFile.delete()
    }

    // BackupManager.sanitizeRestoredImageBytes downsamples oversized images to maxDimPx
    val sanitized = com.example.backup.BackupManager.sanitizeRestoredImageBytes(
      rawBytes = largeWatermarkBytes,
      maxDimPx = 640
    )
    assertNotNull("Oversized valid image should be downsampled, not dropped", sanitized)
    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(sanitized!!, 0, sanitized.size, opts)
    assertTrue("Sanitized width must be <= 640 (got ${opts.outWidth})", opts.outWidth in 1..640)
    assertTrue("Sanitized height must be <= 640 (got ${opts.outHeight})", opts.outHeight in 1..640)
  }

  @Test
  fun `font import pre-validates magic header and enforces 32 MB stream cap without leaving files on disk`() {
    val tempDir = java.io.File(context.cacheDir, "font_sec_test_${System.nanoTime()}").apply { mkdirs() }
    try {
      // 1. Invalid magic header is rejected before creating destination file
      val badDest = java.io.File(tempDir, "bad_font.ttf")
      val badError = com.example.viewmodel.ReaderViewModel.copyAndValidateFontStream(
        input = java.io.ByteArrayInputStream("NOT_A_FONT_HEADER_PAYLOAD".toByteArray()),
        destFile = badDest,
        maxBytes = 1024L
      )
      assertNotNull("Invalid font header must return error", badError)
      assertFalse("Destination file must not exist after rejected header", badDest.exists())

      // 2. Valid TTF header exceeding byte cap is rejected and cleaned up
      val oversizedDest = java.io.File(tempDir, "oversized_font.ttf")
      val oversizedBytes = ByteArray(2048)
      oversizedBytes[0] = 0x00; oversizedBytes[1] = 0x01; oversizedBytes[2] = 0x00; oversizedBytes[3] = 0x00
      val oversizedError = com.example.viewmodel.ReaderViewModel.copyAndValidateFontStream(
        input = java.io.ByteArrayInputStream(oversizedBytes),
        destFile = oversizedDest,
        maxBytes = 1024L
      )
      assertNotNull("Oversized font stream must return error", oversizedError)
      assertFalse("Partial file must be deleted on size overflow", oversizedDest.exists())

      // 3. Valid OTF header within byte cap succeeds
      val validDest = java.io.File(tempDir, "valid_font.otf")
      val validBytes = byteArrayOf('O'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 'O'.code.toByte(), 1, 2, 3, 4)
      val validError = com.example.viewmodel.ReaderViewModel.copyAndValidateFontStream(
        input = java.io.ByteArrayInputStream(validBytes),
        destFile = validDest,
        maxBytes = 1024L
      )
      assertNull("Valid OTF stream within cap must succeed (got $validError)", validError)
      assertTrue("Valid font file should exist on disk", validDest.exists())
      assertArrayEquals(validBytes, validDest.readBytes())
    } finally {
      tempDir.deleteRecursively()
    }
  }
}
