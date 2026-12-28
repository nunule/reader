package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderSettings
import com.example.reader.engine.DialogueEngine
import com.example.ui.components.EditableRangeSlider
import com.example.ui.components.PagedReaderView
import com.example.ui.components.buildWavyRibbonGeometry
import com.example.ui.components.parseAndClampCustomMax
import com.example.ui.components.snapSliderValue
import com.example.viewmodel.PageTurnEvent
import com.example.viewmodel.ScrollRestoreRequest
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ReaderEnhancementsTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  // --- 1. EditableRangeSlider math + Compose UI tests ---

  @Test
  fun editableSliderMath_snapsAndClampsCorrectly() {
    assertEquals(18f, snapSliderValue(18.3f, 12f, 30f, 1f), 0.01f)
    assertEquals(1.7f, snapSliderValue(1.68f, 1.2f, 2.5f, 0.1f), 0.02f)
    assertEquals(30f, snapSliderValue(99f, 12f, 30f, 1f), 0.01f)
    assertEquals(12f, snapSliderValue(2f, 12f, 30f, 1f), 0.01f)

    assertEquals(48f, parseAndClampCustomMax("48", 16f, 72f)!!, 0.01f)
    assertEquals(72f, parseAndClampCustomMax("200", 16f, 72f)!!, 0.01f)
    assertEquals(16f, parseAndClampCustomMax("4", 16f, 72f)!!, 0.01f)
    assertNull(parseAndClampCustomMax("abc", 16f, 72f))
  }

  @Test
  fun editableRangeSlider_tapMaxAllowsTypingNewMaxAndApplying() {
    var currentValue by mutableFloatStateOf(18f)
    var currentMax by mutableFloatStateOf(30f)

    composeTestRule.setContent {
      EditableRangeSlider(
        label = "字号大小",
        value = currentValue,
        minValue = 12f,
        currentMax = currentMax,
        defaultMax = 30f,
        hardMax = 72f,
        stepIncrement = 1f,
        unitSuffix = " sp",
        isDecimal = false,
        testTagPrefix = "font_size",
        onValueChange = { currentValue = it },
        onMaxChange = { currentMax = it }
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("font_size_max_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("font_size_max_input").performTextReplacement("48")
    composeTestRule.onNodeWithTag("font_size_max_apply_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(48f, currentMax, 0.01f)
    assertEquals(48f, currentValue, 0.01f)
  }

  // --- 2. Font Weight & Dialogue Inheritance Tests ---

  @Test
  fun fontWeightSettings_andDialogueWeightInheritance() {
    val boldSettings = ReaderSettings(fontWeightValue = 700)
    assertEquals(FontWeight(700), boldSettings.bodyFontWeight)
    assertEquals(FontWeight(900), boldSettings.titleFontWeight)
    assertTrue(boldSettings.fontWeightLabel.contains("粗体"))

    val rendered = DialogueEngine.renderText(
      text = "他说：“这句话应当继承正文粗细，并且使用波浪彩笔背景。”说完便笑了。",
      dialogueEnabled = true,
      primaryDialogueColor = Color(0xFFD97706)
    )

    // Must emit wavy dialogue background annotation instead of stiff flat SpanStyle.background
    val annotations = rendered.getStringAnnotations(
      tag = DialogueEngine.DIALOGUE_BG_ANNOTATION_TAG,
      start = 0,
      end = rendered.length
    )
    assertEquals(1, annotations.size)
    assertTrue(annotations.first().item.startsWith("#"))

    // Inner dialogue SpanStyle must NOT hardcode a flat background or override FontWeight.Normal
    val innerSpans = rendered.spanStyles.filter { it.end - it.start > 1 }
    assertTrue(innerSpans.isNotEmpty())
    for (span in innerSpans) {
      assertEquals(Color.Unspecified, span.item.background)
      assertNull(span.item.fontWeight)
    }

    // Verify subSequence across page boundaries preserves dialogue background annotation
    val sliced = rendered.subSequence(5, 18)
    val slicedAnns = sliced.getStringAnnotations(
      tag = DialogueEngine.DIALOGUE_BG_ANNOTATION_TAG,
      start = 0,
      end = sliced.length
    )
    assertEquals(1, slicedAnns.size)
  }

  // --- 3. Wavy Crayon Ribbon Geometry Test ---

  @Test
  fun wavyRibbonGeometry_generatesSmoothOscillatingWavePoints() {
    val geom = buildWavyRibbonGeometry(
      left = 20f,
      right = 340f,
      top = 100f,
      bottom = 148f,
      seed = 7,
      density = 2f
    )
    assertTrue(geom.topPoints.size >= 10)
    assertEquals(geom.topPoints.size, geom.bottomPoints.size)
    assertEquals(geom.topPoints.size, geom.centerWavePoints.size)

    // Verify genuine wavy variation (not a flat horizontal rectangle!)
    val topYs = geom.topPoints.map { it.y }
    val botYs = geom.bottomPoints.map { it.y }
    val topSpread = (topYs.maxOrNull() ?: 0f) - (topYs.minOrNull() ?: 0f)
    val botSpread = (botYs.maxOrNull() ?: 0f) - (botYs.minOrNull() ?: 0f)
    assertTrue("Top wave should oscillate smoothly (spread=$topSpread)", topSpread > 1.5f)
    assertTrue("Bottom wave should oscillate smoothly (spread=$botSpread)", botSpread > 1.5f)
  }

  // --- 4. Seamless Cross-Chapter Animated Swipe Tests (All Paged Modes) ---

  private fun buildShortTwoPageChapter(tag: String): AnnotatedString {
    val body = buildString {
      repeat(32) { i ->
        append("[$tag 第${i + 1}段] 晚风拂过木屋前的长廊，“这一章快要翻完了，下一页就要无缝进入下一章。”他笑着说。\n\n")
      }
    }
    return DialogueEngine.renderText(
      text = body,
      dialogueEnabled = true,
      primaryDialogueColor = Color(0xFFD97706)
    )
  }

  private fun assertCrossChapterSwipeWithRealAdjacentPreviews(mode: PageTurnMode) {
    val ch0 = buildShortTwoPageChapter("CH0")
    val ch1 = buildShortTwoPageChapter("CH1")
    val ch2 = buildShortTwoPageChapter("CH2")
    val titles = listOf("第一章 起航", "第二章 迷雾", "第三章 灯塔")
    val contents = listOf(ch0, ch1, ch2)

    var activeChapter by mutableIntStateOf(1)
    var settledPage by mutableIntStateOf(0)
    var settledCount by mutableIntStateOf(1)
    var restore by mutableStateOf<ScrollRestoreRequest?>(null)

    composeTestRule.setContent {
      PagedReaderView(
        chapterIndex = activeChapter,
        totalChapters = contents.size,
        chapterTitle = titles[activeChapter],
        renderedContent = contents[activeChapter],
        settings = ReaderSettings(pageTurnMode = mode, fontSizeSp = 18f, fontWeightValue = 500),
        customWatermarkBitmap = null,
        initialCharOffset = 0,
        restoreRequest = restore,
        pageTurnEvents = MutableSharedFlow(),
        onToggleControls = {},
        onRequestPrevChapterEnd = {
          if (activeChapter > 0) {
            activeChapter -= 1
            restore = ScrollRestoreRequest(chapterIndex = activeChapter, offset = 0, toEnd = true)
          }
        },
        onRequestNextChapter = {
          if (activeChapter < contents.lastIndex) {
            activeChapter += 1
            restore = ScrollRestoreRequest(chapterIndex = activeChapter, offset = 0, toEnd = false)
          }
        },
        onRestoreConsumed = { restore = null },
        onProgressChanged = { idx, count, _, _ ->
          settledPage = idx
          settledCount = count
        },
        prevChapterTitle = titles.getOrNull(activeChapter - 1),
        prevChapterContent = contents.getOrNull(activeChapter - 1),
        nextChapterTitle = titles.getOrNull(activeChapter + 1),
        nextChapterContent = contents.getOrNull(activeChapter + 1)
      )
    }

    composeTestRule.waitForIdle()
    assertEquals(1, activeChapter)
    assertEquals(0, settledPage)
    assertTrue("Expected multi-page chapter in $mode", settledCount >= 2)

    val node = composeTestRule.onNodeWithTag("paged_reader_area")

    // Jump to last page of chapter 1, then swipe left -> must smoothly enter chapter 2 page 0!
    restore = ScrollRestoreRequest(chapterIndex = 1, offset = 0, toEnd = true)
    composeTestRule.waitForIdle()
    assertEquals(settledCount - 1, settledPage)

    node.performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe left on last page must enter next chapter in $mode", 2, activeChapter)
    assertEquals("Entering next chapter must land on page 0 in $mode", 0, settledPage)

    // Now on chapter 2 page 0, swipe right -> must smoothly return to chapter 1's last page!
    node.performTouchInput { swipeRight() }
    composeTestRule.waitForIdle()
    assertEquals("Swipe right on page 0 must return to previous chapter in $mode", 1, activeChapter)
    assertEquals("Returning to previous chapter must land on its last page in $mode", settledCount - 1, settledPage)
  }

  @Test fun crossChapterSwipe_slide() = assertCrossChapterSwipeWithRealAdjacentPreviews(PageTurnMode.SLIDE)
  @Test fun crossChapterSwipe_cover() = assertCrossChapterSwipeWithRealAdjacentPreviews(PageTurnMode.COVER)
  @Test fun crossChapterSwipe_simulation() = assertCrossChapterSwipeWithRealAdjacentPreviews(PageTurnMode.SIMULATION)
  @Test fun crossChapterSwipe_fade() = assertCrossChapterSwipeWithRealAdjacentPreviews(PageTurnMode.FADE)
  @Test fun crossChapterSwipe_none() = assertCrossChapterSwipeWithRealAdjacentPreviews(PageTurnMode.NONE)
}
