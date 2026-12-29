package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.isPixelStyle
import com.example.viewmodel.BookSearchHit
import kotlinx.coroutines.delay

@Composable
fun ReaderSearchSheetContent(
  bookTitle: String,
  onSearch: suspend (String) -> List<BookSearchHit>,
  onSelectHit: (BookSearchHit) -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier
) {
  var query by remember { mutableStateOf("") }
  var results by remember { mutableStateOf<List<BookSearchHit>>(emptyList()) }
  var isSearching by remember { mutableStateOf(false) }

  LaunchedEffect(query) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
      results = emptyList()
      isSearching = false
      return@LaunchedEffect
    }
    isSearching = true
    delay(180)
    results = onSearch(trimmed)
    isSearching = false
  }

  val pixelStyle = isPixelStyle
  val accent = MaterialTheme.colorScheme.primary
  val hairline = MaterialTheme.colorScheme.outlineVariant
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  val matchFgColor = if (pixelStyle) {
    MaterialTheme.colorScheme.onTertiaryContainer
  } else if (isDark) {
    Color(0xFFFEF08A)
  } else {
    accent
  }
  val matchBgColor = if (pixelStyle) {
    MaterialTheme.colorScheme.tertiaryContainer
  } else if (isDark) {
    Color(0xFF4A3808)
  } else {
    Color(0xFFFDE68A).copy(alpha = 0.55f)
  }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .fillMaxHeight(0.84f)
      .navigationBarsPadding()
      .testTag("reader_search_sheet")
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 20.dp, end = 12.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "书内全文搜索",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.semanticHeading()
        )
        if (bookTitle.isNotBlank()) {
          Text(
            text = bookTitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
      IconButton(
        onClick = onClose,
        modifier = Modifier.testTag("reader_search_close_button")
      ) {
        Icon(Icons.Default.Close, contentDescription = "关闭搜索", modifier = Modifier.size(20.dp))
      }
    }

    OutlinedTextField(
      value = query,
      onValueChange = { query = it },
      label = { Text("搜索书内内容") },
      placeholder = { Text("输入关键词搜索全书章节…", fontSize = 14.sp) },
      leadingIcon = {
        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
      },
      trailingIcon = {
        if (query.isNotEmpty()) {
          IconButton(onClick = { query = "" }) {
            Icon(Icons.Default.Close, contentDescription = "清空关键词", modifier = Modifier.size(18.dp))
          }
        }
      },
      singleLine = true,
      shape = CircleShape,
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = if (pixelStyle) Color.Transparent else MaterialTheme.colorScheme.outline,
        focusedContainerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
      ),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .testTag("reader_search_input")
    )

    Spacer(modifier = Modifier.height(10.dp))

    if (query.isNotBlank()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 22.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = if (isSearching) "正在搜索全书…" else "共找到 ${results.size} 处匹配",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier
            .liveStatus(LiveRegionMode.Polite)
            .testTag("reader_search_count")
        )
        if (isSearching) {
          CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        }
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    when {
      query.isBlank() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "输入人物、台词或关键词，快速定位到对应段落",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
      !isSearching && results.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "未在全书中找到「${query.trim()}」",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.liveStatus(LiveRegionMode.Polite)
          )
        }
      }
      else -> {
        LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .testTag("reader_search_results_list")
        ) {
          itemsIndexed(
            items = results,
            key = { idx, hit -> "${hit.chapterIndex}_${hit.charOffset}_$idx" }
          ) { idx, hit ->
            val highlightedSnippet = remember(hit.snippet, hit.matchStartInSnippet, hit.matchLength, matchFgColor, matchBgColor) {
              buildAnnotatedString {
                val start = hit.matchStartInSnippet.coerceIn(0, hit.snippet.length)
                val end = (start + hit.matchLength).coerceIn(start, hit.snippet.length)
                append(hit.snippet.substring(0, start))
                withStyle(
                  SpanStyle(
                    color = matchFgColor,
                    fontWeight = FontWeight.Bold,
                    background = matchBgColor
                  )
                ) {
                  append(hit.snippet.substring(start, end))
                }
                append(hit.snippet.substring(end))
              }
            }

            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectHit(hit) }
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .testTag("reader_search_hit_$idx")
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = hit.chapterTitle,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                  color = if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                  shape = if (pixelStyle) CircleShape else RoundedCornerShape(6.dp)
                ) {
                  Text(
                    text = "第 ${hit.chapterIndex + 1} 章",
                    fontSize = 10.sp,
                    color = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
              }
              Spacer(modifier = Modifier.height(5.dp))
              Text(
                text = highlightedSnippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 19.sp
              )
            }
            HorizontalDivider(
              modifier = Modifier.padding(horizontal = 20.dp),
              thickness = 0.5.dp,
              color = hairline.copy(alpha = 0.6f)
            )
          }
        }
      }
    }
  }
}
