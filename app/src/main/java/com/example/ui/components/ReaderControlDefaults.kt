package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.example.ui.theme.isPixelStyle

object ReaderControlDefaults {

  @Composable
  fun switchColors(
    appleUncheckedBorderColor: Color = Color.Transparent
  ): SwitchColors {
    val pixelStyle = isPixelStyle
    return if (pixelStyle) {
      SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary,
        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        uncheckedBorderColor = MaterialTheme.colorScheme.outline
      )
    } else {
      SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary,
        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
        uncheckedBorderColor = appleUncheckedBorderColor
      )
    }
  }

  @Composable
  fun sliderColors(
    accentColor: Color = MaterialTheme.colorScheme.primary
  ): SliderColors {
    val pixelStyle = isPixelStyle
    return SliderDefaults.colors(
      thumbColor = accentColor,
      activeTrackColor = accentColor,
      inactiveTrackColor = if (pixelStyle) {
        MaterialTheme.colorScheme.surfaceContainerHighest
      } else {
        MaterialTheme.colorScheme.surfaceVariant
      }
    )
  }

  @Composable
  fun filterChipShape(appleShape: Shape = CircleShape): Shape {
    return if (isPixelStyle) RoundedCornerShape(10.dp) else appleShape
  }

  @Composable
  fun filterChipColors(
    appleContainerColor: Color = Color.Transparent,
    appleLabelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    appleSelectedContainerColor: Color = MaterialTheme.colorScheme.primary,
    appleSelectedLabelColor: Color = MaterialTheme.colorScheme.onPrimary,
    pixelContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow
  ): SelectableChipColors {
    return if (isPixelStyle) {
      FilterChipDefaults.filterChipColors(
        containerColor = pixelContainerColor,
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
      )
    } else {
      FilterChipDefaults.filterChipColors(
        containerColor = appleContainerColor,
        labelColor = appleLabelColor,
        selectedContainerColor = appleSelectedContainerColor,
        selectedLabelColor = appleSelectedLabelColor
      )
    }
  }

  @Composable
  fun filterChipBorder(
    enabled: Boolean = true,
    selected: Boolean,
    appleBorder: BorderStroke? = FilterChipDefaults.filterChipBorder(
      enabled = enabled,
      selected = selected
    )
  ): BorderStroke? {
    return if (isPixelStyle) null else appleBorder
  }

  @Composable
  fun inputChipShape(appleShape: Shape = CircleShape): Shape {
    return if (isPixelStyle) RoundedCornerShape(10.dp) else appleShape
  }

  @Composable
  fun inputChipColors(
    appleContainerColor: Color = Color.Transparent,
    appleLabelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    appleSelectedContainerColor: Color = MaterialTheme.colorScheme.primary,
    appleSelectedLabelColor: Color = MaterialTheme.colorScheme.onPrimary,
    pixelContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow
  ): SelectableChipColors {
    return if (isPixelStyle) {
      InputChipDefaults.inputChipColors(
        containerColor = pixelContainerColor,
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
      )
    } else {
      InputChipDefaults.inputChipColors(
        containerColor = appleContainerColor,
        labelColor = appleLabelColor,
        selectedContainerColor = appleSelectedContainerColor,
        selectedLabelColor = appleSelectedLabelColor
      )
    }
  }

  @Composable
  fun inputChipBorder(
    enabled: Boolean = true,
    selected: Boolean,
    appleBorder: BorderStroke? = InputChipDefaults.inputChipBorder(
      enabled = enabled,
      selected = selected
    )
  ): BorderStroke? {
    return if (isPixelStyle) null else appleBorder
  }
}
