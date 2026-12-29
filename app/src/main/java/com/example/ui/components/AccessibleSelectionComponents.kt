package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.isPixelStyle

/**
 * Shared accessible segmented control supporting both Pixel Material You and Apple Liquid Glass
 * themes. Enforces [Modifier.selectableGroup], [Modifier.selectable] with [Role.Tab], a 48dp
 * minimum interactive target height (WCAG 2.2 SC 2.5.8), scalable text without single-line
 * clipping (WCAG 2.2 SC 1.4.4), and non-color active cues (bold weight + border/elevation).
 */
@Composable
fun AccessibleSegmentedControl(
  options: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  fillMaxWidth: Boolean = true,
  compact: Boolean = false,
  pixelContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
  appleContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
  appleContainerCornerRadius: Dp = 12.dp,
  appleItemCornerRadius: Dp = 9.dp,
  fontSize: TextUnit = 12.sp,
  fontFamily: FontFamily? = PlusJakartaSansFontFamily,
  containerTestTag: String? = null,
  itemTestTags: List<String>? = null
) {
  if (options.isEmpty()) return
  val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)
  val pixelStyle = isPixelStyle
  val hairline = MaterialTheme.colorScheme.outlineVariant

  val containerShape = when {
    compact || pixelStyle -> CircleShape
    else -> RoundedCornerShape(appleContainerCornerRadius)
  }
  val itemShape = when {
    compact || pixelStyle -> CircleShape
    else -> RoundedCornerShape(appleItemCornerRadius)
  }

  Surface(
    color = if (pixelStyle) pixelContainerColor else appleContainerColor,
    shape = containerShape,
    border = if (!pixelStyle && compact) BorderStroke(0.5.dp, hairline) else null,
    modifier = modifier
      .then(if (fillMaxWidth) Modifier.fillMaxWidth() else Modifier)
      .then(if (containerTestTag != null) Modifier.testTag(containerTestTag) else Modifier)
  ) {
    Row(
      modifier = Modifier
        .then(if (fillMaxWidth) Modifier.fillMaxWidth() else Modifier)
        .selectableGroup()
        .padding(if (compact) 2.dp else if (pixelStyle) 4.dp else 3.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      options.forEachIndexed { index, label ->
        val isSelected = index == safeIndex
        val itemTag = itemTestTags?.getOrNull(index)
        Surface(
          color = when {
            isSelected && pixelStyle -> MaterialTheme.colorScheme.secondaryContainer
            isSelected -> MaterialTheme.colorScheme.surface
            else -> Color.Transparent
          },
          shape = itemShape,
          border = if (isSelected && !pixelStyle) {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline)
          } else {
            null
          },
          shadowElevation = if (isSelected && !pixelStyle) 1.dp else 0.dp,
          modifier = Modifier
            .then(if (fillMaxWidth) Modifier.weight(1f) else Modifier)
            .heightIn(min = 48.dp)
            .clip(itemShape)
            .selectable(
              selected = isSelected,
              role = Role.Tab,
              onClick = { onSelect(index) }
            )
            .then(if (itemTag != null) Modifier.testTag(itemTag) else Modifier)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(
              horizontal = if (compact) 12.dp else 8.dp,
              vertical = 6.dp
            )
          ) {
            Text(
              text = label,
              fontSize = fontSize,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
              color = when {
                isSelected && pixelStyle -> MaterialTheme.colorScheme.onSecondaryContainer
                isSelected -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
              },
              fontFamily = fontFamily,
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
 * Shared accessible radio option row for single-select pickers and dialogs.
 * Applies [Modifier.selectable] with [Role.RadioButton] and 48dp minimum height on the full row
 * so TalkBack focuses a single merged node. Any leading [RadioButton] is rendered with
 * `onClick = null` and [Modifier.clearAndSetSemantics] to avoid nested focus targets.
 *
 * Callers must wrap groups of [AccessibleRadioOptionRow] inside a [Modifier.selectableGroup] container.
 */
@Composable
fun AccessibleRadioOptionRow(
  title: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  showRadioButton: Boolean = false,
  showCheckmark: Boolean = !showRadioButton,
  titleFontFamily: FontFamily? = null,
  leadingContent: (@Composable () -> Unit)? = null,
  shape: Shape = if (isPixelStyle) RoundedCornerShape(16.dp) else RoundedCornerShape(12.dp),
  selectedContainerColor: Color = if (isPixelStyle) {
    MaterialTheme.colorScheme.secondaryContainer
  } else {
    MaterialTheme.colorScheme.surfaceVariant
  },
  unselectedContainerColor: Color = Color.Transparent,
  selectedBorder: BorderStroke? = null,
  unselectedBorder: BorderStroke? = null,
  contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
  testTag: String? = null
) {
  val pixelStyle = isPixelStyle
  val accent = if (pixelStyle && selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary
  Surface(
    color = if (selected) selectedContainerColor else unselectedContainerColor,
    shape = shape,
    border = if (selected) selectedBorder else unselectedBorder,
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clip(shape)
      .selectable(
        selected = selected,
        role = Role.RadioButton,
        onClick = onClick
      )
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(contentPadding),
      verticalAlignment = Alignment.CenterVertically
    ) {
      if (showRadioButton) {
        RadioButton(
          selected = selected,
          onClick = null,
          modifier = Modifier.clearAndSetSemantics {}
        )
        Spacer(modifier = Modifier.width(8.dp))
      }
      if (leadingContent != null) {
        leadingContent()
        Spacer(modifier = Modifier.width(12.dp))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyMedium,
          fontFamily = titleFontFamily,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
          color = if (pixelStyle && selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
          } else {
            MaterialTheme.colorScheme.onSurface
          }
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = if (pixelStyle && selected) {
              MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.80f)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            }
          )
        }
      }
      if (showCheckmark && selected) {
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
          imageVector = Icons.Default.Check,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(18.dp)
        )
      }
    }
  }
}

enum class SelectableCardMode {
  SINGLE_RADIO,
  MULTI_CHECKBOX
}

/**
 * Shared accessible selectable card supporting both single-select ([Role.RadioButton]) and
 * multi-select ([Role.Checkbox]) modes, 48dp minimum touch targets, and non-color selection cues.
 */
@Composable
fun AccessibleSelectableCard(
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  mode: SelectableCardMode = SelectableCardMode.SINGLE_RADIO,
  shape: Shape = if (isPixelStyle) RoundedCornerShape(16.dp) else RoundedCornerShape(14.dp),
  containerColor: Color = if (isPixelStyle) {
    if (selected) {
      MaterialTheme.colorScheme.secondaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    }
  } else {
    if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
    } else {
      MaterialTheme.colorScheme.surface
    }
  },
  borderColor: Color = if (selected) {
    MaterialTheme.colorScheme.primary
  } else {
    MaterialTheme.colorScheme.outlineVariant
  },
  selectedBorderWidth: Dp = 1.5.dp,
  unselectedBorderWidth: Dp = 0.5.dp,
  testTag: String? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val pixelStyle = isPixelStyle
  val selectionModifier = when (mode) {
    SelectableCardMode.SINGLE_RADIO -> Modifier.selectable(
      selected = selected,
      role = Role.RadioButton,
      onClick = onClick
    )
    SelectableCardMode.MULTI_CHECKBOX -> Modifier.toggleable(
      value = selected,
      role = Role.Checkbox,
      onValueChange = { onClick() }
    )
  }

  Surface(
    color = containerColor,
    shape = shape,
    border = if (pixelStyle && !selected) {
      null
    } else {
      BorderStroke(
        width = if (selected) selectedBorderWidth else unselectedBorderWidth,
        color = borderColor
      )
    },
    modifier = modifier
      .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
      .clip(shape)
      .then(selectionModifier)
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
  ) {
    Column(content = content)
  }
}
