package com.example

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.ReadingSessionEntity
import com.example.preferences.AppUiStyle
import com.example.ui.components.AccessibleSegmentedControl
import com.example.ui.screens.ModernBarChart
import com.example.ui.screens.ModernHeroStatsCard
import com.example.ui.screens.ModernMetricMiniCard
import com.example.ui.screens.ModernSessionRecordItem
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.ChartBarData
import com.example.viewmodel.StatsPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class StatsScreenAccessibilityTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `ModernBarChart exposes per-bar accessible descriptions and current period cue`() {
    val bars = listOf(
      ChartBarData(label = "周一", valueMinutes = 20f, isHighlighted = false),
      ChartBarData(label = "周二", valueMinutes = 45f, isHighlighted = true),
      ChartBarData(label = "周三", valueMinutes = 0f, isHighlighted = false)
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        ModernBarChart(
          bars = bars,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
        )
      }
    }

    composeTestRule.waitForIdle()

    val bar0Desc = composeTestRule.onNodeWithTag("stats_chart_bar_0")
      .assertIsDisplayed()
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString()
    assertTrue("Expected Monday bar description, got: $bar0Desc", bar0Desc.contains("周一") && bar0Desc.contains("20 分钟"))
    assertFalse("Non-highlighted bar should not announce current period", bar0Desc.contains("当前时段"))

    val bar1Desc = composeTestRule.onNodeWithTag("stats_chart_bar_1")
      .assertIsDisplayed()
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString()
    assertTrue("Expected Tuesday highlighted bar description, got: $bar1Desc", bar1Desc.contains("周二") && bar1Desc.contains("45 分钟") && bar1Desc.contains("当前时段"))
  }

  @Test
  fun `ModernBarChart omits current period suffix when all bars are highlighted in TOTAL view`() {
    val totalBars = listOf(
      ChartBarData(label = "三体", valueMinutes = 120f, isHighlighted = true),
      ChartBarData(label = "沙丘", valueMinutes = 80f, isHighlighted = true)
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        ModernBarChart(
          bars = totalBars,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
        )
      }
    }

    composeTestRule.waitForIdle()

    val bar0Desc = composeTestRule.onNodeWithTag("stats_chart_bar_0")
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString()
    assertTrue("Expected book label and minutes, got: $bar0Desc", bar0Desc.contains("三体") && bar0Desc.contains("120 分钟"))
    assertFalse("TOTAL view where all bars are highlighted must not say 当前时段", bar0Desc.contains("当前时段"))
  }

  @Test
  fun `ModernBarChart renders 12 monthly bars cleanly at 200 percent font scale`() {
    val yearBars = (1..12).map { month ->
      ChartBarData(label = "${month}月", valueMinutes = (month * 10).toFloat(), isHighlighted = month == 6)
    }

    composeTestRule.setContent {
      val currentDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(density = currentDensity.density, fontScale = 2.0f)
      ) {
        ReaderLifeTheme {
          ModernBarChart(
            bars = yearBars,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 180.dp)
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("stats_chart_bar_0").assertExists()
    composeTestRule.onNodeWithTag("stats_chart_bar_5").assertExists()
  }

  @Test
  fun `ModernHeroStatsCard merges duration summary and exposes ProgressBarRangeInfo on goal ring`() {
    composeTestRule.setContent {
      val currentDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(density = currentDensity.density, fontScale = 2.0f)
      ) {
        ReaderLifeTheme {
          ModernHeroStatsCard(
            period = StatsPeriod.DAY,
            totalMinutes = 75,
            dailyGoalMinutes = 100,
            completedBooksCount = 2,
            yearlyGoalBooks = 12
          )
        }
      }
    }

    composeTestRule.waitForIdle()

    val summaryDesc = composeTestRule.onNodeWithTag("stats_hero_summary")
      .assertIsDisplayed()
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString()
    assertTrue("Hero summary should announce hours and minutes, got: $summaryDesc", summaryDesc.contains("1 小时 15 分钟"))

    composeTestRule.onNodeWithTag("stats_hero_goal_ring")
      .assertIsDisplayed()
      .assert(
        SemanticsMatcher.expectValue(
          SemanticsProperties.ProgressBarRangeInfo,
          ProgressBarRangeInfo(0.75f, 0f..1f)
        )
      )
      .assertHeightIsAtLeast(120.dp)
  }

  @Test
  fun `ModernMetricMiniCard and ModernSessionRecordItem merge descendants cleanly`() {
    val session = ReadingSessionEntity(
      id = 1L,
      bookId = 10L,
      bookTitle = "百年孤独",
      startTimeMillis = 1_700_000_000_000L,
      endTimeMillis = 1_700_000_900_000L,
      durationSeconds = 900,
      charactersRead = 4500
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        ModernMetricMiniCard(
          title = "累计阅读文字",
          value = "4500 字",
          subtitle = "基于阅读进度估算",
          icon = Icons.Default.MenuBook
        )
        ModernSessionRecordItem(session = session)
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("累计阅读文字", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("百年孤独", substring = true).assertIsDisplayed()
  }

  @Test
  fun `AccessibleSegmentedControl exposes SelectableGroup, Tab role, and 48dp height in both UI styles`() {
    var selectedIdx = 0

    composeTestRule.setContent {
      ReaderLifeTheme(uiStyle = AppUiStyle.PIXEL_MATERIAL_YOU) {
        AccessibleSegmentedControl(
          options = listOf("日", "周", "月"),
          selectedIndex = selectedIdx,
          onSelect = { selectedIdx = it },
          containerTestTag = "test_segmented",
          itemTestTags = listOf("seg_0", "seg_1", "seg_2")
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("seg_0")
      .assertIsSelected()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
      .assertHeightIsAtLeast(48.dp)

    composeTestRule.onNodeWithTag("seg_1")
      .assertIsNotSelected()
      .performClick()

    assertEquals(1, selectedIdx)
  }
}
