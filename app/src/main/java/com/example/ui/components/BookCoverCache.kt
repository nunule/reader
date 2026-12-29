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
 * Bounded in-memory LRU cache for lazily decoded book cover [ImageBitmap]s.
 *
 * Keyed by `bookId` (`Long`) and sized in kilobytes so large libraries with dozens of custom
 * or EPUB covers keep memory bounded while avoiding redundant SQLite BLOB reads and main-thread
 * bitmap decoding.
 */
object BookCoverCache {
  private val maxCacheKb: Int = run {
    val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(16 * 1024)
    (maxMemoryKb / 16).coerceIn(4 * 1024, 16 * 1024)
  }

  private val bitmapCache = object : LruCache<Long, ImageBitmap>(maxCacheKb) {
    override fun sizeOf(key: Long, value: ImageBitmap): Int {
      val bytes = value.width.toLong() * value.height.toLong() * 4L
      return (bytes / 1024L).toInt().coerceAtLeast(1)
    }
  }

  private val _invalidationVersion = MutableStateFlow(0L)
  val invalidationVersion: StateFlow<Long> = _invalidationVersion.asStateFlow()

  fun get(bookId: Long): ImageBitmap? = bitmapCache.get(bookId)

  fun put(bookId: Long, bitmap: ImageBitmap) {
    bitmapCache.put(bookId, bitmap)
  }

  fun evict(bookId: Long) {
    bitmapCache.remove(bookId)
    _invalidationVersion.update { it + 1L }
  }

  fun evictAll() {
    bitmapCache.evictAll()
    _invalidationVersion.update { it + 1L }
  }

  fun size(): Int = bitmapCache.size()

  fun maxSize(): Int = bitmapCache.maxSize()

  /**
   * Returns the cached cover bitmap for [bookId], or invokes [loader] and decodes the returned
   * bytes on [Dispatchers.IO] (never on the main thread), storing the decoded bitmap in cache.
   */
  suspend fun getOrLoad(
    bookId: Long,
    loader: suspend () -> ByteArray?
  ): ImageBitmap? {
    bitmapCache.get(bookId)?.let { return it }
    return withContext(Dispatchers.IO) {
      bitmapCache.get(bookId)?.let { return@withContext it }
      val bytes = try {
        loader()
      } catch (_: Throwable) {
        null
      }
      if (bytes == null || bytes.isEmpty()) return@withContext null
      val decoded = decodeBytesSafely(bytes) ?: return@withContext null
      bitmapCache.put(bookId, decoded)
      decoded
    }
  }

  internal fun decodeBytesSafely(bytes: ByteArray): ImageBitmap? {
    if (bytes.isEmpty()) return null
    return try {
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: OutOfMemoryError) {
      bitmapCache.evictAll()
      try {
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
      } catch (_: Throwable) {
        null
      }
    } catch (_: Throwable) {
      null
    }
  }
}
