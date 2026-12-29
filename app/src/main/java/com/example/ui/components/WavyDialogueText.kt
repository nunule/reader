package com.example.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import com.example.preferences.ReaderSettings
import com.example.preferences.ReaderTheme
import com.example.reader.engine.DialogueEngine
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal enum class DialogueStrokePattern {
  SOLID,
  DASHED,
  DOTTED,
  DOUBLE_WAVE
}

internal data class DialogueLineSegment(
  val left: Float,
  val right: Float,
  val top: Float,
  val bottom: Float,
  val color: Color,
  val seed: Int,
  val strokePattern: DialogueStrokePattern = DialogueStrokePattern.SOLID
)

private val TRAILING_NUMBER_REGEX = Regex("(\\d+)$")

/**
 * Maps a speaker index or rule name to a deterministic non-color stroke pattern
 * so dialogue speakers remain distinguishable without relying on color alone.
 */
internal fun resolveDialogueStrokePattern(speakerKey: String?): DialogueStrokePattern {
  val normalized = speakerKey?.trim().orEmpty()
  if (normalized.isEmpty()) return DialogueStrokePattern.SOLID
  val patterns = DialogueStrokePattern.entries
  val trailingNumber = TRAILING_NUMBER_REGEX.find(normalized)?.groupValues?.get(1)?.toIntOrNull()
  val index = if (trailingNumber != null && trailingNumber > 0) {
    (trailingNumber - 1) % patterns.size
  } else {
    (normalized.hashCode() and 0x7fffffff) % patterns.size
  }
  return patterns[index]
}

/**
 * Builds a concise accessibility state description listing distinct speakers present
 * in [text], or uses an explicit [speakerSemanticLabel] when provided.
 */
internal fun buildSpeakerStateDescription(
  text: AnnotatedString,
  speakerSemanticLabel: String? = null
): String? {
  val explicit = speakerSemanticLabel?.trim()
  if (!explicit.isNullOrEmpty()) return explicit
  if (text.isEmpty()) return null
  val speakers = text.getStringAnnotations(
    tag = DialogueEngine.DIALOGUE_SPEAKER_ANNOTATION_TAG,
    start = 0,
    end = text.length
  ).map { it.item.trim() }
    .filter { it.isNotEmpty() }
    .distinct()
  if (speakers.isEmpty()) return null
  return if (speakers.size == 1) {
    "Dialogue: ${speakers.first()}"
  } else {
    "Dialogue speakers: ${speakers.joinToString(", ")}"
  }
}

internal data class WavyRibbonGeometry(
  val topPoints: List<Offset>,
  val bottomPoints: List<Offset>,
  val centerWavePoints: List<Offset>
)

/**
 * Pure geometry builder for an organic, hand-drawn wavy pastel crayon/highlighter stroke.
 * Produces slightly out-of-phase gentle sine waves along the top and bottom edges with
 * soft tapered end-caps so each dialogue line looks hand-colored with a marker rather
 * than wrapped in a rigid box.
 */
internal fun buildWavyRibbonGeometry(
  left: Float,
  right: Float,
  top: Float,
  bottom: Float,
  seed: Int,
  density: Float
): WavyRibbonGeometry {
  val width = (right - left).coerceAtLeast(1f)
  val height = (bottom - top).coerceAtLeast(4f)

  val horizPad = 3.5f * density
  val x0 = left - horizPad
  val x1 = right + horizPad
  val totalW = (x1 - x0).coerceAtLeast(4f)

  // Hug the lower ~72% of the line box like a real marker swipe across paper
  val baseTop = top + height * 0.22f
  val baseBottom = bottom - height * 0.04f
  val waveAmp = (height * 0.075f).coerceIn(1.2f * density, 3.0f * density)
  val wavelength = (26f * density).coerceAtLeast(16f)

  val stepPx = (6f * density).coerceAtLeast(4f)
  val steps = ((totalW / stepPx).toInt()).coerceIn(6, 72)

  val phaseA = (seed * 1.37f) % (2f * PI.toFloat())
  val phaseB = phaseA + 1.15f
  val slightTilt = ((seed % 3) - 1) * 0.6f * density

  val topPts = ArrayList<Offset>(steps + 1)
  val botPts = ArrayList<Offset>(steps + 1)
  val centerPts = ArrayList<Offset>(steps + 1)

  for (i in 0..steps) {
    val t = i.toFloat() / steps.toFloat()
    val x = x0 + totalW * t
    // Soft bell taper at the very start & end tips (like brush touch-down & lift-off)
    val edgeTaper = sin(t * PI.toFloat()).coerceIn(0f, 1f).let { s ->
      if (s < 0.22f) (s / 0.22f) else 1f
    }
    val angle = ((x - x0) / wavelength) * 2f * PI.toFloat()
    val topWave = (sin(angle + phaseA) * waveAmp + sin(angle * 0.45f + phaseB) * waveAmp * 0.35f) * edgeTaper
    val botWave = (sin(angle + phaseB) * waveAmp * 0.9f + sin(angle * 0.55f + phaseA) * waveAmp * 0.3f) * edgeTaper

    val tiltOffset = slightTilt * (t - 0.5f)
    // Gentle inward squeeze on the very tips for cute rounded crayon ends
    val tipPinch = (1f - edgeTaper) * (height * 0.14f)

    val yTop = baseTop + topWave + tiltOffset + tipPinch
    val yBot = baseBottom + botWave + tiltOffset - tipPinch
    val yRibbon = yBot - (yBot - yTop) * 0.26f + sin(angle * 1.05f + phaseA) * (waveAmp * 0.55f)

    topPts.add(Offset(x, yTop))
    botPts.add(Offset(x, yBot))
    centerPts.add(Offset(x, yRibbon))
  }

  return WavyRibbonGeometry(
    topPoints = topPts,
    bottomPoints = botPts,
    centerWavePoints = centerPts
  )
}

/**
 * Extracts per-visual-line segments for every DIALOGUE_BG_ANNOTATION_TAG span in [text].
 */
internal fun extractDialogueLineSegments(
  text: AnnotatedString,
  layout: TextLayoutResult
): List<DialogueLineSegment> {
  if (text.isEmpty()) return emptyList()
  val annotations = text.getStringAnnotations(
    tag = DialogueEngine.DIALOGUE_BG_ANNOTATION_TAG,
    start = 0,
    end = text.length
  )
  if (annotations.isEmpty()) return emptyList()

  val speakerAnnotations = text.getStringAnnotations(
    tag = DialogueEngine.DIALOGUE_SPEAKER_ANNOTATION_TAG,
    start = 0,
    end = text.length
  )

  val segments = mutableListOf<DialogueLineSegment>()
  val maxOffset = text.length - 1

  for ((annIdx, ann) in annotations.withIndex()) {
    val spanStart = ann.start.coerceIn(0, maxOffset)
    val spanEndExclusive = ann.end.coerceIn(spanStart + 1, text.length)
    val spanLastChar = (spanEndExclusive - 1).coerceIn(spanStart, maxOffset)
    val color = ReaderSettings.parseColorSafe(ann.item)
    val speakerKey = speakerAnnotations.firstOrNull { it.start == ann.start && it.end == ann.end }?.item
      ?: speakerAnnotations.firstOrNull { it.start < ann.end && it.end > ann.start }?.item
    val strokePattern = resolveDialogueStrokePattern(speakerKey)

    val firstLine = layout.getLineForOffset(spanStart)
    val lastLine = layout.getLineForOffset(spanLastChar)

    for (line in firstLine..lastLine) {
      val lineStart = layout.getLineStart(line)
      val lineVisibleEnd = layout.getLineEnd(line, visibleEnd = true)
      val segStart = max(spanStart, lineStart)
      val segEnd = min(spanEndExclusive, lineVisibleEnd)
      if (segEnd <= segStart) continue

      // Skip whitespace-only line slices
      if (text.text.substring(segStart, segEnd).isBlank()) continue

      val startBox = layout.getBoundingBox(segStart)
      val endBox = layout.getBoundingBox((segEnd - 1).coerceAtLeast(segStart))
      val leftX = min(startBox.left, endBox.left)
      val rightX = max(startBox.right, endBox.right)
      if (rightX - leftX < 2f) continue

      segments.add(
        DialogueLineSegment(
          left = leftX,
          right = rightX,
          top = layout.getLineTop(line),
          bottom = layout.getLineBottom(line),
          color = color,
          seed = annIdx * 31 + line * 17 + segStart,
          strokePattern = strokePattern
        )
      )
    }
  }
  return segments
}

internal data class CachedWavySegmentDrawData(
  val fillPath: Path,
  val fillBrush: Brush,
  val wavePath: Path?,
  val strokeColor: Color,
  val strokeStyle: Stroke,
  val secondaryWavePath: Path? = null,
  val secondaryStrokeColor: Color = Color.Unspecified,
  val baseAlpha: Float,
  val strokeAlpha: Float,
  val strokeWidth: Float,
  val strokePattern: DialogueStrokePattern
)

/**
 * Pure builder that converts a [DialogueLineSegment] into prebuilt [Path], [Brush], and [Stroke]
 * draw objects so [WavyDialogueText] can reuse them across draw frames without per-frame
 * trigonometry or allocations.
 */
internal fun buildWavySegmentDrawData(
  segment: DialogueLineSegment,
  density: Float,
  isDarkTheme: Boolean
): CachedWavySegmentDrawData? {
  val geom = buildWavyRibbonGeometry(
    left = segment.left,
    right = segment.right,
    top = segment.top,
    bottom = segment.bottom,
    seed = segment.seed,
    density = density
  )
  val topPts = geom.topPoints
  val botPts = geom.bottomPoints
  if (topPts.size < 2 || botPts.size < 2) return null

  // Build closed organic wavy brush polygon using smooth quadratic midpoints
  val fillPath = Path().apply {
    moveTo(topPts.first().x, topPts.first().y)
    for (i in 1 until topPts.size) {
      val prev = topPts[i - 1]
      val curr = topPts[i]
      val midX = (prev.x + curr.x) * 0.5f
      val midY = (prev.y + curr.y) * 0.5f
      quadraticTo(prev.x, prev.y, midX, midY)
    }
    lineTo(topPts.last().x, topPts.last().y)

    // Soft rounded right marker tip
    val rightEndTop = topPts.last()
    val rightEndBot = botPts.last()
    val tipCtrlX = max(rightEndTop.x, rightEndBot.x) + 2.8f * density
    quadraticTo(tipCtrlX, (rightEndTop.y + rightEndBot.y) * 0.5f, rightEndBot.x, rightEndBot.y)

    // Bottom wavy edge going right-to-left
    for (i in botPts.lastIndex - 1 downTo 0) {
      val prev = botPts[i + 1]
      val curr = botPts[i]
      val midX = (prev.x + curr.x) * 0.5f
      val midY = (prev.y + curr.y) * 0.5f
      quadraticTo(prev.x, prev.y, midX, midY)
    }
    lineTo(botPts.first().x, botPts.first().y)

    // Soft rounded left marker tip
    val leftEndTop = topPts.first()
    val leftEndBot = botPts.first()
    val leftCtrlX = min(leftEndTop.x, leftEndBot.x) - 2.8f * density
    quadraticTo(leftCtrlX, (leftEndTop.y + leftEndBot.y) * 0.5f, leftEndTop.x, leftEndTop.y)
    close()
  }

  val baseAlpha = if (isDarkTheme) 0.22f else 0.15f
  val tipAlpha = baseAlpha * 0.45f
  val minX = topPts.first().x - 3f * density
  val maxX = topPts.last().x + 3f * density

  val fillBrush = Brush.horizontalGradient(
    colorStops = arrayOf(
      0.0f to segment.color.copy(alpha = tipAlpha),
      0.08f to segment.color.copy(alpha = baseAlpha),
      0.92f to segment.color.copy(alpha = baseAlpha),
      1.0f to segment.color.copy(alpha = tipAlpha)
    ),
    startX = minX,
    endX = maxX
  )

  val wavePts = geom.centerWavePoints
  val strokeWidth = ((segment.bottom - segment.top) * 0.15f).coerceIn(2.0f * density, 4.2f * density)
  val strokeAlpha = if (isDarkTheme) 0.24f else 0.20f
  val strokeColor = segment.color.copy(alpha = strokeAlpha)

  if (wavePts.size < 2) {
    return CachedWavySegmentDrawData(
      fillPath = fillPath,
      fillBrush = fillBrush,
      wavePath = null,
      strokeColor = strokeColor,
      strokeStyle = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
      ),
      baseAlpha = baseAlpha,
      strokeAlpha = strokeAlpha,
      strokeWidth = strokeWidth,
      strokePattern = segment.strokePattern
    )
  }

  val wavePath = Path().apply {
    moveTo(wavePts.first().x, wavePts.first().y)
    for (i in 1 until wavePts.size) {
      val prev = wavePts[i - 1]
      val curr = wavePts[i]
      val midX = (prev.x + curr.x) * 0.5f
      val midY = (prev.y + curr.y) * 0.5f
      quadraticTo(prev.x, prev.y, midX, midY)
    }
    lineTo(wavePts.last().x, wavePts.last().y)
  }

  var secondaryWavePath: Path? = null
  var secondaryStrokeColor = Color.Unspecified
  val effectiveStrokeWidth: Float
  val strokeStyle: Stroke

  when (segment.strokePattern) {
    DialogueStrokePattern.SOLID -> {
      effectiveStrokeWidth = strokeWidth
      strokeStyle = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
      )
    }
    DialogueStrokePattern.DASHED -> {
      effectiveStrokeWidth = strokeWidth
      strokeStyle = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
        pathEffect = PathEffect.dashPathEffect(
          intervals = floatArrayOf(8f * density, 5f * density),
          phase = 0f
        )
      )
    }
    DialogueStrokePattern.DOTTED -> {
      effectiveStrokeWidth = strokeWidth
      strokeStyle = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
        pathEffect = PathEffect.dashPathEffect(
          intervals = floatArrayOf(2f * density, 5f * density),
          phase = 0f
        )
      )
    }
    DialogueStrokePattern.DOUBLE_WAVE -> {
      val thinWidth = (strokeWidth * 0.65f).coerceAtLeast(1.4f * density)
      val offsetPx = (strokeWidth * 0.85f).coerceAtLeast(2.0f * density)
      effectiveStrokeWidth = thinWidth
      secondaryWavePath = Path().apply {
        moveTo(wavePts.first().x, wavePts.first().y - offsetPx)
        for (i in 1 until wavePts.size) {
          val prev = wavePts[i - 1]
          val curr = wavePts[i]
          val midX = (prev.x + curr.x) * 0.5f
          val midY = (prev.y + curr.y) * 0.5f - offsetPx
          quadraticTo(prev.x, prev.y - offsetPx, midX, midY)
        }
        lineTo(wavePts.last().x, wavePts.last().y - offsetPx)
      }
      secondaryStrokeColor = segment.color.copy(alpha = strokeAlpha * 0.9f)
      strokeStyle = Stroke(
        width = thinWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
      )
    }
  }

  return CachedWavySegmentDrawData(
    fillPath = fillPath,
    fillBrush = fillBrush,
    wavePath = wavePath,
    strokeColor = strokeColor,
    strokeStyle = strokeStyle,
    secondaryWavePath = secondaryWavePath,
    secondaryStrokeColor = secondaryStrokeColor,
    baseAlpha = baseAlpha,
    strokeAlpha = strokeAlpha,
    strokeWidth = effectiveStrokeWidth,
    strokePattern = segment.strokePattern
  )
}

internal fun buildCachedWavySegmentDrawDataList(
  text: AnnotatedString,
  layout: TextLayoutResult,
  density: Float,
  isDarkTheme: Boolean
): List<CachedWavySegmentDrawData> {
  val segments = extractDialogueLineSegments(text, layout)
  if (segments.isEmpty()) return emptyList()
  return segments.mapNotNull { seg ->
    buildWavySegmentDrawData(
      segment = seg,
      density = density,
      isDarkTheme = isDarkTheme
    )
  }
}

private fun DrawScope.drawCachedWavyCrayonSegment(data: CachedWavySegmentDrawData) {
  // Layer 1: Soft pastel crayon wash with feathered ends
  drawPath(
    path = data.fillPath,
    brush = data.fillBrush
  )

  // Layer 2: Cute slightly bolder wavy crayon accent stroke along the lower edge
  val wavePath = data.wavePath
  if (wavePath != null) {
    drawPath(
      path = wavePath,
      color = data.strokeColor,
      style = data.strokeStyle
    )
    val upperWavePath = data.secondaryWavePath
    if (upperWavePath != null) {
      drawPath(
        path = upperWavePath,
        color = data.secondaryStrokeColor,
        style = data.strokeStyle
      )
    }
  }
}

internal data class OpticalWeightSpec(
  val strokeWidthPx: Float,
  val alphaFactor: Float
)

/**
 * Computes continuous optical stroke/ink-density parameters for font weights 100..1000.
 * Standard CJK system fonts and single-weight static custom TTFs often collapse weights into
 * only 1 or 2 discrete glyph cuts; this optical synthesis guarantees smooth, crisp visual
 * weight progression across every 50-unit slider step while preserving exact text layout metrics.
 */
internal fun computeOpticalWeightStyle(
  weight: Int,
  fontSizePx: Float
): OpticalWeightSpec {
  val clamped = weight.coerceIn(100, 1000)
  val safeFontPx = fontSizePx.coerceAtLeast(8f)
  return when {
    clamped < 380 -> {
      val t = (clamped - 100f) / 280f
      val minAlpha = ReaderTheme.MUTED_TEXT_ALPHA
      OpticalWeightSpec(
        strokeWidthPx = 0f,
        alphaFactor = (minAlpha + t * (1f - minAlpha)).coerceIn(minAlpha, 1.0f)
      )
    }
    clamped <= 450 -> {
      OpticalWeightSpec(strokeWidthPx = 0f, alphaFactor = 1.0f)
    }
    else -> {
      val t = (clamped - 450f) / 550f
      // Smoothly thicken from subtle medium (500) to heavy display black (1000)
      val strokePx = safeFontPx * (0.016f + t * 0.064f)
      OpticalWeightSpec(strokeWidthPx = strokePx, alphaFactor = 1.0f)
    }
  }
}

/**
 * Drop-in replacement for Text() in the reader body that draws soft, organic, wavy
 * pastel crayon/highlighter strokes behind every recognized dialogue line and applies
 * continuous optical font-weight synthesis across 100..1000.
 */
@Composable
fun WavyDialogueText(
  text: AnnotatedString,
  style: TextStyle,
  isDarkTheme: Boolean,
  modifier: Modifier = Modifier,
  speakerSemanticLabel: String? = null
) {
  var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
  val density = androidx.compose.ui.platform.LocalDensity.current
  val weightInt = style.fontWeight?.weight ?: 400
  val fontSizePx = with(density) {
    if (style.fontSize.isSp) style.fontSize.toPx() else 18f * density.density
  }
  val optical = remember(weightInt, fontSizePx) {
    computeOpticalWeightStyle(weightInt, fontSizePx)
  }

  val fillStyle = remember(style, optical.alphaFactor) {
    if (optical.alphaFactor < 0.999f && style.color != Color.Unspecified) {
      style.copy(color = style.color.copy(alpha = style.color.alpha * optical.alphaFactor))
    } else {
      style
    }
  }

  val speakerStateDescription = remember(text, speakerSemanticLabel) {
    buildSpeakerStateDescription(text, speakerSemanticLabel)
  }

  val cachedSegmentDrawData = remember(text, textLayoutResult, density.density, isDarkTheme) {
    val layout = textLayoutResult ?: return@remember emptyList()
    buildCachedWavySegmentDrawDataList(
      text = text,
      layout = layout,
      density = density.density,
      isDarkTheme = isDarkTheme
    )
  }

  androidx.compose.foundation.layout.Box(
    modifier = modifier.drawBehind {
      for (seg in cachedSegmentDrawData) {
        drawCachedWavyCrayonSegment(seg)
      }
    }
  ) {
    if (optical.strokeWidthPx > 0.25f) {
      val strokeStyle = remember(style, optical.strokeWidthPx) {
        style.copy(
          drawStyle = Stroke(
            width = optical.strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
          )
        )
      }
      Text(
        text = text,
        style = strokeStyle,
        modifier = Modifier.clearAndSetSemantics {}
      )
    }
    val fillModifier = if (speakerStateDescription != null) {
      Modifier.semantics {
        stateDescription = speakerStateDescription
      }
    } else {
      Modifier
    }
    Text(
      text = text,
      style = fillStyle,
      onTextLayout = { textLayoutResult = it },
      modifier = fillModifier
    )
  }
}
