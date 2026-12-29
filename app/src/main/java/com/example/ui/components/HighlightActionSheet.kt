package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.HighlightEntity
import com.example.preferences.ReaderSettings
import com.example.ui.theme.isPixelStyle

data class SentenceSpan(
  val text: String,
  val startInParagraph: Int,
  val endInParagraph: Int
)

val HIGHLIGHT_COLOR_PALETTE: List<Pair<String, String>> = listOf(
  "#FDE68A" to "琥珀黄",
  "#BBF7D0" to "青柠绿",
  "#BFDBFE" to "雾海蓝",
  "#FECDD3" to "珊瑚粉"
)

/**
 * Splits a paragraph into individual selectable sentences while preserving exact offsets
 * relative to the source paragraph so highlights map cleanly onto chapter text.
 */
fun splitIntoSelectableSentences(paragraph: String): List<SentenceSpan> {
  val trimmed = paragraph.trim()
  if (trimmed.isEmpty()) return emptyList()

  val result = mutableListOf<SentenceSpan>()
  val terminators = setOf('。', '！', '？', '；', '!', '?', ';', '\n')
  val closingQuotes = setOf('”', '’', '」', '』', '》', ')', '）', '"', '\'')
  var segStart = 0
  var i = 0
  while (i < paragraph.length) {
    val c = paragraph[i]
    val isEllipsis = c == '…' && (i + 1 >= paragraph.length || paragraph[i + 1] != '…')
    if (c in terminators || isEllipsis) {
      var end = i + 1
      while (end < paragraph.length && paragraph[end] in closingQuotes) {
        end++
      }
      val slice = paragraph.substring(segStart, end)
      val clean = slice.trim()
      if (clean.isNotEmpty()) {
        val leadWs = slice.indexOf(clean.first()).coerceAtLeast(0)
        result.add(
          SentenceSpan(
            text = clean,
            startInParagraph = segStart + leadWs,
            endInParagraph = segStart + leadWs + clean.length
          )
        )
      }
      segStart = end
      i = end
      continue
    }
    i++
  }

  if (segStart < paragraph.length) {
    val tail = paragraph.substring(segStart)
    val clean = tail.trim()
    if (clean.isNotEmpty()) {
      val leadWs = tail.indexOf(clean.first()).coerceAtLeast(0)
      result.add(
        SentenceSpan(
          text = clean,
          startInParagraph = segStart + leadWs,
          endInParagraph = segStart + leadWs + clean.length
        )
      )
    }
  }

  return if (result.isEmpty()) {
    val leadWs = paragraph.indexOf(trimmed.first()).coerceAtLeast(0)
    listOf(SentenceSpan(trimmed, leadWs, leadWs + trimmed.length))
  } else {
    result
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HighlightActionSheetContent(
  paragraphText: String,
  paragraphStartOffset: Int,
  existingHighlight: HighlightEntity? = null,
  onSave: (startOffset: Int, endOffset: Int, selectedText: String, colorHex: String, note: String, existingId: Long) -> Unit,
  onDelete: ((HighlightEntity) -> Unit)? = null,
  onCopied: () -> Unit = {},
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier
) {
  val sentences = remember(paragraphText) { splitIntoSelectableSentences(paragraphText) }
  var selectedIndices by remember(paragraphText, existingHighlight?.id) {
    val initial = if (existingHighlight != null) {
      val matched = sentences.indices.filter { idx ->
        val s = sentences[idx]
        existingHighlight.selectedText.contains(s.text) || s.text.contains(existingHighlight.selectedText)
      }.toSet()
      if (matched.isNotEmpty()) matched else sentences.indices.toSet()
    } else {
      if (sentences.isNotEmpty()) setOf(0) else emptySet()
    }
    mutableStateOf(initial)
  }
  var selectedColorHex by remember(existingHighlight?.id) {
    mutableStateOf(existingHighlight?.colorHex ?: HIGHLIGHT_COLOR_PALETTE.first().first)
  }
  var noteText by remember(existingHighlight?.id) {
    mutableStateOf(existingHighlight?.note ?: "")
  }

  val clipboard = LocalClipboardManager.current
  val hairline = MaterialTheme.colorScheme.outlineVariant
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

  val resolvedSelection = remember(sentences, selectedIndices, paragraphText, paragraphStartOffset) {
    val sorted = selectedIndices.filter { it in sentences.indices }.sorted()
    if (sorted.isEmpty()) {
      val clean = paragraphText.trim()
      Triple(paragraphStartOffset, paragraphStartOffset + clean.length, clean)
    } else {
      val first = sentences[sorted.first()]
      val last = sentences[sorted.last()]
      val joined = if (sorted.size == last.let { sorted.last() - sorted.first() + 1 }) {
        paragraphText.substring(first.startInParagraph, last.endInParagraph).trim()
      } else {
        sorted.joinToString("") { sentences[it].text }
      }
      Triple(
        paragraphStartOffset + first.startInParagraph,
        paragraphStartOffset + last.endInParagraph,
        joined
      )
    }
  }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 20.dp)
      .padding(bottom = 16.dp)
      .verticalScroll(rememberScrollState())
      .testTag("highlight_action_sheet")
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = if (existingHighlight != null) "编辑划线与笔记" else "选句划线与批注",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semanticHeading()
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (sentences.size > 1) {
          val allSelected = selectedIndices.size == sentences.size
          TextButton(
            onClick = {
              selectedIndices = if (allSelected) setOf(0) else sentences.indices.toSet()
            },
            modifier = Modifier.testTag("highlight_select_all_button")
          ) {
            Text(if (allSelected) "仅选首句" else "全段选中", fontSize = 12.sp)
          }
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Default.Close, contentDescription = "关闭选句卡片", modifier = Modifier.size(20.dp))
        }
      }
    }

    Text(
      text = "点按下方句子自由组合划线范围（支持多选）",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(10.dp))

    // Selectable sentence chips
    val pixelStyle = isPixelStyle
    val highlightTint = ReaderSettings.parseColorSafe(selectedColorHex)
    val selectedChipAlpha = if (isDark) 0.24f else 0.42f
    Column(
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 200.dp)
        .verticalScroll(rememberScrollState())
    ) {
      sentences.forEachIndexed { idx, sentence ->
        val isSelected = idx in selectedIndices
        AccessibleSelectableCard(
          selected = isSelected,
          onClick = {
            selectedIndices = if (isSelected && selectedIndices.size > 1) {
              selectedIndices - idx
            } else {
              selectedIndices + idx
            }
          },
          mode = SelectableCardMode.MULTI_CHECKBOX,
          shape = RoundedCornerShape(if (pixelStyle) 20.dp else 12.dp),
          containerColor = if (isSelected) {
            highlightTint.copy(alpha = selectedChipAlpha)
          } else if (pixelStyle) {
            MaterialTheme.colorScheme.surfaceContainer
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
          },
          borderColor = if (isSelected) MaterialTheme.colorScheme.primary else hairline,
          selectedBorderWidth = 1.2.dp,
          unselectedBorderWidth = 0.5.dp,
          testTag = "highlight_sentence_$idx",
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = sentence.text,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
              lineHeight = 20.sp,
              maxLines = 4,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f)
            )
            if (isSelected) {
              Spacer(modifier = Modifier.width(8.dp))
              Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Highlight color picker + copy action
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      val highlightColorOptions = remember(HIGHLIGHT_COLOR_PALETTE) {
        HIGHLIGHT_COLOR_PALETTE.mapIndexed { idx, (hex, label) ->
          ColorSwatchOption(
            value = hex,
            label = label,
            color = ReaderSettings.parseColorSafe(hex),
            testTag = "highlight_color_$idx"
          )
        }
      }
      AccessibleColorSwatchRow(
        options = highlightColorOptions,
        selectedValue = selectedColorHex,
        onSelect = { selectedColorHex = it },
        swatchSize = 32.dp,
        spacing = 8.dp,
        unselectedBorderColor = hairline,
        checkmarkTint = Color(0xFF1F2937),
        checkmarkSize = 15.dp,
        modifier = Modifier.weight(1f, fill = false)
      )

      if (pixelStyle) {
        Button(
          onClick = {
            clipboard.setText(AnnotatedString(resolvedSelection.third))
            onCopied()
          },
          shape = CircleShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
          ),
          modifier = Modifier.testTag("highlight_copy_button")
        ) {
          Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("复制", fontSize = 12.sp)
        }
      } else {
        OutlinedButton(
          onClick = {
            clipboard.setText(AnnotatedString(resolvedSelection.third))
            onCopied()
          },
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
          modifier = Modifier.testTag("highlight_copy_button")
        ) {
          Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("复制", fontSize = 12.sp)
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    OutlinedTextField(
      value = noteText,
      onValueChange = { noteText = it },
      label = { Text("写下想法或批注（可选）", fontSize = 13.sp) },
      minLines = 2,
      maxLines = 4,
      shape = RoundedCornerShape(if (pixelStyle) 20.dp else 14.dp),
      colors = if (pixelStyle) {
        OutlinedTextFieldDefaults.colors(
          focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
          unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
          unfocusedBorderColor = Color.Transparent,
          focusedBorderColor = MaterialTheme.colorScheme.primary
        )
      } else {
        OutlinedTextFieldDefaults.colors()
      },
      modifier = Modifier
        .fillMaxWidth()
        .testTag("highlight_note_input")
    )

    Spacer(modifier = Modifier.height(14.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      if (existingHighlight != null && onDelete != null) {
        if (pixelStyle) {
          Button(
            onClick = { onDelete(existingHighlight) },
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.errorContainer,
              contentColor = MaterialTheme.colorScheme.onErrorContainer
            ),
            modifier = Modifier.testTag("highlight_delete_button")
          ) {
            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("删除", fontSize = 13.sp)
          }
        } else {
          OutlinedButton(
            onClick = { onDelete(existingHighlight) },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.80f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.testTag("highlight_delete_button")
          ) {
            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("删除", fontSize = 13.sp)
          }
        }
      }

      Button(
        onClick = {
          onSave(
            resolvedSelection.first,
            resolvedSelection.second,
            resolvedSelection.third,
            selectedColorHex,
            noteText,
            existingHighlight?.id ?: 0L
          )
        },
        enabled = resolvedSelection.third.isNotBlank(),
        shape = if (pixelStyle) CircleShape else RoundedCornerShape(12.dp),
        modifier = Modifier
          .weight(1f)
          .testTag("highlight_save_button")
      ) {
        Text(
          text = if (existingHighlight != null) "更新划线与笔记" else if (noteText.isNotBlank()) "保存划线与批注" else "添加划线高亮",
          fontSize = 14.sp,
          fontWeight = FontWeight.SemiBold
        )
      }
    }
  }
}
