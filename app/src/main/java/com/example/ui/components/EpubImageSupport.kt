package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.preferences.ReaderTheme
import com.example.reader.engine.ChapterContentEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Memory-safe LRU bitmap cache + fast bounds reader for extracted EPUB chapter illustrations.
 */
object EpubImageCache {
  const val DEFAULT_ASPECT_RATIO: Float = 1.35f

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
  private val aspectRatioCache = ConcurrentHashMap<String, Float>()
  @Volatile
  private var allowedRootDir: File? = null

  fun configureAllowedRoot(rootDir: File?) {
    allowedRootDir = try {
      rootDir?.canonicalFile
    } catch (_: Exception) {
      rootDir
    }
  }

  private fun resolveReadableFile(path: String, allowedRoot: File?): File? {
    val effectiveRoot = allowedRoot ?: allowedRootDir
    val file = if (effectiveRoot != null) {
      ChapterContentEngine.resolveConfinedFile(path, effectiveRoot) ?: return null
    } else {
      File(path)
    }
    return if (file.exists() && file.isFile) file else null
  }

  fun getCached(path: String): ImageBitmap? = bitmapCache.get(path)

  /**
   * Returns the cached width / height ratio from memory without performing any disk I/O.
   */
  fun getCachedAspectRatio(path: String): Float? = aspectRatioCache[path]

  /**
   * Non-blocking lookup suitable for [com.example.reader.engine.PagePaginator.paginateRich]'s
   * imageAspectRatioProvider: reads only in-memory cache values and never touches the filesystem.
   */
  fun getCachedAspectRatioOrDefault(path: String): Float = aspectRatioCache[path] ?: DEFAULT_ASPECT_RATIO

  /**
   * Preloads image aspect ratios for all uncached [paths] on [ioDispatcher] into [aspectRatioCache]
   * so subsequent pagination only reads in-memory values.
   */
  suspend fun preloadAspectRatios(
    paths: Iterable<String>,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    allowedRoot: File? = allowedRootDir
  ) {
    val missingPaths = LinkedHashSet<String>()
    for (path in paths) {
      if (path.isNotBlank() && !aspectRatioCache.containsKey(path)) {
        missingPaths.add(path)
      }
    }
    if (missingPaths.isEmpty()) return
    withContext(ioDispatcher) {
      for (path in missingPaths) {
        currentCoroutineContext().ensureActive()
        readAspectRatio(path, allowedRoot = allowedRoot)
      }
    }
  }

  /**
   * Reads width / height ratio using BitmapFactory.inJustDecodeBounds = true without allocating pixels.
   */
  fun readAspectRatio(path: String, allowedRoot: File? = allowedRootDir): Float {
    val file = resolveReadableFile(path, allowedRoot) ?: return DEFAULT_ASPECT_RATIO
    aspectRatioCache[path]?.let { return it }
    return try {
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, opts)
      val ratio = if (opts.outWidth > 0 && opts.outHeight > 0) {
        (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.35f, 3.2f)
      } else {
        DEFAULT_ASPECT_RATIO
      }
      aspectRatioCache[path] = ratio
      ratio
    } catch (_: Throwable) {
      DEFAULT_ASPECT_RATIO
    }
  }

  /**
   * Decodes an EPUB illustration or comic page safely downsampled to [maxDimPx] with automatic
   * OOM recovery so 200 MB+ high-resolution comic EPUBs never crash while scrolling.
   */
  fun decodeBitmap(path: String, maxDimPx: Int = 1440, allowedRoot: File? = allowedRootDir): ImageBitmap? {
    val file = resolveReadableFile(path, allowedRoot) ?: return null
    bitmapCache.get(path)?.let { return it }
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

      aspectRatioCache[path] = (bounds.outWidth.toFloat() / bounds.outHeight.toFloat()).coerceIn(0.35f, 3.2f)

      var sampleSize = 1
      while (bounds.outWidth / sampleSize > maxDimPx ||
        bounds.outHeight / sampleSize > maxDimPx
      ) {
        sampleSize *= 2
      }
      val bmp = try {
        BitmapFactory.decodeFile(
          file.absolutePath,
          BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
          }
        )
      } catch (_: OutOfMemoryError) {
        bitmapCache.evictAll()
        BitmapFactory.decodeFile(
          file.absolutePath,
          BitmapFactory.Options().apply {
            inSampleSize = sampleSize * 2
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
          }
        )
      } ?: return null
      val imageBitmap = bmp.asImageBitmap()
      bitmapCache.put(path, imageBitmap)
      imageBitmap
    } catch (_: Throwable) {
      null
    }
  }

  fun evict(path: String) {
    bitmapCache.remove(path)
    aspectRatioCache.remove(path)
  }

  fun clearAll() {
    bitmapCache.evictAll()
    aspectRatioCache.clear()
  }
}

private sealed interface EpubImageLoadState {
  data object Loading : EpubImageLoadState
  data class Loaded(val bitmap: ImageBitmap) : EpubImageLoadState
  data object Missing : EpubImageLoadState
}

/**
 * Renders an extracted EPUB chapter illustration cleanly inside both SCROLL and paged reading modes.
 */
@Composable
fun EpubInlineImage(
  imagePath: String,
  altText: String,
  textColor: Color,
  isDarkTheme: Boolean,
  maxHeightDp: Dp = 420.dp,
  modifier: Modifier = Modifier,
  mutedTextColor: Color = textColor.copy(alpha = ReaderTheme.MUTED_TEXT_ALPHA),
  mutedIconColor: Color = textColor.copy(alpha = ReaderTheme.MUTED_ICON_ALPHA)
) {
  val context = LocalContext.current
  val epubImagesRoot = remember(context) { File(context.filesDir, "epub_images") }
  val cached = remember(imagePath, epubImagesRoot) {
    if (ChapterContentEngine.resolveConfinedFile(imagePath, epubImagesRoot) != null) {
      EpubImageCache.getCached(imagePath)
    } else null
  }
  val loadState by produceState<EpubImageLoadState>(
    initialValue = if (cached != null) EpubImageLoadState.Loaded(cached) else EpubImageLoadState.Loading,
    key1 = imagePath,
    key2 = epubImagesRoot
  ) {
    if (cached != null) {
      value = EpubImageLoadState.Loaded(cached)
    } else {
      val decoded = withContext(Dispatchers.IO) {
        EpubImageCache.decodeBitmap(imagePath, allowedRoot = epubImagesRoot)
      }
      value = if (decoded != null) EpubImageLoadState.Loaded(decoded) else EpubImageLoadState.Missing
    }
  }

  val borderColor = textColor.copy(alpha = if (isDarkTheme) 0.16f else 0.12f)
  val cardBg = textColor.copy(alpha = if (isDarkTheme) 0.06f else 0.04f)
  val meaningfulAlt = altText.takeIf {
    it.isNotBlank() &&
      !it.equals("image", ignoreCase = true) &&
      !it.equals("cover", ignoreCase = true) &&
      !it.equals("img", ignoreCase = true)
  }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(vertical = 8.dp)
      .testTag("epub_inline_image"),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    when (val state = loadState) {
      is EpubImageLoadState.Loaded -> {
        val ratio = (state.bitmap.width.toFloat() / state.bitmap.height.coerceAtLeast(1).toFloat())
          .coerceIn(0.35f, 3.2f)
        Surface(
          color = cardBg,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, borderColor),
          modifier = Modifier.fillMaxWidth()
        ) {
          Image(
            bitmap = state.bitmap,
            contentDescription = if (meaningfulAlt != null) null else "书籍插图",
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = maxHeightDp)
              .aspectRatio(ratio, matchHeightConstraintsFirst = false)
              .clip(RoundedCornerShape(12.dp))
          )
        }
      }

      EpubImageLoadState.Loading -> {
        Surface(
          color = cardBg,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, borderColor),
          modifier = Modifier
            .fillMaxWidth()
            .height(minOf(160.dp, maxHeightDp))
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Default.Image,
              contentDescription = "插图加载中",
              tint = mutedIconColor,
              modifier = Modifier.size(32.dp)
            )
          }
        }
      }

      EpubImageLoadState.Missing -> {
        Surface(
          color = cardBg,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, borderColor),
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 16.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
          ) {
            Icon(
              imageVector = Icons.Default.BrokenImage,
              contentDescription = null,
              tint = mutedIconColor,
              modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = meaningfulAlt ?: "插图文件缺失，重新导入 EPUB 可恢复显示",
              fontSize = 12.sp,
              color = mutedTextColor,
              textAlign = TextAlign.Center
            )
          }
        }
      }
    }

    if (meaningfulAlt != null && loadState is EpubImageLoadState.Loaded) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = meaningfulAlt,
        fontSize = 11.sp,
        color = mutedTextColor,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 12.dp)
      )
    }
  }
}
