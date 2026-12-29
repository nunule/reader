package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookEntity
import com.example.data.BookSummary
import com.example.ui.theme.PlusJakartaSansFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BookCoverView(
  book: BookSummary,
  loadCoverData: suspend (Long) -> ByteArray?,
  modifier: Modifier = Modifier,
  width: Dp = 105.dp,
  height: Dp = 152.dp,
  decorative: Boolean = false
) {
  val density = LocalDensity.current
  val targetWidthPx = with(density) { width.roundToPx().coerceAtLeast(1) }
  val targetHeightPx = with(density) { height.roundToPx().coerceAtLeast(1) }
  val cacheVersion by BookCoverCache.invalidationVersion.collectAsState()
  val coverBitmap by produceState<ImageBitmap?>(
    initialValue = if (book.hasCoverImage) BookCoverCache.get(book.id) else null,
    key1 = book.id,
    key2 = book.hasCoverImage,
    key3 = cacheVersion
  ) {
    if (!book.hasCoverImage) {
      value = null
      return@produceState
    }
    value = BookCoverCache.get(book.id) ?: BookCoverCache.getOrLoad(
      bookId = book.id,
      targetWidthPx = targetWidthPx,
      targetHeightPx = targetHeightPx
    ) {
      loadCoverData(book.id)
    }
  }

  BookCoverContent(
    title = book.title,
    author = book.author,
    format = book.format,
    coverColorHex = book.coverColorHex,
    coverPattern = book.coverPattern,
    coverBitmap = coverBitmap,
    modifier = modifier,
    width = width,
    height = height,
    decorative = decorative
  )
}

@Composable
fun BookCoverView(
  book: BookEntity,
  modifier: Modifier = Modifier,
  width: Dp = 105.dp,
  height: Dp = 152.dp,
  decorative: Boolean = false
) {
  val density = LocalDensity.current
  val targetWidthPx = with(density) { width.roundToPx().coerceAtLeast(1) }
  val targetHeightPx = with(density) { height.roundToPx().coerceAtLeast(1) }
  val coverBytes = book.coverImageData
  val contentHash = coverBytes?.contentHashCode() ?: 0
  val contentSize = coverBytes?.size ?: 0
  val cacheKey = remember(book.id, contentSize, contentHash, targetWidthPx, targetHeightPx) {
    if (coverBytes == null || coverBytes.isEmpty()) {
      null
    } else {
      BookCoverCache.buildContentCacheKey(
        bookId = book.id,
        bytes = coverBytes,
        targetWidthPx = targetWidthPx,
        targetHeightPx = targetHeightPx
      )
    }
  }
  val cachedBitmap = cacheKey?.let { BookCoverCache.getCached(it) }
  val coverBitmap by produceState<ImageBitmap?>(
    initialValue = cachedBitmap,
    key1 = cacheKey
  ) {
    if (cacheKey == null || coverBytes == null || coverBytes.isEmpty()) {
      value = null
      return@produceState
    }
    val hit = BookCoverCache.getCached(cacheKey)
    if (hit != null) {
      value = hit
    } else {
      value = withContext(Dispatchers.IO) {
        BookCoverCache.decodeCoverBitmap(
          cacheKey = cacheKey,
          bytes = coverBytes,
          targetWidthPx = targetWidthPx,
          targetHeightPx = targetHeightPx
        )
      }
    }
  }

  BookCoverContent(
    title = book.title,
    author = book.author,
    format = book.format,
    coverColorHex = book.coverColorHex,
    coverPattern = book.coverPattern,
    coverBitmap = coverBitmap,
    modifier = modifier,
    width = width,
    height = height,
    decorative = decorative
  )
}

@Composable
private fun BookCoverContent(
  title: String,
  author: String,
  format: String,
  coverColorHex: String,
  coverPattern: String,
  coverBitmap: ImageBitmap?,
  modifier: Modifier = Modifier,
  width: Dp = 105.dp,
  height: Dp = 152.dp,
  decorative: Boolean = true
) {
  // Curated Nordic / Architectural matte editorial tones (no garish saturated gradients)
  val editorialPalette = remember(coverColorHex) {
    when (coverColorHex.uppercase()) {
      "#C85A32", "#FF5A36", "#D35400", "#F59E0B" -> Color(0xFF7D5348) to Color(0xFF4B3029)
      "#4F46E5", "#2C3E50", "#34495E", "#1E293B" -> Color(0xFF2B313B) to Color(0xFF16191F)
      "#1E824C", "#16A085", "#10B981" -> Color(0xFF3E514A) to Color(0xFF23302B)
      "#8E44AD", "#7D3C98", "#8B5CF6" -> Color(0xFF4A4252) to Color(0xFF2A2430)
      "#0EA5E9" -> Color(0xFF394C5E) to Color(0xFF1F2B38)
      else -> {
        try {
          val parsed = Color(android.graphics.Color.parseColor(coverColorHex))
          // Soften arbitrary custom hex slightly into refined editorial depth
          val darkened = Color(
            red = (parsed.red * 0.62f).coerceIn(0f, 1f),
            green = (parsed.green * 0.62f).coerceIn(0f, 1f),
            blue = (parsed.blue * 0.62f).coerceIn(0f, 1f),
            alpha = 1f
          )
          parsed to darkened
        } catch (_: Exception) {
          Color(0xFF2B313B) to Color(0xFF16191F)
        }
      }
    }
  }

  val coverShape = RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp, topStart = 2.dp, bottomStart = 2.dp)

  Box(
    modifier = modifier
      .width(width)
      .height(height)
      .shadow(
        elevation = 8.dp,
        shape = coverShape,
        ambientColor = Color.Black.copy(alpha = 0.16f),
        spotColor = Color.Black.copy(alpha = 0.24f)
      )
      .clip(coverShape)
      .background(
        Brush.verticalGradient(
          colors = listOf(editorialPalette.first, editorialPalette.second)
        )
      )
      .border(0.5.dp, Color.White.copy(alpha = 0.12f), coverShape)
  ) {
    if (coverBitmap != null) {
      Image(
        bitmap = coverBitmap,
        contentDescription = if (decorative) null else title,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop
      )
      // Subtle book spine crease over photographic covers too for authentic Apple Books tangibility
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.horizontalGradient(
              colors = listOf(
                Color.Black.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.10f),
                Color.Transparent
              ),
              startX = 0f,
              endX = 18f
            )
          )
      )
    } else {
      // Understated Swiss Architectural Geometry
      Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        when (coverPattern) {
          "CLASSIC" -> {
            drawRect(
              color = Color.White.copy(alpha = 0.18f),
              topLeft = Offset(w * 0.10f, h * 0.08f),
              size = size.copy(width = w * 0.80f, height = h * 0.84f),
              style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.0f)
            )
          }
          "SEAL" -> {
            drawCircle(
              color = Color.White.copy(alpha = 0.08f),
              radius = w * 0.42f,
              center = Offset(w * 0.72f, h * 0.74f)
            )
            drawCircle(
              color = Color.White.copy(alpha = 0.16f),
              radius = w * 0.28f,
              center = Offset(w * 0.72f, h * 0.74f),
              style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.0f)
            )
          }
          "RETRO" -> {
            for (i in 0..8) {
              val y = h * (0.64f + i * 0.045f)
              drawLine(
                color = Color.White.copy(alpha = 0.08f),
                start = Offset(w * 0.12f, y),
                end = Offset(w * 0.88f, y),
                strokeWidth = 1.0f
              )
            }
          }
          else -> {
            // MINIMAL: single refined editorial rule
            drawLine(
              color = Color.White.copy(alpha = 0.24f),
              start = Offset(w * 0.14f, h * 0.22f),
              end = Offset(w * 0.36f, h * 0.22f),
              strokeWidth = 1.4f
            )
          }
        }
      }

      // Authentic Book Spine Shadow & Light Groove
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.horizontalGradient(
              colors = listOf(
                Color.Black.copy(alpha = 0.30f),
                Color.Black.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.14f),
                Color.Transparent
              ),
              startX = 0f,
              endX = 22f
            )
          )
      )

      // Swiss Left-Aligned Editorial Typography
      val isCompact = width < 80.dp
      Column(
        modifier = Modifier
          .fillMaxSize()
          .then(if (decorative) Modifier.clearAndSetSemantics {} else Modifier)
          .padding(
            start = if (isCompact) 9.dp else 13.dp,
            end = if (isCompact) 7.dp else 11.dp,
            top = if (isCompact) 8.dp else 13.dp,
            bottom = if (isCompact) 8.dp else 12.dp
          ),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.Start
      ) {
        val formatLabel = when (format.uppercase()) {
          "PDF_COMIC" -> "PDF 漫画"
          "EPUB_COMIC" -> "EPUB 漫画"
          "CBZ_COMIC" -> "CBZ 漫画"
          else -> format.uppercase()
        }
        Text(
          text = formatLabel,
          color = Color.White.copy(alpha = 0.85f),
          fontSize = if (isCompact) 7.sp else 8.sp,
          fontWeight = FontWeight.SemiBold,
          letterSpacing = 1.2.sp,
          fontFamily = PlusJakartaSansFontFamily
        )

        Column(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = title,
            color = Color.White.copy(alpha = 0.96f),
            fontSize = if (isCompact) 10.sp else 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (title.any { it.code > 127 }) FontFamily.Serif else PlusJakartaSansFontFamily,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            lineHeight = if (isCompact) 13.sp else 18.sp
          )
          Spacer(modifier = Modifier.height(if (isCompact) 4.dp else 7.dp))
          Box(
            modifier = Modifier
              .width(if (isCompact) 14.dp else 20.dp)
              .height(1.dp)
              .background(Color.White.copy(alpha = 0.35f))
          )
        }

        Text(
          text = author,
          color = Color.White.copy(alpha = 0.85f),
          fontSize = if (isCompact) 7.5.sp else 9.5.sp,
          fontFamily = PlusJakartaSansFontFamily,
          fontWeight = FontWeight.Normal,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}
