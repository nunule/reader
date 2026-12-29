package com.example.reader.engine

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.preferences.ReaderSettings

object DialogueEngine {

  private val PAIRED_BRACKETS: Map<Char, Char> = mapOf(
    '“' to '”',
    '‘' to '’',
    '「' to '」',
    '『' to '』',
    '〖' to '〗',
    '〔' to '〕',
    '【' to '】',
    '《' to '》'
  )

  private val DIALOGUE_OPEN_CHARS: Set<Char> = setOf(
    '“', '‘', '「', '『', '〖', '〔', '【'
  )

  data class DialogueSpan(
    val start: Int,
    val end: Int, // exclusive
    val openChar: Char
  )

  /**
   * Parses top-level spoken dialogue spans using a bracket-pair stack so nested brackets
   * (such as Taiwanese 「先生，『怪哉』这虫，是怎么一回事？」) and multi-line quotes
   * are highlighted accurately without breaking on inner quotes.
   */
  fun findDialogueSpans(text: String): List<DialogueSpan> {
    val spans = mutableListOf<DialogueSpan>()
    var i = 0
    val len = text.length

    while (i < len) {
      val ch = text[i]
      if (ch in DIALOGUE_OPEN_CHARS) {
        val expectedClose = PAIRED_BRACKETS[ch]!!
        var depth = 1
        var j = i + 1
        while (j < len && depth > 0) {
          val cj = text[j]
          if (cj == ch) {
            depth++
          } else if (cj == expectedClose) {
            depth--
            if (depth == 0) break
          }
          j++
        }
        if (depth == 0 && j > i + 1) {
          spans.add(DialogueSpan(start = i, end = j + 1, openChar = ch))
          i = j + 1
          continue
        }
      } else if (ch == '"') {
        // ASCII double quote pairing (within reasonable dialogue boundary)
        var j = i + 1
        while (j < len && text[j] != '"') {
          j++
        }
        if (j < len && j > i + 1) {
          // Avoid treating single-paragraph runaway unmatched quotes across huge text
          if (j - i <= 1200) {
            spans.add(DialogueSpan(start = i, end = j + 1, openChar = '"'))
            i = j + 1
            continue
          }
        }
      }
      i++
    }
    return spans
  }

  const val DIALOGUE_BG_ANNOTATION_TAG = "dialogue_bg"
  const val DIALOGUE_SPEAKER_ANNOTATION_TAG = "dialogue_speaker"

  private data class SpeakerRuleMatch(
    val speakerName: String,
    val color: Color
  )

  private fun colorToHex(color: Color): String {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
  }

  /**
   * Transforms raw text into an AnnotatedString where spoken dialogue is highlighted
   * using per-speaker rules first, then alternating speaker palette (if enabled),
   * or the reader's chosen primary dialogue color.
   *
   * Background painting is delegated to WavyDialogueText via DIALOGUE_BG_ANNOTATION_TAG
   * so each dialogue line renders as an organic wavy crayon/highlighter stroke instead
   * of a stiff rectangular box, and inner text inherits the reader's chosen FontWeight.
   * Speaker identity metadata is also attached via DIALOGUE_SPEAKER_ANNOTATION_TAG.
   */
  fun renderText(
    text: String,
    dialogueEnabled: Boolean,
    primaryDialogueColor: Color,
    cycleSpeakerColors: Boolean = true,
    speakerColorRules: Map<String, String> = emptyMap(),
    speakerColorPalette: List<Color> = listOf(
      Color(0xFFD97706), // Amber
      Color(0xFF059669), // Emerald
      Color(0xFF2563EB), // Royal Blue
      Color(0xFFE11D48), // Rose Coral
      Color(0xFF7C3AED)  // Violet
    )
  ): AnnotatedString {
    if (!dialogueEnabled || text.isEmpty()) {
      return AnnotatedString(text)
    }

    val spans = findDialogueSpans(text)
    if (spans.isEmpty()) {
      return AnnotatedString(text)
    }

    return buildAnnotatedString {
      append(text)
      var dialogueCount = 0

      for (span in spans) {
        val matchedRule = findSpeakerRuleMatch(text, span.start, speakerColorRules)
        val activeColor = when {
          matchedRule != null -> matchedRule.color
          cycleSpeakerColors && speakerColorPalette.isNotEmpty() ->
            speakerColorPalette[dialogueCount % speakerColorPalette.size]
          else -> primaryDialogueColor
        }
        val speakerLabel = when {
          matchedRule != null -> matchedRule.speakerName
          cycleSpeakerColors && speakerColorPalette.isNotEmpty() ->
            "Speaker ${(dialogueCount % speakerColorPalette.size) + 1}"
          else -> "Speaker 1"
        }
        val colorHex = colorToHex(activeColor)

        // Attach annotations covering the full dialogue span (preserved across subSequence page splits!)
        addStringAnnotation(
          tag = DIALOGUE_BG_ANNOTATION_TAG,
          annotation = colorHex,
          start = span.start,
          end = span.end
        )
        addStringAnnotation(
          tag = DIALOGUE_SPEAKER_ANNOTATION_TAG,
          annotation = speakerLabel,
          start = span.start,
          end = span.end
        )

        // Opening bracket / quote
        addStyle(
          style = SpanStyle(
            color = activeColor.copy(alpha = 0.95f),
            fontWeight = FontWeight.SemiBold
          ),
          start = span.start,
          end = span.start + 1
        )

        // Inner dialogue text (inherits reader's body FontWeight!)
        if (span.end - 1 > span.start + 1) {
          addStyle(
            style = SpanStyle(
              color = activeColor
            ),
            start = span.start + 1,
            end = span.end - 1
          )
        }

        // Closing bracket / quote
        addStyle(
          style = SpanStyle(
            color = activeColor.copy(alpha = 0.95f),
            fontWeight = FontWeight.SemiBold
          ),
          start = span.end - 1,
          end = span.end
        )

        dialogueCount++
      }
    }
  }

  private fun findSpeakerRuleMatch(
    text: String,
    quoteStart: Int,
    rules: Map<String, String>
  ): SpeakerRuleMatch? {
    if (rules.isEmpty() || quoteStart <= 0) return null
    val lineStart = text.lastIndexOf('\n', (quoteStart - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
    val lookbackStart = maxOf(lineStart, quoteStart - 32)
    val prefix = text.substring(lookbackStart, quoteStart)

    // Pick the rule whose speaker keyword appears closest to the opening quote
    var bestIndex = -1
    var bestSpeaker: String? = null
    var bestHex: String? = null
    for ((speaker, hex) in rules) {
      val trimmed = speaker.trim()
      if (trimmed.isEmpty()) continue
      val idx = prefix.lastIndexOf(trimmed)
      if (idx > bestIndex) {
        bestIndex = idx
        bestSpeaker = trimmed
        bestHex = hex
      }
    }
    return if (bestSpeaker != null && bestHex != null) {
      SpeakerRuleMatch(
        speakerName = bestSpeaker,
        color = ReaderSettings.parseColorSafe(bestHex)
      )
    } else {
      null
    }
  }

  fun countDialogues(text: String): Int = findDialogueSpans(text).size
}
