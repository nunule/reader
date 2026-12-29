package com.example

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.BookEntity
import com.example.ui.components.AccessibleColorSwatchRow
import com.example.ui.components.AccessibleSlider
import com.example.ui.components.AccessibleSwitchRow
import com.example.ui.components.ColorSwatchOption
import com.example.ui.components.EditableRangeSlider
import com.example.ui.components.HIGHLIGHT_COLOR_PALETTE
import com.example.ui.components.HighlightActionSheetContent
import com.example.ui.screens.ModernCoverEditorDialog
import com.example.ui.screens.ModernSettingsSwitchRow
import com.example.ui.theme.ReaderLifeTheme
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
class AccessibleControlsTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private val hasSwitchRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
  private val hasRadioButtonRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
  private val isSelectableGroup = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)

  private fun hasStateDescription(expected: String): SemanticsMatcher =
    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected)

  @Test
  fun `accessible switch row merges label subtitle role and toggle state into single node`() {
    var checked by mutableStateOf(false)

    composeTestRule.setContent {
      ReaderLifeTheme {
        ModernSettingsSwitchRow(
          icon = Icons.Default.Lock,
          title = "应用隐私锁",
          subtitle = "进入书架前需验证数字密码或指纹面容",
          checked = checked,
          onCheckedChange = { checked = it },
          switchTestTag = "privacy_lock_switch"
        )
      }
    }

    // Only one toggleable node exists (inner Switch has onCheckedChange = null)
    composeTestRule.onAllNodes(isToggleable()).assertCountEquals(1)

    composeTestRule.onNodeWithTag("privacy_lock_switch")
      .assert(hasSwitchRole)
      .assert(isToggleable())
      .assertIsEnabled()
      .assertIsOff()
      .performClick()

    composeTestRule.waitForIdle()
    assertTrue(checked)

    composeTestRule.onNodeWithTag("privacy_lock_switch")
      .assertIsOn()
  }

  @Test
  fun `compact accessible switch row exposes single merged switch node`() {
    var followSystem by mutableStateOf(true)

    composeTestRule.setContent {
      ReaderLifeTheme {
        AccessibleSwitchRow(
          title = "跟随系统",
          checked = followSystem,
          onCheckedChange = { followSystem = it },
          compact = true,
          switchTestTag = "brightness_system_switch"
        )
      }
    }

    composeTestRule.onAllNodes(isToggleable()).assertCountEquals(1)
    composeTestRule.onNodeWithTag("brightness_system_switch")
      .assert(hasSwitchRole)
      .assertIsOn()
      .performClick()

    composeTestRule.waitForIdle()
    assertFalse(followSystem)
    composeTestRule.onNodeWithTag("brightness_system_switch").assertIsOff()
  }

  @Test
  fun `disabled biometric switch exposes disabled semantics and ignores toggle input`() {
    var callbackInvoked = false

    composeTestRule.setContent {
      ReaderLifeTheme {
        ModernSettingsSwitchRow(
          icon = Icons.Default.Fingerprint,
          title = "指纹 / 面容快捷解锁",
          subtitle = "当前设备未检测到可用生物识别，将使用 PIN 解锁",
          checked = false,
          enabled = false,
          onCheckedChange = { callbackInvoked = true },
          switchTestTag = "privacy_biometric_switch"
        )
      }
    }

    composeTestRule.onNodeWithTag("privacy_biometric_switch")
      .assert(hasSwitchRole)
      .assert(isToggleable())
      .assertIsNotEnabled()
      .assertIsOff()
      .performClick()

    composeTestRule.waitForIdle()
    assertFalse("Disabled biometric switch must ignore clicks", callbackInvoked)
  }

  @Test
  fun `accessible color swatch row exposes radio semantics and permanent names on unselected swatches`() {
    var selectedHex by mutableStateOf("#D97706")
    val options = listOf(
      ColorSwatchOption("#D97706", "琥珀金", Color(0xFFD97706), testTag = "swatch_0"),
      ColorSwatchOption("#059669", "翡翠竹", Color(0xFF059669), testTag = "swatch_1"),
      ColorSwatchOption("#2563EB", "黛蓝墨", Color(0xFF2563EB), testTag = "swatch_2")
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        AccessibleColorSwatchRow(
          options = options,
          selectedValue = selectedHex,
          onSelect = { selectedHex = it },
          groupTestTag = "dialogue_swatch_group",
          activeLabelTestTag = "dialogue_active_color"
        )
      }
    }

    composeTestRule.onNodeWithTag("dialogue_swatch_group").assert(isSelectableGroup)
    composeTestRule.onNodeWithTag("dialogue_active_color").assertIsDisplayed()
    composeTestRule.onNodeWithText("当前颜色：琥珀金").assertIsDisplayed()

    // Selected swatch has Role.RadioButton and single non-duplicated contentDescription
    composeTestRule.onNodeWithTag("swatch_0")
      .assert(hasRadioButtonRole)
      .assert(isSelectable())
      .assertIsSelected()
      .assertContentDescriptionEquals("琥珀金")
      .assert(hasAnyAncestor(hasTestTag("dialogue_swatch_group")))

    // Unselected swatches still expose permanent color names and Role.RadioButton
    composeTestRule.onNodeWithContentDescription("翡翠竹")
      .assert(hasRadioButtonRole)
      .assert(isSelectable())
      .assertIsNotSelected()
      .performClick()

    composeTestRule.waitForIdle()
    assertEquals("#059669", selectedHex)
    composeTestRule.onNodeWithContentDescription("翡翠竹").assertIsSelected()
    composeTestRule.onNodeWithContentDescription("琥珀金").assertIsNotSelected()
    composeTestRule.onNodeWithText("当前颜色：翡翠竹").assertIsDisplayed()
  }

  @Test
  fun `highlight action sheet exposes accessible highlight swatches with preserved test tags`() {
    composeTestRule.setContent {
      ReaderLifeTheme {
        HighlightActionSheetContent(
          paragraphText = "静夜清光映素纸，一卷好书伴灯眠。",
          paragraphStartOffset = 0,
          onSave = { _, _, _, _, _, _ -> },
          onDismiss = {}
        )
      }
    }

    HIGHLIGHT_COLOR_PALETTE.forEachIndexed { idx, (_, label) ->
      val node = composeTestRule.onNodeWithTag("highlight_color_$idx")
        .assert(hasRadioButtonRole)
        .assert(isSelectable())
        .assertContentDescriptionEquals(label)
        .assert(hasAnyAncestor(isSelectableGroup))

      if (idx == 0) {
        node.assertIsSelected()
      } else {
        node.assertIsNotSelected()
      }
    }

    composeTestRule.onNodeWithText("当前颜色：琥珀黄").assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_color_2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("highlight_color_2").assertIsSelected()
    composeTestRule.onNodeWithText("当前颜色：雾海蓝").assertIsDisplayed()
  }

  @Test
  fun `modern cover editor dialog exposes localized names for unselected cover swatches`() {
    val sampleBook = BookEntity(
      id = 1L,
      title = "长夜行",
      author = "墨白",
      format = "TXT",
      coverColorHex = "#27272A",
      coverPattern = "MINIMAL"
    )

    composeTestRule.setContent {
      ReaderLifeTheme {
        ModernCoverEditorDialog(
          book = sampleBook,
          onLoadImageBytes = { null },
          onDismiss = {},
          onConfirm = { _, _, _, _ -> }
        )
      }
    }

    composeTestRule.onNodeWithContentDescription("曜石炭")
      .assert(hasRadioButtonRole)
      .assertIsSelected()
      .assert(hasAnyAncestor(isSelectableGroup))

    composeTestRule.onNodeWithContentDescription("深岩灰")
      .assert(hasRadioButtonRole)
      .assertIsNotSelected()
      .performClick()

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithContentDescription("深岩灰").assertIsSelected()
    composeTestRule.onNodeWithText("当前颜色：深岩灰").assertIsDisplayed()
  }

  @Test
  fun `editable range slider and accessible slider expose contentDescription and formatted stateDescription`() {
    var fontSize by mutableFloatStateOf(18f)
    var chapterIndex by mutableFloatStateOf(2f)

    composeTestRule.setContent {
      ReaderLifeTheme {
        EditableRangeSlider(
          label = "字号",
          value = fontSize,
          minValue = 12f,
          currentMax = 30f,
          defaultMax = 30f,
          hardMax = 48f,
          stepIncrement = 1f,
          unitSuffix = " sp",
          testTagPrefix = "font_size",
          onValueChange = { fontSize = it },
          onMaxChange = {}
        )
        AccessibleSlider(
          value = chapterIndex,
          onValueChange = { chapterIndex = it },
          contentDescription = "章节进度",
          stateDescription = "第 ${chapterIndex.toInt() + 1} 章，共 10 章",
          valueRange = 0f..9f,
          modifier = Modifier.testTag("reader_chapter_scrubber")
        )
      }
    }

    composeTestRule.onNodeWithTag("font_size_slider")
      .assertContentDescriptionEquals("字号")
      .assert(hasStateDescription("18 sp"))

    composeTestRule.onNodeWithTag("reader_chapter_scrubber")
      .assertContentDescriptionEquals("章节进度")
      .assert(hasStateDescription("第 3 章，共 10 章"))

    // Updating state updates formatted stateDescription
    fontSize = 22f
    chapterIndex = 5f
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("font_size_slider")
      .assert(hasStateDescription("22 sp"))
    composeTestRule.onNodeWithTag("reader_chapter_scrubber")
      .assert(hasStateDescription("第 6 章，共 10 章"))
  }
}
