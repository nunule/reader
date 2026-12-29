package com.example.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import com.example.reader.engine.PagePaginator
import com.example.reader.engine.ReaderPage
import com.example.reader.engine.StyledReaderBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Immutable layout metrics that determine exact pagination output.
 */
internal data class PaginationLayoutMetrics(
  val titleStyle: TextStyle,
  val bodyStyle: TextStyle,
  val maxWidthPx: Int,
  val maxHeightPx: Int,
  val titleBottomSpacingPx: Int,
  val imageVerticalPaddingPx: Int,
  val captionReservePx: Int,
  val linkRowHeightPx: Int,
  val paragraphSpacingPx: Int
)

/**
 * Cache key uniquely identifying a chapter's paginated pages under a specific layout configuration.
 *
 * When [styledBlocks] is non-null, [renderedContent] is normalized to null so pre-paginated
 * adjacent chapters (which only supply styled blocks) produce the exact same cache key when they
 * become the active chapter.
 */
internal data class ChapterPaginationKey(
  val title: String,
  val styledBlocks: List<StyledReaderBlock>?,
  val renderedContent: AnnotatedString?,
  val metrics: PaginationLayoutMetrics
) {
  companion object {
    fun create(
      title: String,
      styledBlocks: List<StyledReaderBlock>?,
      renderedContent: AnnotatedString?,
      metrics: PaginationLayoutMetrics
    ): ChapterPaginationKey {
      return ChapterPaginationKey(
        title = title,
        styledBlocks = styledBlocks,
        renderedContent = if (styledBlocks != null) null else renderedContent,
        metrics = metrics
      )
    }
  }
}

/**
 * Thread-safe bounded LRU cache storing paginated [ReaderPage] lists keyed by chapter content,
 * title, and layout metrics so cross-chapter turns reuse pre-paginated chapters without re-work.
 */
internal class ChapterPageCache(
  val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
  init {
    require(maxEntries > 0) { "maxEntries must be positive, was $maxEntries" }
  }

  private val lock = Any()
  private val entries = object : LinkedHashMap<ChapterPaginationKey, List<ReaderPage>>(
    maxEntries + 1,
    0.75f,
    true
  ) {
    override fun removeEldestEntry(
      eldest: MutableMap.MutableEntry<ChapterPaginationKey, List<ReaderPage>>?
    ): Boolean = size > maxEntries
  }

  fun get(key: ChapterPaginationKey): List<ReaderPage>? = synchronized(lock) {
    entries[key]
  }

  fun put(key: ChapterPaginationKey, pages: List<ReaderPage>) {
    synchronized(lock) {
      entries[key] = pages
    }
  }

  fun size(): Int = synchronized(lock) {
    entries.size
  }

  fun clear() {
    synchronized(lock) {
      entries.clear()
    }
  }

  companion object {
    const val DEFAULT_MAX_ENTRIES: Int = 12
  }
}

/**
 * Coordinates off-UI-thread image bounds preloading, asynchronous pagination, and bounded chapter
 * page caching for [PagedReaderView].
 */
internal class PagedPaginationCoordinator(
  val cache: ChapterPageCache = ChapterPageCache(),
  val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
  private val preloadImageRatios: suspend (Iterable<String>, CoroutineDispatcher) -> Unit =
    { paths, dispatcher -> EpubImageCache.preloadAspectRatios(paths, dispatcher) },
  private val aspectRatioLookup: (String) -> Float =
    { path -> EpubImageCache.getCachedAspectRatioOrDefault(path) },
  private val onPaginateCompute: ((ChapterPaginationKey) -> Unit)? = null
) {
  private val inFlight = ConcurrentHashMap<ChapterPaginationKey, CompletableDeferred<List<ReaderPage>>>()

  fun getCached(key: ChapterPaginationKey): List<ReaderPage>? = cache.get(key)

  suspend fun paginateChapter(
    key: ChapterPaginationKey,
    textMeasurer: TextMeasurer
  ): List<ReaderPage> {
    while (true) {
      cache.get(key)?.let { return it }
      currentCoroutineContext().ensureActive()

      val newDeferred = CompletableDeferred<List<ReaderPage>>()
      val existing = inFlight.putIfAbsent(key, newDeferred)
      if (existing != null) {
        try {
          return existing.await()
        } catch (_: CancellationException) {
          // Propagate cancellation if this caller was cancelled; otherwise the owning caller
          // was cancelled before finishing, so re-check cache or take over computation.
          currentCoroutineContext().ensureActive()
          continue
        }
      }

      try {
        val blocks = key.styledBlocks
        if (blocks != null) {
          val imagePaths = blocks.mapNotNull { (it as? StyledReaderBlock.Image)?.imagePath }
          if (imagePaths.isNotEmpty()) {
            preloadImageRatios(imagePaths, ioDispatcher)
          }
        }

        currentCoroutineContext().ensureActive()

        val pages = withContext(computeDispatcher) {
          currentCoroutineContext().ensureActive()
          onPaginateCompute?.invoke(key)
          val m = key.metrics
          val computed = if (blocks != null) {
            PagePaginator.paginateRich(
              title = key.title,
              blocks = blocks,
              titleStyle = m.titleStyle,
              bodyStyle = m.bodyStyle,
              textMeasurer = textMeasurer,
              maxWidthPx = m.maxWidthPx,
              maxHeightPx = m.maxHeightPx,
              titleBottomSpacingPx = m.titleBottomSpacingPx,
              imageVerticalPaddingPx = m.imageVerticalPaddingPx,
              captionReservePx = m.captionReservePx,
              linkRowHeightPx = m.linkRowHeightPx,
              paragraphSpacingPx = m.paragraphSpacingPx,
              imageAspectRatioProvider = aspectRatioLookup
            )
          } else {
            PagePaginator.paginate(
              title = key.title,
              content = key.renderedContent ?: AnnotatedString(""),
              titleStyle = m.titleStyle,
              bodyStyle = m.bodyStyle,
              textMeasurer = textMeasurer,
              maxWidthPx = m.maxWidthPx,
              maxHeightPx = m.maxHeightPx,
              titleBottomSpacingPx = m.titleBottomSpacingPx
            )
          }
          // Cache immediately once computed so concurrent or subsequent turns reuse the pages
          // even if this caller's coroutine was cancelled while pagination was running.
          cache.put(key, computed)
          computed
        }

        inFlight.remove(key, newDeferred)
        newDeferred.complete(pages)
        currentCoroutineContext().ensureActive()
        return pages
      } catch (t: Throwable) {
        inFlight.remove(key, newDeferred)
        val cached = cache.get(key)
        if (cached != null) {
          newDeferred.complete(cached)
        } else {
          newDeferred.completeExceptionally(t)
        }
        throw t
      } finally {
        inFlight.remove(key, newDeferred)
      }
    }
  }
}

/**
 * Optional override for unit/Robolectric tests to inject an instrumented [PagedPaginationCoordinator]
 * without changing [PagedReaderView]'s public signature.
 */
internal val LocalPagedPaginationCoordinator =
  staticCompositionLocalOf<PagedPaginationCoordinator?> { null }
