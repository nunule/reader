package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Accessible switch row using a single merged [Modifier.toggleable] container with [Role.Switch]
 * and an inner [Switch] with `onCheckedChange = null`, so TalkBack announces the title, optional
 * subtitle, switch role, enabled state, and toggle value as one focusable control.
 */
@Composable
fun AccessibleSwitchRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  enabled: Boolean = true,
  compact: Boolean = false,
  leadingContent: (@Composable () -> Unit)? = null,
  titleStyle: TextStyle = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
  titleFontWeight: FontWeight = if (compact) FontWeight.Normal else FontWeight.Medium,
  titleColor: Color = if (compact) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
  subtitleStyle: TextStyle = MaterialTheme.typography.labelSmall,
  contentPadding: PaddingValues = if (compact) PaddingValues(0.dp) else PaddingValues(vertical = 4.dp),
  colors: SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
    uncheckedBorderColor = Color.Transparent
  ),
  switchTestTag: String? = null
) {
  val rowModifier = modifier
    .then(if (compact) Modifier else Modifier.fillMaxWidth())
    .heightIn(min = 48.dp)
    .toggleable(
      value = checked,
      enabled = enabled,
      role = Role.Switch,
      onValueChange = onCheckedChange
    )
    .then(if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier)
    .padding(contentPadding)

  val resolvedTitleColor = if (enabled) {
    titleColor
  } else if (titleColor != Color.Unspecified) {
    titleColor.copy(alpha = 0.5f)
  } else {
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
  }

  val resolvedSubtitleColor = if (enabled) {
    MaterialTheme.colorScheme.onSurfaceVariant
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
  }

  Row(
    modifier = rowModifier,
    horizontalArrangement = if (compact) Arrangement.Start else Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    if (compact) {
      Text(
        text = title,
        style = titleStyle,
        fontWeight = titleFontWeight,
        color = resolvedTitleColor,
        modifier = Modifier.padding(end = 6.dp)
      )
      Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        colors = colors
      )
    } else {
      if (leadingContent != null) {
        leadingContent()
        Spacer(modifier = Modifier.width(12.dp))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = titleStyle,
          fontWeight = titleFontWeight,
          color = resolvedTitleColor
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = subtitleStyle,
            color = resolvedSubtitleColor
          )
        }
      }
      Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        colors = colors
      )
    }
  }
}

/**
 * Represents a single color swatch option with a stable [value] (e.g., hex code),
 * a human-readable localized [label] for screen readers and visible cues, and its [color].
 */
data class ColorSwatchOption(
  val value: String,
  val label: String,
  val color: Color,
  val testTag: String? = null
)

/**
 * Accessible color swatch selector using [Modifier.selectableGroup] on the swatch container,
 * [Modifier.selectable] with [Role.RadioButton] and a permanent color name `contentDescription`
 * on every swatch (selected or unselected), decorative checkmark icons (`contentDescription = null`),
 * 48dp minimum touch targets, and a visible active color label so color is never the sole cue.
 */
@Composable
fun AccessibleColorSwatchRow(
  options: List<ColorSwatchOption>,
  selectedValue: String,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
  swatchSize: Dp = 34.dp,
  spacing: Dp = 10.dp,
  scrollable: Boolean = false,
  selectedBorderColor: Color = MaterialTheme.colorScheme.onSurface,
  unselectedBorderColor: Color? = null,
  checkmarkTint: Color = Color.White,
  checkmarkSize: Dp = 16.dp,
  showActiveLabel: Boolean = true,
  activeLabelPrefix: String = "当前颜色：",
  activeLabelTestTag: String? = null,
  groupTestTag: String? = null
) {
  val activeOption = options.firstOrNull { it.value.equals(selectedValue, ignoreCase = true) }

  Column(modifier = modifier) {
    if (scrollable) {
      LazyRow(
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .fillMaxWidth()
          .selectableGroup()
          .then(if (groupTestTag != null) Modifier.testTag(groupTestTag) else Modifier)
      ) {
        items(options, key = { it.value }) { option ->
          AccessibleColorSwatchItem(
            option = option,
            selected = selectedValue.equals(option.value, ignoreCase = true),
            onSelect = { onSelect(option.value) },
            swatchSize = swatchSize,
            selectedBorderColor = selectedBorderColor,
            unselectedBorderColor = unselectedBorderColor,
            checkmarkTint = checkmarkTint,
            checkmarkSize = checkmarkSize
          )
        }
      }
    } else {
      Row(
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .selectableGroup()
          .then(if (groupTestTag != null) Modifier.testTag(groupTestTag) else Modifier)
      ) {
        options.forEach { option ->
          AccessibleColorSwatchItem(
            option = option,
            selected = selectedValue.equals(option.value, ignoreCase = true),
            onSelect = { onSelect(option.value) },
            swatchSize = swatchSize,
            selectedBorderColor = selectedBorderColor,
            unselectedBorderColor = unselectedBorderColor,
            checkmarkTint = checkmarkTint,
            checkmarkSize = checkmarkSize
          )
        }
      }
    }

    if (showActiveLabel && activeOption != null) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "$activeLabelPrefix${activeOption.label}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (activeLabelTestTag != null) Modifier.testTag(activeLabelTestTag) else Modifier
      )
    }
  }
}

@Composable
private fun AccessibleColorSwatchItem(
  option: ColorSwatchOption,
  selected: Boolean,
  onSelect: () -> Unit,
  swatchSize: Dp,
  selectedBorderColor: Color,
  unselectedBorderColor: Color?,
  checkmarkTint: Color,
  checkmarkSize: Dp
) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .semantics {
        contentDescription = option.label
      }
      .selectable(
        selected = selected,
        role = Role.RadioButton,
        onClick = onSelect
      )
      .then(if (option.testTag != null) Modifier.testTag(option.testTag) else Modifier),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .size(swatchSize)
        .clip(CircleShape)
        .background(option.color)
        .then(
          when {
            selected -> Modifier.border(2.dp, selectedBorderColor, CircleShape)
            unselectedBorderColor != null -> Modifier.border(0.5.dp, unselectedBorderColor, CircleShape)
            else -> Modifier
          }
        ),
      contentAlignment = Alignment.Center
    ) {
      if (selected) {
        Icon(
          imageVector = Icons.Default.Check,
          contentDescription = null,
          tint = checkmarkTint,
          modifier = Modifier.size(checkmarkSize)
        )
      }
    }
  }
}

/**
 * Accessible Material 3 [Slider] wrapper that requires a clear [contentDescription] and a
 * human-readable unit-formatted [stateDescription] for TalkBack announcements.
 */
@Composable
fun AccessibleSlider(
  value: Float,
  onValueChange: (Float) -> Unit,
  contentDescription: String,
  stateDescription: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
  steps: Int = 0,
  onValueChangeFinished: (() -> Unit)? = null,
  colors: SliderColors = SliderDefaults.colors()
) {
  Slider(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier.semantics {
      this.contentDescription = contentDescription
      this.stateDescription = stateDescription
    },
    enabled = enabled,
    valueRange = valueRange,
    steps = steps,
    onValueChangeFinished = onValueChangeFinished,
    colors = colors
  )
}
