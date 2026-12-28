package com.example.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.viewmodel.NavigationTab

private data class PixelNavItem(
  val tab: NavigationTab,
  val label: String,
  val contentDescription: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String
)

private val PIXEL_NAV_ITEMS = listOf(
  PixelNavItem(
    tab = NavigationTab.BOOKSHELF,
    label = "书架",
    contentDescription = "书架",
    selectedIcon = Icons.Default.MenuBook,
    unselectedIcon = Icons.Outlined.MenuBook,
    testTag = "nav_tab_bookshelf"
  ),
  PixelNavItem(
    tab = NavigationTab.STATS,
    label = "阅读数据",
    contentDescription = "统计",
    selectedIcon = Icons.Default.BarChart,
    unselectedIcon = Icons.Outlined.BarChart,
    testTag = "nav_tab_stats"
  ),
  PixelNavItem(
    tab = NavigationTab.SETTINGS,
    label = "个人中心",
    contentDescription = "设置",
    selectedIcon = Icons.Default.Person,
    unselectedIcon = Icons.Outlined.Person,
    testTag = "nav_tab_settings"
  )
)

/**
 * Authentic Google Pixel / Android Material You docked NavigationBar.
 * Uses full-width tonal surfaceContainer fill, secondaryContainer pill active indicator,
 * edge-to-edge navigation bar window insets, and crisp filled/outlined icon transitions.
 */
@Composable
fun PixelBottomNavBar(
  currentTab: NavigationTab,
  onSelectTab: (NavigationTab) -> Unit,
  modifier: Modifier = Modifier
) {
  NavigationBar(
    modifier = modifier
      .fillMaxWidth()
      .testTag("bottom_nav_bar"),
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    contentColor = MaterialTheme.colorScheme.onSurface,
    tonalElevation = 0.dp,
    windowInsets = NavigationBarDefaults.windowInsets
  ) {
    PIXEL_NAV_ITEMS.forEach { item ->
      val isSelected = currentTab == item.tab
      NavigationBarItem(
        selected = isSelected,
        onClick = { onSelectTab(item.tab) },
        modifier = Modifier.testTag(item.testTag),
        icon = {
          Icon(
            imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
            contentDescription = item.contentDescription,
            modifier = Modifier.size(23.dp)
          )
        },
        label = {
          Text(
            text = item.label,
            fontSize = 12.sp,
            fontFamily = PlusJakartaSansFontFamily,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
          )
        },
        alwaysShowLabel = true,
        colors = NavigationBarItemDefaults.colors(
          selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
          selectedTextColor = MaterialTheme.colorScheme.onSurface,
          indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
          unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
          unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
      )
    }
  }
}
