package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Marks a composable as a semantic section heading so TalkBack users can jump between
 * screen titles, section headers, chapter titles, cards, sheets, and dialogs using
 * heading granularity (WCAG 2.2 SC 1.3.1 Info and Relationships).
 */
fun Modifier.semanticHeading(): Modifier = semantics { heading() }

/**
 * Marks a composable as a live region so TalkBack announces asynchronous status updates
 * without moving accessibility focus (WCAG 2.2 SC 4.1.3 Status Messages / SC 3.3.1 Error Identification).
 */
fun Modifier.liveStatus(mode: LiveRegionMode = LiveRegionMode.Polite): Modifier = semantics {
  liveRegion = mode
}

/**
 * Text composable that announces updates via Compose [LiveRegionMode] semantics.
 */
@Composable
fun LiveStatusText(
  text: String,
  modifier: Modifier = Modifier,
  mode: LiveRegionMode = LiveRegionMode.Polite,
  color: Color = Color.Unspecified,
  style: TextStyle = LocalTextStyle.current,
  fontWeight: FontWeight? = null,
  fontFamily: FontFamily? = null,
  maxLines: Int = Int.MAX_VALUE,
  overflow: TextOverflow = TextOverflow.Clip
) {
  Text(
    text = text,
    color = color,
    style = style,
    fontWeight = fontWeight,
    fontFamily = fontFamily,
    maxLines = maxLines,
    overflow = overflow,
    modifier = modifier.liveStatus(mode)
  )
}

/**
 * Shared modal bottom sheet header row that applies [Modifier.semanticHeading] to the sheet title
 * while preserving optional subtitle and trailing action buttons.
 */
@Composable
fun SheetHeaderRow(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
  titleColor: Color = MaterialTheme.colorScheme.onSurface,
  subtitleStyle: TextStyle = MaterialTheme.typography.labelSmall,
  subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  trailingActions: (@Composable RowScope.() -> Unit)? = null
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = titleStyle,
        fontWeight = FontWeight.SemiBold,
        color = titleColor,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semanticHeading()
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = subtitleStyle,
          color = subtitleColor,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
    if (trailingActions != null) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        content = trailingActions
      )
    }
  }
}

/**
 * Shared dialog title composable that exposes [Modifier.semanticHeading] to TalkBack.
 */
@Composable
fun DialogTitleText(
  text: String,
  modifier: Modifier = Modifier,
  fontWeight: FontWeight = FontWeight.SemiBold,
  fontFamily: FontFamily? = null,
  color: Color = Color.Unspecified,
  style: TextStyle = LocalTextStyle.current
) {
  Text(
    text = text,
    fontWeight = fontWeight,
    fontFamily = fontFamily,
    color = color,
    style = style,
    modifier = modifier.semanticHeading()
  )
}

/**
 * Shared vertically scrollable container for AlertDialog bodies so large system font scales
 * (up to 200%) never clip options or push dialog buttons off-screen (WCAG 2.2 SC 1.4.4).
 */
@Composable
fun ScrollableDialogContent(
  modifier: Modifier = Modifier,
  verticalSpacing: Dp = 8.dp,
  horizontalAlignment: Alignment.Horizontal = Alignment.Start,
  content: @Composable ColumnScope.() -> Unit
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(verticalSpacing),
    horizontalAlignment = horizontalAlignment,
    content = content
  )
}
