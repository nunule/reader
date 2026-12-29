package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Bounded in-memory LRU cache for lazily decoded, downsampled book cover [ImageBitmap]s.
 *
 * Supports both:
 * - Lazy `bookId` (`Long`) loading for [com.example.data.BookSummary] items in the bookshelf.
 * - Content-identity string keys (`bookId`, byte length, `contentHashCode()`, and pixel bucket)
 *   for [com.example.data.BookEntity] previews so identical byte arrays hit cache across fresh
 *   `ByteArray` copies while updated custom covers invalidate immediately.
 */
object BookCoverCache {
  private const val DEFAULT_TARGET_WIDTH_PX = 360
  private const val DEFAULT_TARGET_HEIGHT_PX = 520
  internal const val MAX_COVER_DECODE_WIDTH_PX = 640
  internal const val MAX_COVER_DECODE_HEIGHT_PX = 960
  internal const val MAX_COVER_SOURCE_PIXELS = 100_000_000L
  private const val PIXEL_BUCKET_STEP = 64

  private val maxCacheKb: Int = run {
    val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(16 * 1024)
    (maxMemoryKb / 8).coerceIn(8 * 1024, 48 * 1024)
  }

  private val bitmapCache = object : LruCache<String, ImageBitmap>(maxCacheKb) {
    override fun sizeOf(key: String, value: ImageBitmap): Int {
      val bytes = value.width.toLong() * value.height.toLong() * 4L
      return (bytes / 1024L).toInt().coerceAtLeast(1)
    }
  }

  private val _invalidationVersion = MutableStateFlow(0L)
  val invalidationVersion: StateFlow<Long> = _invalidationVersion.asStateFlow()

  private fun bookKey(bookId: Long): String = "book:$bookId"

  private fun bucketPx(px: Int): Int {
    val safe = px.coerceAtLeast(1)
    return ((safe + PIXEL_BUCKET_STEP - 1) / PIXEL_BUCKET_STEP) * PIXEL_BUCKET_STEP
  }

  /**
   * Builds a stable cache key from [bookId], byte length, content hash, and target pixel bucket
   * so identical bytes across fresh [ByteArray] instances share cache entries while modified covers
   * miss immediately.
   */
  fun buildContentCacheKey(
    bookId: Long,
    bytes: ByteArray,
    targetWidthPx: Int = DEFAULT_TARGET_WIDTH_PX,
    targetHeightPx: Int = DEFAULT_TARGET_HEIGHT_PX
  ): String {
    val wBucket = bucketPx(targetWidthPx)
    val hBucket = bucketPx(targetHeightPx)
    return "book:$bookId:${bytes.size}:${bytes.contentHashCode()}:${wBucket}x${hBucket}"
  }

  fun get(bookId: Long): ImageBitmap? = bitmapCache.get(bookKey(bookId))

  fun getCached(cacheKey: String): ImageBitmap? = bitmapCache.get(cacheKey)

  fun put(bookId: Long, bitmap: ImageBitmap) {
    bitmapCache.put(bookKey(bookId), bitmap)
  }

  fun evict(bookId: Long) {
    val exactKey = bookKey(bookId)
    val contentPrefix = "$exactKey:"
    bitmapCache.remove(exactKey)
    for (key in bitmapCache.snapshot().keys) {
      if (key.startsWith(contentPrefix)) {
        bitmapCache.remove(key)
      }
    }
    _invalidationVersion.update { it + 1L }
  }

  fun evictAll() {
    bitmapCache.evictAll()
    _invalidationVersion.update { it + 1L }
  }

  fun size(): Int = bitmapCache.size()

  fun maxSize(): Int = bitmapCache.maxSize()

  /**
   * Computes the largest power-of-two `inSampleSize` value that keeps both decoded dimensions
   * greater than or equal to [reqWidth] and [reqHeight].
   */
  internal fun calculateInSampleSize(
    srcWidth: Int,
    srcHeight: Int,
    reqWidth: Int,
    reqHeight: Int
  ): Int {
    if (srcWidth <= 0 || srcHeight <= 0 || reqWidth <= 0 || reqHeight <= 0) return 1
    var sampleSize = 1
    val halfHeight = srcHeight / 2
    val halfWidth = srcWidth / 2
    while ((halfHeight / sampleSize) >= reqHeight && (halfWidth / sampleSize) >= reqWidth) {
      sampleSize *= 2
    }
    return sampleSize
  }

  /**
   * Returns the cached bitmap for [cacheKey], or decodes [bytes] downsampled to
   * ([targetWidthPx], [targetHeightPx]) and stores non-null results in the LRU cache.
   * Failed or corrupt decodes return `null` without caching failures.
   */
  fun decodeCoverBitmap(
    cacheKey: String,
    bytes: ByteArray,
    targetWidthPx: Int = DEFAULT_TARGET_WIDTH_PX,
    targetHeightPx: Int = DEFAULT_TARGET_HEIGHT_PX
  ): ImageBitmap? {
    bitmapCache.get(cacheKey)?.let { return it }
    if (bytes.isEmpty()) return null
    val decoded = decodeBytesSafely(bytes, targetWidthPx, targetHeightPx) ?: return null
    bitmapCache.put(cacheKey, decoded)
    return decoded
  }

  /**
   * Returns the cached cover bitmap for [bookId], or invokes [loader] and decodes the returned
   * bytes downsampled on [Dispatchers.IO] (never on the main thread), storing the decoded bitmap
   * in cache.
   */
  suspend fun getOrLoad(
    bookId: Long,
    targetWidthPx: Int = DEFAULT_TARGET_WIDTH_PX,
    targetHeightPx: Int = DEFAULT_TARGET_HEIGHT_PX,
    loader: suspend () -> ByteArray?
  ): ImageBitmap? {
    val key = bookKey(bookId)
    bitmapCache.get(key)?.let { return it }
    return withContext(Dispatchers.IO) {
      bitmapCache.get(key)?.let { return@withContext it }
      val bytes = try {
        loader()
      } catch (_: Throwable) {
        null
      }
      if (bytes == null || bytes.isEmpty()) return@withContext null
      val decoded = decodeBytesSafely(bytes, targetWidthPx, targetHeightPx) ?: return@withContext null
      bitmapCache.put(key, decoded)
      decoded
    }
  }

  internal fun decodeBytesSafely(
    bytes: ByteArray,
    targetWidthPx: Int = DEFAULT_TARGET_WIDTH_PX,
    targetHeightPx: Int = DEFAULT_TARGET_HEIGHT_PX
  ): ImageBitmap? {
    if (bytes.isEmpty()) return null
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
      val totalPixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
      if (totalPixels > MAX_COVER_SOURCE_PIXELS) return null

      val boundedReqWidth = targetWidthPx.coerceIn(1, MAX_COVER_DECODE_WIDTH_PX)
      val boundedReqHeight = targetHeightPx.coerceIn(1, MAX_COVER_DECODE_HEIGHT_PX)
      var sampleSize = calculateInSampleSize(
        srcWidth = bounds.outWidth,
        srcHeight = bounds.outHeight,
        reqWidth = boundedReqWidth,
        reqHeight = boundedReqHeight
      )
      // Guard against extreme aspect-ratio decompression bombs (e.g. 65536x100)
      while (bounds.outWidth / sampleSize > MAX_COVER_DECODE_WIDTH_PX * 2 ||
        bounds.outHeight / sampleSize > MAX_COVER_DECODE_HEIGHT_PX * 2
      ) {
        sampleSize *= 2
      }
      val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
      }
      try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.asImageBitmap()
      } catch (_: OutOfMemoryError) {
        bitmapCache.evictAll()
        val retryOpts = BitmapFactory.Options().apply {
          inSampleSize = (sampleSize * 2).coerceAtLeast(2)
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, retryOpts)?.asImageBitmap()
      }
    } catch (_: Throwable) {
      null
    }
  }
}
