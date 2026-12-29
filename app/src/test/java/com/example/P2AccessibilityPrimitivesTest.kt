package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.backup.BackupPreview
import com.example.data.BookSummary
import com.example.preferences.AppUiStyle
import com.example.ui.components.BookCoverView
import com.example.ui.components.EditableRangeSlider
import com.example.ui.components.HighlightActionSheetContent
import com.example.ui.components.InBookTocLinkRow
import com.example.ui.components.LiquidGlassBottomBar
import com.example.ui.components.PillSegmentedTabBar
import com.example.ui.components.PixelBottomNavBar
import com.example.ui.components.ReaderSearchSheetContent
import com.example.ui.components.UiStyleSelectorSection
import com.example.ui.screens.BackupRestoreConfirmDialog
import com.example.ui.screens.ModernBookGridItem
import com.example.ui.screens.ModernBookListItem
import com.example.ui.screens.ModernSettingsActionRow
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.ReaderLifeTheme
import com.example.ui.theme.Typography
import com.example.viewmodel.NavigationTab
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class P2AccessibilityPrimitivesTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `Typography defines all 15 Material 3 text styles with valid sizes and line heights`() {
    val displayAndLabelStyles = listOf(
      Typography.displayLarge,
      Typography.displayMedium,
      Typography.displaySmall,
      Typography.headlineLarge,
      Typography.headlineMedium,
      Typography.headlineSmall,
      Typography.titleLarge,
      Typography.titleMedium,
      Typography.titleSmall,
      Typography.labelLarge,
      Typography.labelMedium,
      Typography.labelSmall
    )
    val bodyStyles = listOf(
      Typography.bodyLarge,
      Typography.bodyMedium,
      Typography.bodySmall
    )
    (displayAndLabelStyles + bodyStyles).forEach { style ->
      assertTrue("Font size must be positive", style.fontSize.value > 0f)
      assertTrue("Line height must be positive", style.lineHeight.value > style.fontSize.value)
    }
    displayAndLabelStyles.forEach { style ->
      assertEquals(PlusJakartaSansFontFamily, style.fontFamily)
    }
  }

  @Test
  fun `PillSegmentedTabBar enforces 48dp height, Tab role, and scales cleanly at 200 percent font scale`() {
    var selected = 0
    composeTestRule.setContent {
      val currentDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(density = currentDensity.density, fontScale = 2.0f)
      ) {
        ReaderLifeTheme {
          PillSegmentedTabBar(
            tabs = listOf("排版", "主题", "翻页", "对话"),
            selectedIndex = selected,
            onSelect = { selected = it },
            testTagPrefix = "pill_tab"
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pill_tab_0")
      .assertIsDisplayed()
      .assertIsSelected()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
      .assertHeightIsAtLeast(48.dp)

    composeTestRule.onNodeWithTag("pill_tab_1")
      .assertIsNotSelected()
      .performClick()

    assertEquals(1, selected)
  }

  @Test
  fun `Bottom nav bars expose matching visible labels without mismatched contentDescriptions`() {
    composeTestRule.setContent {
      ReaderLifeTheme {
        LiquidGlassBottomBar(
          currentTab = NavigationTab.BOOKSHELF,
          onSelectTab = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    // Mismatched legacy icon contentDescriptions ("统计" and "设置") must not exist
    composeTestRule.onNodeWithContentDescription("统计").assertDoesNotExist()
    composeTestRule.onNodeWithContentDescription("设置").assertDoesNotExist()
    composeTestRule.onNodeWithTag("nav_tab_bookshelf")
      .assertIsSelected()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
  }

  @Test
  fun `PixelBottomNavBar exposes matching visible labels without mismatched contentDescriptions`() {
    composeTestRule.setContent {
      ReaderLifeTheme(uiStyle = AppUiStyle.PIXEL_MATERIAL_YOU) {
        PixelBottomNavBar(
          currentTab = NavigationTab.STATS,
          onSelectTab = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithContentDescription("统计").assertDoesNotExist()
    composeTestRule.onNodeWithContentDescription("设置").assertDoesNotExist()
    composeTestRule.onNodeWithTag("nav_tab_stats").assertIsSelected()
  }

  @Test
  fun `UiStyleSelectorSection exposes RadioButton semantics and selection state`() {
    var style = AppUiStyle.APPLE_LIQUID_GLASS
    composeTestRule.setContent {
      ReaderLifeTheme(uiStyle = style) {
        UiStyleSelectorSection(
          selectedStyle = style,
          onSelectStyle = { style = it }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ui_style_apple_liquid_glass")
      .assertIsSelected()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    composeTestRule.onNodeWithTag("ui_style_pixel_material_you")
      .assertIsNotSelected()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
  }

  @Test
  fun `BookCoverView clears semantics when decorative is true`() {
    val summary = BookSummary(
      id = 77L,
      title = "活着",
      author = "余华",
      format = "TXT",
      hasCoverImage = false
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        BookCoverView(
          book = summary,
          loadCoverData = { null },
          decorative = true
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("活着").assertDoesNotExist()
    composeTestRule.onNodeWithText("余华").assertDoesNotExist()
  }

  @Test
  fun `Book items expose contextual overflow label and Checkbox semantics in selection mode`() {
    val summary = BookSummary(
      id = 5L,
      title = "红楼梦",
      author = "曹雪芹",
      format = "EPUB",
      hasCoverImage = false
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        Column {
          ModernBookGridItem(
            book = summary,
            progress = 0.4f,
            loadCoverData = { null },
            isSelectionMode = false,
            onClick = {},
            onEditCover = {},
            onToggleFavorite = {},
            onDelete = {}
          )
          ModernBookListItem(
            book = summary.copy(id = 6L),
            progress = 0.5f,
            loadCoverData = { null },
            isSelectionMode = true,
            isSelected = true,
            onClick = {},
            onEditCover = {},
            onToggleFavorite = {},
            onDelete = {}
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithContentDescription("红楼梦 的更多操作").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_item_6")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
  }

  @Test
  fun `EditableRangeSlider exposes Assertive live region and semantic Error on invalid input`() {
    composeTestRule.setContent {
      ReaderLifeTheme {
        EditableRangeSlider(
          label = "字号",
          value = 18f,
          minValue = 12f,
          currentMax = 36f,
          defaultMax = 36f,
          hardMax = 64f,
          stepIncrement = 1f,
          unitSuffix = "sp",
          testTagPrefix = "test_slider",
          onValueChange = {},
          onMaxChange = {}
        )
      }
    }

    composeTestRule.onNodeWithTag("test_slider_max_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("test_slider_max_input").performTextClearance()
    composeTestRule.onNodeWithTag("test_slider_max_input").performTextInput("abc")
    composeTestRule.onNodeWithTag("test_slider_max_apply_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("test_slider_max_input")
      .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    composeTestRule.onNodeWithText("请输入有效数字")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
  }

  @Test
  fun `ReaderSearchSheet exposes heading, persistent label, and polite live status`() {
    composeTestRule.setContent {
      ReaderLifeTheme {
        ReaderSearchSheetContent(
          bookTitle = "小王子",
          onSearch = { emptyList() },
          onSelectHit = {},
          onClose = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("书内全文搜索")
      .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    composeTestRule.onNodeWithText("搜索书内内容").assertExists()

    composeTestRule.onNodeWithTag("reader_search_input").performTextInput("狐狸")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("reader_search_count")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }

  @Test
  fun `HighlightActionSheet exposes heading and Checkbox semantics on sentence cards`() {
    composeTestRule.setContent {
      ReaderLifeTheme {
        HighlightActionSheetContent(
          paragraphText = "第一句话。第二句话。",
          paragraphStartOffset = 0,
          existingHighlight = null,
          onSave = { _, _, _, _, _, _ -> },
          onDelete = null,
          onDismiss = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("选句划线与批注")
      .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    composeTestRule.onNodeWithTag("highlight_sentence_0")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
  }

  @Test
  fun `BackupRestoreConfirmDialog exposes heading and RadioButton semantics on restore modes`() {
    val preview = BackupPreview(
      schemaVersion = 2,
      isLegacyJson = false,
      exportedAt = 1_700_000_000_000L,
      bookCount = 3,
      chapterCount = 42,
      bookmarkCount = 5,
      sessionCount = 12,
      fontCount = 1,
      epubImageCount = 2,
      hasWatermark = false
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        BackupRestoreConfirmDialog(
          preview = preview,
          dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US),
          onDismiss = {},
          onConfirm = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("确认恢复整包备份")
      .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    composeTestRule.onNodeWithTag("restore_mode_replace")
      .assertIsSelected()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    composeTestRule.onNodeWithTag("restore_mode_merge")
      .assertIsNotSelected()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
  }

  @Test
  fun `InBookTocLinkRow meets 48dp touch target and ModernSettingsActionRow exposes polite live status`() {
    composeTestRule.setContent {
      ReaderLifeTheme {
        Column {
          InBookTocLinkRow(
            label = "第一章 启程",
            targetChapterIndex = 1,
            textColor = androidx.compose.ui.graphics.Color.Black,
            isDarkTheme = false,
            bodyStyle = TextStyle(fontSize = 18.sp),
            onClick = {}
          )
          ModernSettingsActionRow(
            icon = Icons.Default.Backup,
            title = "导出整包备份",
            subtitle = "备份所有书籍与设置",
            badgeText = "导出",
            isLoading = true,
            testTag = "backup_row",
            onClick = {}
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("in_book_toc_link_1")
      .assertHeightIsAtLeast(48.dp)
    composeTestRule.onNodeWithContentDescription("跳转到 第一章 启程")
      .assertDoesNotExist()
    composeTestRule.onNodeWithContentDescription("导出整包备份 处理中")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }
}
