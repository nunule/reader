package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.viewmodel.NavigationTab

private data class GlassNavItem(
  val tab: NavigationTab,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String
)

private val GLASS_NAV_ITEMS = listOf(
  GlassNavItem(
    tab = NavigationTab.BOOKSHELF,
    label = "书架",
    selectedIcon = Icons.Default.MenuBook,
    unselectedIcon = Icons.Outlined.MenuBook,
    testTag = "nav_tab_bookshelf"
  ),
  GlassNavItem(
    tab = NavigationTab.STATS,
    label = "阅读数据",
    selectedIcon = Icons.Default.BarChart,
    unselectedIcon = Icons.Outlined.BarChart,
    testTag = "nav_tab_stats"
  ),
  GlassNavItem(
    tab = NavigationTab.SETTINGS,
    label = "个人中心",
    selectedIcon = Icons.Default.Person,
    unselectedIcon = Icons.Outlined.Person,
    testTag = "nav_tab_settings"
  )
)

/**
 * iPhone-inspired floating Liquid Glass bottom navigation capsule.
 * Features translucent frosted layering, specular glass rim refraction, top highlight sheen,
 * and a spring-animated gliding liquid lens indicator across the 3 primary tabs.
 */
@Composable
fun LiquidGlassBottomBar(
  currentTab: NavigationTab,
  onSelectTab: (NavigationTab) -> Unit,
  modifier: Modifier = Modifier
) {
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  val selectedIndex = GLASS_NAV_ITEMS.indexOfFirst { it.tab == currentTab }.coerceAtLeast(0)

  // Translucent glass material gradients calibrated for crisp legibility in Light & Dark modes
  val capsuleFillBrush = remember(isDark) {
    if (isDark) {
      Brush.verticalGradient(
        colorStops = arrayOf(
          0.0f to Color(0xFF2D2E35).copy(alpha = 0.78f),
          0.45f to Color(0xFF1D1E24).copy(alpha = 0.74f),
          1.0f to Color(0xFF131419).copy(alpha = 0.84f)
        )
      )
    } else {
      Brush.verticalGradient(
        colorStops = arrayOf(
          0.0f to Color(0xFFFFFFFF).copy(alpha = 0.84f),
          0.5f to Color(0xFFF4F6FA).copy(alpha = 0.74f),
          1.0f to Color(0xFFE8ECF3).copy(alpha = 0.82f)
        )
      )
    }
  }

  // Diagonal specular glass rim stroke (bright upper-left highlight + cool subtle bottom refraction)
  val rimBorderBrush = remember(isDark) {
    if (isDark) {
      Brush.linearGradient(
        colorStops = arrayOf(
          0.0f to Color.White.copy(alpha = 0.30f),
          0.35f to Color(0xFFA1A1AA).copy(alpha = 0.12f),
          0.7f to Color.White.copy(alpha = 0.06f),
          1.0f to Color.White.copy(alpha = 0.18f)
        )
      )
    } else {
      Brush.linearGradient(
        colorStops = arrayOf(
          0.0f to Color.White.copy(alpha = 0.96f),
          0.35f to Color(0xFFD4DBE6).copy(alpha = 0.52f),
          0.7f to Color(0xFFCBD5E1).copy(alpha = 0.40f),
          1.0f to Color.White.copy(alpha = 0.82f)
        )
      )
    }
  }

  val activePillFillBrush = remember(isDark) {
    if (isDark) {
      Brush.verticalGradient(
        colors = listOf(
          Color.White.copy(alpha = 0.19f),
          Color.White.copy(alpha = 0.10f)
        )
      )
    } else {
      Brush.verticalGradient(
        colors = listOf(
          Color.White.copy(alpha = 0.95f),
          Color(0xFFF6F8FC).copy(alpha = 0.82f)
        )
      )
    }
  }

  val activePillBorderBrush = remember(isDark) {
    if (isDark) {
      Brush.verticalGradient(
        colors = listOf(
          Color.White.copy(alpha = 0.34f),
          Color.White.copy(alpha = 0.06f)
        )
      )
    } else {
      Brush.verticalGradient(
        colors = listOf(
          Color.White.copy(alpha = 1.0f),
          Color(0xFFCBD5E1).copy(alpha = 0.45f)
        )
      )
    }
  }

  val activeContentColor = if (isDark) Color(0xFFFAFAFA) else Color(0xFF0A0A0D)
  val inactiveContentColor = if (isDark) Color(0xFF9CA3AF) else Color(0xFF525866)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 24.dp, vertical = 12.dp),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 356.dp)
        .heightIn(min = 64.dp)
        .shadow(
          elevation = if (isDark) 20.dp else 14.dp,
          shape = CircleShape,
          ambientColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.14f),
          spotColor = Color.Black.copy(alpha = if (isDark) 0.65f else 0.18f)
        )
        .clip(CircleShape)
        .background(capsuleFillBrush)
        .drawBehind {
          // Subtle upper-dome liquid glass specular sheen
          val sheenHeight = size.height * 0.46f
          drawRoundRect(
            brush = Brush.verticalGradient(
              colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.12f else 0.52f),
                Color.Transparent
              ),
              startY = 0f,
              endY = sheenHeight
            ),
            topLeft = Offset(size.width * 0.04f, 1.dp.toPx()),
            size = Size(size.width * 0.92f, sheenHeight),
            cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f)
          )
          // Delicate bottom refraction glow
          drawLine(
            brush = Brush.horizontalGradient(
              colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = if (isDark) 0.10f else 0.62f),
                Color.Transparent
              )
            ),
            start = Offset(size.width * 0.16f, size.height - 1.5.dp.toPx()),
            end = Offset(size.width * 0.84f, size.height - 1.5.dp.toPx()),
            strokeWidth = 1.dp.toPx()
          )
        }
        .border(width = 1.dp, brush = rimBorderBrush, shape = CircleShape)
        .padding(5.dp)
        .testTag("bottom_nav_bar")
    ) {
      val density = LocalDensity.current
      var innerWidthPx by remember { mutableIntStateOf(0) }
      val tabWidth = with(density) { (innerWidthPx.toFloat() / GLASS_NAV_ITEMS.size.coerceAtLeast(1)).toDp() }
      val indicatorOffset by animateDpAsState(
        targetValue = tabWidth * selectedIndex,
        animationSpec = spring(
          dampingRatio = 0.78f,
          stiffness = Spring.StiffnessMedium
        ),
        label = "liquid_glass_indicator_offset"
      )

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .onSizeChanged { innerWidthPx = it.width }
      ) {
        // Gliding Liquid Glass Active Lens Pill matching dynamic tab row height
        Box(modifier = Modifier.matchParentSize()) {
          if (innerWidthPx > 0) {
            Box(
              modifier = Modifier
                .offset(x = indicatorOffset)
                .width(tabWidth)
                .fillMaxHeight()
                .shadow(
                  elevation = if (isDark) 4.dp else 5.dp,
                  shape = CircleShape,
                  ambientColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.10f),
                  spotColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.12f)
                )
                .clip(CircleShape)
                .background(activePillFillBrush)
                .border(width = 0.75.dp, brush = activePillBorderBrush, shape = CircleShape)
            )
          }
        }

        // Interactive 3-Tab Row (each tab >= 48dp height and scales cleanly at 200% font scale)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
          verticalAlignment = Alignment.CenterVertically
        ) {
          GLASS_NAV_ITEMS.forEach { item ->
            val isSelected = currentTab == item.tab
            val itemColor by animateColorAsState(
              targetValue = if (isSelected) activeContentColor else inactiveContentColor,
              animationSpec = tween(durationMillis = 180),
              label = "glass_tab_color_${item.tab.name}"
            )
            val interactionSource = remember { MutableInteractionSource() }

            Column(
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 54.dp)
                .clip(CircleShape)
                .selectable(
                  selected = isSelected,
                  interactionSource = interactionSource,
                  indication = ripple(bounded = true, color = activeContentColor.copy(alpha = 0.14f)),
                  role = Role.Tab,
                  onClick = { onSelectTab(item.tab) }
                )
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag(item.testTag),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center
            ) {
              Icon(
                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                contentDescription = null,
                tint = itemColor,
                modifier = Modifier.size(21.dp)
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = item.label,
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                fontFamily = PlusJakartaSansFontFamily,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.1.sp,
                color = itemColor,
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
}
