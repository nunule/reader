package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.isPixelStyle
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Fully rounded capsule segmented tab bar with a spring-animated gliding active pill.
 * Used consistently across both the Reader Settings sheet ("排版/外观/翻页/对话")
 * and the Table of Contents sheet ("目录/书签").
 */
@Composable
fun PillSegmentedTabBar(
  tabs: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  testTagPrefix: String,
  modifier: Modifier = Modifier
) {
  if (tabs.isEmpty()) return
  val safeIndex = selectedIndex.coerceIn(0, tabs.lastIndex)
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  val hairline = MaterialTheme.colorScheme.outlineVariant
  val pixelStyle = isPixelStyle

  Surface(
    color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.78f else 0.86f),
    shape = CircleShape,
    border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
  ) {
    val density = LocalDensity.current
    var innerWidthPx by remember { mutableIntStateOf(0) }
    val tabWidth = with(density) { (innerWidthPx.toFloat() / tabs.size.coerceAtLeast(1)).toDp() }
    val indicatorOffset by animateDpAsState(
      targetValue = tabWidth * safeIndex,
      animationSpec = spring(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow
      ),
      label = "${testTagPrefix}_pill_offset"
    )

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .padding(4.dp)
        .onSizeChanged { innerWidthPx = it.width }
    ) {
      // Smooth gliding full-capsule active indicator matching dynamic tab row height
      Box(modifier = Modifier.matchParentSize()) {
        if (innerWidthPx > 0) {
          Box(
            modifier = Modifier
              .offset(x = indicatorOffset)
              .width(tabWidth)
              .fillMaxHeight()
              .then(
                if (pixelStyle) Modifier
                else Modifier.shadow(
                  elevation = if (isDark) 2.dp else 3.dp,
                  shape = CircleShape,
                  ambientColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.12f),
                  spotColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.12f)
                )
              )
              .clip(CircleShape)
              .background(if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
              .then(
                if (pixelStyle) Modifier
                else Modifier.border(
                  width = 0.5.dp,
                  color = MaterialTheme.colorScheme.outline,
                  shape = CircleShape
                )
              )
          )
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        tabs.forEachIndexed { index, title ->
          val isSelected = safeIndex == index
          val textColor by animateColorAsState(
            targetValue = when {
              isSelected && pixelStyle -> MaterialTheme.colorScheme.onSecondaryContainer
              isSelected -> MaterialTheme.colorScheme.onSurface
              else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            animationSpec = tween(durationMillis = 180),
            label = "${testTagPrefix}_text_color_$index"
          )
          val interactionSource = remember { MutableInteractionSource() }

          Box(
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .clip(CircleShape)
              .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Tab,
                onClick = { onSelect(index) }
              )
              .padding(horizontal = 6.dp, vertical = 6.dp)
              .testTag("${testTagPrefix}_$index"),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = title,
              fontSize = 13.sp,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              color = textColor,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    }
  }
}

/**
 * Interactive right-edge draggable fast scrollbar for long LazyColumn lists (e.g. TOC chapters).
 * Supports both live scroll tracking and direct thumb dragging / track tapping with an optional
 * floating chapter preview bubble next to the thumb.
 */
@Composable
fun InteractiveFastScrollbar(
  listState: LazyListState,
  itemCount: Int,
  labelForIndex: (Int) -> String,
  modifier: Modifier = Modifier
) {
  if (itemCount <= 1) return

  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val accent = MaterialTheme.colorScheme.primary
  val hairline = MaterialTheme.colorScheme.outlineVariant

  var trackHeightPx by remember { mutableIntStateOf(0) }
  var isDragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(0f) }

  val visibleCount by remember {
    derivedStateOf {
      listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
    }
  }
  val maxFirstIndex = (itemCount - visibleCount).coerceAtLeast(1)

  val listFraction by remember(itemCount) {
    derivedStateOf {
      val firstIdx = listState.firstVisibleItemIndex
      val firstItemSize = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
      val sub = (listState.firstVisibleItemScrollOffset.toFloat() / firstItemSize.toFloat()).coerceIn(0f, 1f)
      ((firstIdx + sub) / maxFirstIndex.toFloat()).coerceIn(0f, 1f)
    }
  }

  val activeFraction = if (isDragging) dragFraction else listFraction
  val previewIndex = (activeFraction * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)

  val minThumbPx = with(density) { 44.dp.toPx() }
  val maxThumbPx = with(density) { 108.dp.toPx() }
  val thumbHeightPx = if (trackHeightPx > 0) {
    val proportional = trackHeightPx * (visibleCount.toFloat() / itemCount.toFloat())
    proportional.coerceIn(minThumbPx, maxThumbPx.coerceAtMost(trackHeightPx * 0.45f).coerceAtLeast(minThumbPx))
  } else {
    minThumbPx
  }
  val travelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
  val thumbOffsetY = (activeFraction * travelPx).roundToInt()

  fun jumpToFraction(rawFraction: Float) {
    val clamped = rawFraction.coerceIn(0f, 1f)
    dragFraction = clamped
    val targetIdx = (clamped * maxFirstIndex).roundToInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    scope.launch {
      listState.scrollToItem(targetIdx)
    }
  }

  val sectionStepItems = maxOf(visibleCount, (itemCount / 10).coerceAtLeast(1))
  val stepFraction = (sectionStepItems.toFloat() / maxFirstIndex.toFloat()).coerceIn(0.05f, 0.5f)
  fun stepSection(direction: Int) {
    val nextFraction = (activeFraction + direction * stepFraction).coerceIn(0f, 1f)
    jumpToFraction(nextFraction)
  }

  val scrollbarLabel = stringResource(R.string.a11y_toc_scrollbar)
  val setProgressLabel = stringResource(R.string.a11y_toc_scrollbar_set_progress)
  val prevSectionLabel = stringResource(R.string.a11y_toc_prev_section)
  val nextSectionLabel = stringResource(R.string.a11y_toc_next_section)
  val currentChapterLabel = labelForIndex(previewIndex)
  val chapterStateDesc = if (currentChapterLabel.isNotBlank()) {
    "$currentChapterLabel (${previewIndex + 1}/$itemCount)"
  } else {
    "${previewIndex + 1}/$itemCount"
  }

  Box(
    modifier = modifier
      .fillMaxHeight()
      .padding(vertical = 8.dp)
  ) {
    // Floating chapter preview bubble while scrubbing the right scrollbar
    AnimatedVisibility(
      visible = isDragging,
      enter = fadeIn(tween(120)),
      exit = fadeOut(tween(180)),
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(end = 52.dp, top = 48.dp)
        .offset {
          IntOffset(
            x = 0,
            y = (thumbOffsetY - 4).coerceIn(0, (trackHeightPx - with(density) { 44.dp.roundToPx() }).coerceAtLeast(0))
          )
        }
    ) {
      val pixelStyle = isPixelStyle
      Surface(
        color = if (pixelStyle) {
          MaterialTheme.colorScheme.inverseSurface
        } else {
          MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f)
        },
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = if (pixelStyle) CircleShape else RoundedCornerShape(14.dp),
        shadowElevation = if (pixelStyle) 2.dp else 6.dp,
        border = if (pixelStyle) null else BorderStroke(0.5.dp, hairline.copy(alpha = 0.25f)),
        modifier = Modifier.widthIn(min = 96.dp, max = 210.dp)
      ) {
        Text(
          text = currentChapterLabel,
          fontSize = 12.sp,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
      }
    }

    Column(
      horizontalAlignment = Alignment.End,
      modifier = Modifier
        .align(Alignment.CenterEnd)
        .fillMaxHeight()
    ) {
      // Single-pointer Previous Section button (48dp minimum touch target)
      IconButton(
        onClick = { stepSection(-1) },
        enabled = activeFraction > 0.001f,
        modifier = Modifier
          .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
          .testTag("toc_scrollbar_prev_section_button")
      ) {
        Icon(
          imageVector = Icons.Default.KeyboardArrowUp,
          contentDescription = prevSectionLabel,
          modifier = Modifier.size(20.dp)
        )
      }

      // Touch-friendly 30dp wide hit zone along the right edge with full semantics & keyboard navigation
      val scrollbarInteractionSource = remember { MutableInteractionSource() }
      val isScrollbarFocused by scrollbarInteractionSource.collectIsFocusedAsState()
      Box(
        modifier = Modifier
          .weight(1f)
          .width(30.dp)
          .accessibleFocusRing(
            isFocused = isScrollbarFocused,
            shape = RoundedCornerShape(8.dp),
            color = accent,
            width = 2.dp
          )
          .focusable(interactionSource = scrollbarInteractionSource)
          .semantics {
            contentDescription = scrollbarLabel
            stateDescription = chapterStateDesc
            progressBarRangeInfo = ProgressBarRangeInfo(
              current = activeFraction,
              range = 0f..1f,
              steps = (itemCount - 2).coerceAtLeast(0)
            )
            setProgress(label = setProgressLabel) { targetValue ->
              jumpToFraction(targetValue)
              true
            }
          }
          .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
              Key.PageUp -> {
                stepSection(-1)
                true
              }
              Key.PageDown -> {
                stepSection(1)
                true
              }
              Key.MoveHome, Key.Home -> {
                jumpToFraction(0f)
                true
              }
              Key.MoveEnd -> {
                jumpToFraction(1f)
                true
              }
              else -> false
            }
          }
          .onSizeChanged { trackHeightPx = it.height }
          .pointerInput(itemCount, trackHeightPx, thumbHeightPx) {
            detectTapGestures { offset ->
              if (trackHeightPx > 0) {
                val frac = ((offset.y - thumbHeightPx * 0.5f) / travelPx).coerceIn(0f, 1f)
                jumpToFraction(frac)
              }
            }
          }
          .pointerInput(itemCount, trackHeightPx, thumbHeightPx) {
            detectVerticalDragGestures(
              onDragStart = { offset ->
                isDragging = true
                if (trackHeightPx > 0) {
                  val frac = ((offset.y - thumbHeightPx * 0.5f) / travelPx).coerceIn(0f, 1f)
                  jumpToFraction(frac)
                }
              },
              onVerticalDrag = { change, _ ->
                change.consume()
                if (trackHeightPx > 0) {
                  val frac = ((change.position.y - thumbHeightPx * 0.5f) / travelPx).coerceIn(0f, 1f)
                  jumpToFraction(frac)
                }
              },
              onDragEnd = { isDragging = false },
              onDragCancel = { isDragging = false }
            )
          }
          .testTag("toc_fast_scrollbar"),
        contentAlignment = Alignment.TopEnd
      ) {
        // Subtle vertical rail track
        Box(
          modifier = Modifier
            .align(Alignment.CenterEnd)
            .padding(end = 6.dp)
            .fillMaxHeight()
            .width(3.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outline)
        )

        // Draggable capsule thumb
        val thumbHighlighted = isDragging || isScrollbarFocused
        Box(
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(end = 4.dp)
            .offset { IntOffset(x = 0, y = thumbOffsetY) }
            .width(if (thumbHighlighted) 8.dp else 6.dp)
            .height(with(density) { thumbHeightPx.toDp() })
            .clip(CircleShape)
            .background(
              if (thumbHighlighted) accent
              else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )
        )
      }

      // Single-pointer Next Section button (48dp minimum touch target)
      IconButton(
        onClick = { stepSection(1) },
        enabled = activeFraction < 0.999f,
        modifier = Modifier
          .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
          .testTag("toc_scrollbar_next_section_button")
      ) {
        Icon(
          imageVector = Icons.Default.KeyboardArrowDown,
          contentDescription = nextSectionLabel,
          modifier = Modifier.size(20.dp)
        )
      }
    }
  }
}
