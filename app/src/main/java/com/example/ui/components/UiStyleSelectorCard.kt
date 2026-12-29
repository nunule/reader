package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.preferences.AppUiStyle
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.isPixelStyle
import com.example.ui.theme.md_theme_dark_background
import com.example.ui.theme.md_theme_dark_outlineVariant
import com.example.ui.theme.md_theme_dark_primary
import com.example.ui.theme.md_theme_dark_surface
import com.example.ui.theme.md_theme_light_background
import com.example.ui.theme.md_theme_light_outlineVariant
import com.example.ui.theme.md_theme_light_primary
import com.example.ui.theme.md_theme_light_surface
import com.example.ui.theme.pixel_dark_background
import com.example.ui.theme.pixel_dark_primary
import com.example.ui.theme.pixel_dark_primaryContainer
import com.example.ui.theme.pixel_dark_secondaryContainer
import com.example.ui.theme.pixel_dark_surfaceContainer
import com.example.ui.theme.pixel_dark_surfaceContainerLow
import com.example.ui.theme.pixel_light_background
import com.example.ui.theme.pixel_light_primary
import com.example.ui.theme.pixel_light_primaryContainer
import com.example.ui.theme.pixel_light_secondaryContainer
import com.example.ui.theme.pixel_light_surfaceContainer
import com.example.ui.theme.pixel_light_surfaceContainerLow

/**
 * Visual side-by-side UI style picker rendered in 个人中心 (SettingsScreen).
 * Allows instant switching between Apple Liquid Glass and Google Pixel Material You styles.
 */
@Composable
fun UiStyleSelectorSection(
  selectedStyle: AppUiStyle,
  onSelectStyle: (AppUiStyle) -> Unit,
  modifier: Modifier = Modifier
) {
  val pixelStyle = isPixelStyle
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 14.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(if (pixelStyle) CircleShape else RoundedCornerShape(9.dp))
          .background(if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.Style,
          contentDescription = null,
          tint = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.size(17.dp)
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "界面设计风格",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = "实时切换整套页面卡片、配色与底部导航形态",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .selectableGroup(),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      UiStylePreviewOptionCard(
        style = AppUiStyle.APPLE_LIQUID_GLASS,
        isSelected = selectedStyle == AppUiStyle.APPLE_LIQUID_GLASS,
        isDark = isDark,
        onClick = { onSelectStyle(AppUiStyle.APPLE_LIQUID_GLASS) },
        modifier = Modifier
          .weight(1f)
          .testTag("ui_style_apple_liquid_glass")
      )

      UiStylePreviewOptionCard(
        style = AppUiStyle.PIXEL_MATERIAL_YOU,
        isSelected = selectedStyle == AppUiStyle.PIXEL_MATERIAL_YOU,
        isDark = isDark,
        onClick = { onSelectStyle(AppUiStyle.PIXEL_MATERIAL_YOU) },
        modifier = Modifier
          .weight(1f)
          .testTag("ui_style_pixel_material_you")
      )
    }
  }
}

@Composable
private fun UiStylePreviewOptionCard(
  style: AppUiStyle,
  isSelected: Boolean,
  isDark: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val pixelActive = isPixelStyle
  val borderColor by animateColorAsState(
    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
    animationSpec = tween(180),
    label = "ui_style_border_${style.name}"
  )
  val cardBg by animateColorAsState(
    targetValue = when {
      isSelected && pixelActive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
      isSelected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
      pixelActive -> MaterialTheme.colorScheme.surfaceContainerLowest
      else -> MaterialTheme.colorScheme.surface
    },
    animationSpec = tween(180),
    label = "ui_style_bg_${style.name}"
  )

  val cardShape = RoundedCornerShape(if (pixelActive) 20.dp else 14.dp)

  Surface(
    shape = cardShape,
    color = cardBg,
    border = BorderStroke(if (isSelected) 1.8.dp else 0.75.dp, borderColor),
    modifier = modifier
      .clip(cardShape)
      .selectable(
        selected = isSelected,
        role = Role.RadioButton,
        onClick = onClick
      )
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      // Miniature interactive-style visual mockup preview
      if (style == AppUiStyle.APPLE_LIQUID_GLASS) {
        AppleLiquidGlassMiniPreview(isDark = isDark)
      } else {
        PixelMaterialYouMiniPreview(isDark = isDark)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = style.label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = PlusJakartaSansFontFamily,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
          )
          Text(
            text = if (style == AppUiStyle.APPLE_LIQUID_GLASS) "悬浮磨砂胶囊" else "Material You",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
          )
        }

        if (isSelected) {
          Box(
            modifier = Modifier
              .size(20.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Check,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(13.dp)
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AppleLiquidGlassMiniPreview(isDark: Boolean) {
  val bg = if (isDark) md_theme_dark_background else md_theme_light_background
  val card = if (isDark) md_theme_dark_surface else md_theme_light_surface
  val border = if (isDark) md_theme_dark_outlineVariant else md_theme_light_outlineVariant
  val accent = if (isDark) md_theme_dark_primary else md_theme_light_primary

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(82.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(bg)
      .border(0.5.dp, border, RoundedCornerShape(10.dp))
      .padding(7.dp)
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
      // Hairline monochrome hero card
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(26.dp)
          .clip(RoundedCornerShape(7.dp))
          .background(card)
          .border(0.5.dp, border, RoundedCornerShape(7.dp))
          .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          Box(
            modifier = Modifier
              .size(12.dp, 16.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(accent.copy(alpha = 0.85f))
          )
          Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
              modifier = Modifier
                .width(38.dp)
                .height(3.5.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.72f))
            )
            Box(
              modifier = Modifier
                .width(24.dp)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.30f))
            )
          }
        }
      }

      // Two minimalist hairline book rows
      Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(2) {
          Box(
            modifier = Modifier
              .weight(1f)
              .height(15.dp)
              .clip(RoundedCornerShape(5.dp))
              .background(card)
              .border(0.5.dp, border, RoundedCornerShape(5.dp))
          )
        }
      }
    }

    // Circular black FAB
    Box(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(bottom = 17.dp, end = 2.dp)
        .size(11.dp)
        .clip(CircleShape)
        .background(accent)
    )

    // Floating Liquid Glass capsule dock
    Box(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth(0.84f)
        .height(14.dp)
        .clip(CircleShape)
        .background(card.copy(alpha = 0.92f))
        .border(0.75.dp, if (isDark) Color.White.copy(alpha = 0.25f) else Color.White, CircleShape)
        .padding(horizontal = 3.dp, vertical = 2.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .width(22.dp)
            .height(9.dp)
            .clip(CircleShape)
            .background(if (isDark) Color.White.copy(alpha = 0.2f) else accent.copy(alpha = 0.14f))
        )
        Box(
          modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.32f))
        )
        Box(
          modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.32f))
        )
      }
    }
  }
}

@Composable
private fun PixelMaterialYouMiniPreview(isDark: Boolean) {
  val bg = if (isDark) pixel_dark_background else pixel_light_background
  val primary = if (isDark) pixel_dark_primary else pixel_light_primary
  val primaryContainer = if (isDark) pixel_dark_primaryContainer else pixel_light_primaryContainer
  val secondaryContainer = if (isDark) pixel_dark_secondaryContainer else pixel_light_secondaryContainer
  val cardLow = if (isDark) pixel_dark_surfaceContainerLow else pixel_light_surfaceContainerLow
  val navBg = if (isDark) pixel_dark_surfaceContainer else pixel_light_surfaceContainer

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(82.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(bg)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 7.dp, end = 7.dp, top = 7.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
      // Expressive rounded primaryContainer hero card (zero border)
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(28.dp)
          .clip(RoundedCornerShape(11.dp))
          .background(primaryContainer)
          .padding(horizontal = 7.dp),
        contentAlignment = Alignment.CenterStart
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          Box(
            modifier = Modifier
              .size(12.dp, 16.dp)
              .clip(RoundedCornerShape(4.dp))
              .background(primary)
          )
          Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
              modifier = Modifier
                .width(40.dp)
                .height(3.5.dp)
                .clip(CircleShape)
                .background(primary.copy(alpha = 0.85f))
            )
            Box(
              modifier = Modifier
                .width(26.dp)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(primary.copy(alpha = 0.38f))
            )
          }
        }
      }

      // Borderless tonal surfaceContainerLow cards
      Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(2) {
          Box(
            modifier = Modifier
              .weight(1f)
              .height(15.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(cardLow)
          )
        }
      }
    }

    // Pixel signature rounded-square tonal FAB
    Box(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(bottom = 20.dp, end = 7.dp)
        .size(13.dp)
        .clip(RoundedCornerShape(4.dp))
        .background(primaryContainer)
    )

    // Full-width docked Material 3 NavigationBar with secondaryContainer active pill
    Box(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .height(17.dp)
        .background(navBg)
        .padding(horizontal = 10.dp),
      contentAlignment = Alignment.Center
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .width(20.dp)
            .height(9.dp)
            .clip(CircleShape)
            .background(secondaryContainer)
        )
        Box(
          modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(primary.copy(alpha = 0.38f))
        )
        Box(
          modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(primary.copy(alpha = 0.38f))
        )
      }
    }
  }
}
