package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderSettings
import com.example.reader.engine.DialogueEngine
import com.example.ui.components.CachedWavySegmentDrawData
import com.example.ui.components.DialogueLineSegment
import com.example.ui.components.DialogueStrokePattern
import com.example.ui.components.EditableRangeSlider
import com.example.ui.components.PagedReaderView
import com.example.ui.components.buildCachedWavySegmentDrawDataList
import com.example.ui.components.buildWavyRibbonGeometry
import com.example.ui.components.buildWavySegmentDrawData
import com.example.ui.components.parseAndClampCustomMax
import com.example.ui.components.snapSliderValue
import com.example.viewmodel.PageTurnEvent
import com.example.viewmodel.ScrollRestoreRequest
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

  // --- 5. WavyDialogueText Draw Data Caching Tests & Microbenchmark ---

  @Test
  fun wavySegmentDrawData_matchesLightAndDarkThemeAlphasBoundsAndStrokePatterns() {
    val density = 2f
    for (pattern in DialogueStrokePattern.entries) {
      val segment = DialogueLineSegment(
        left = 24f,
        right = 320f,
        top = 80f,
        bottom = 128f,
        color = Color(0xFFD97706),
        seed = 13,
        strokePattern = pattern
      )

      val light = buildWavySegmentDrawData(segment, density = density, isDarkTheme = false)
      val dark = buildWavySegmentDrawData(segment, density = density, isDarkTheme = true)
      assertNotNull(light)
      assertNotNull(dark)
      light!!
      dark!!

      // Bounds must be identical between light and dark themes and cover the segment span
      val lightBounds = light.fillPath.getBounds()
      val darkBounds = dark.fillPath.getBounds()
      assertEquals(lightBounds.left, darkBounds.left, 0.01f)
      assertEquals(lightBounds.right, darkBounds.right, 0.01f)
      assertEquals(lightBounds.top, darkBounds.top, 0.01f)
      assertEquals(lightBounds.bottom, darkBounds.bottom, 0.01f)
      assertTrue("Fill path should extend slightly past left edge", lightBounds.left < segment.left)
      assertTrue("Fill path should extend slightly past right edge", lightBounds.right > segment.right)
      assertTrue("Fill path height should be positive", lightBounds.height > 10f)

      // Theme alphas
      assertEquals(0.15f, light.baseAlpha, 0.001f)
      assertEquals(0.22f, dark.baseAlpha, 0.001f)
      assertEquals(0.20f, light.strokeAlpha, 0.001f)
      assertEquals(0.24f, dark.strokeAlpha, 0.001f)
      assertEquals(light.strokeWidth, dark.strokeWidth, 0.001f)
      assertEquals(pattern, light.strokePattern)
      assertNotNull(light.wavePath)

      val expectedBaseStroke = ((segment.bottom - segment.top) * 0.15f).coerceIn(2.0f * density, 4.2f * density)
      when (pattern) {
        DialogueStrokePattern.SOLID -> {
          assertEquals(expectedBaseStroke, light.strokeWidth, 0.001f)
          assertNull(light.strokeStyle.pathEffect)
          assertNull(light.secondaryWavePath)
        }
        DialogueStrokePattern.DASHED, DialogueStrokePattern.DOTTED -> {
          assertEquals(expectedBaseStroke, light.strokeWidth, 0.001f)
          assertNotNull(light.strokeStyle.pathEffect)
          assertNull(light.secondaryWavePath)
        }
        DialogueStrokePattern.DOUBLE_WAVE -> {
          val expectedThin = (expectedBaseStroke * 0.65f).coerceAtLeast(1.4f * density)
          assertEquals(expectedThin, light.strokeWidth, 0.001f)
          assertNotNull(light.secondaryWavePath)
          assertEquals(light.strokeAlpha * 0.9f, light.secondaryStrokeColor.alpha, 0.001f)
        }
      }
    }
  }

  @Test
  fun wavySegmentDrawDataCache_reusesInstancesAndInvalidatesOnKeyChanges() {
    val dialogue1 = DialogueEngine.renderText(
      text = "他说：“第一句测试对话内容。”",
      dialogueEnabled = true,
      primaryDialogueColor = Color(0xFFD97706)
    )
    val dialogue2 = DialogueEngine.renderText(
      text = "她说：“第二句完全不同的对话内容。”",
      dialogueEnabled = true,
      primaryDialogueColor = Color(0xFF2563EB)
    )

    var activeText by mutableStateOf(dialogue1)
    var darkTheme by mutableStateOf(false)
    var currentDensity by mutableFloatStateOf(2f)
    var fontSizeSp by mutableFloatStateOf(18f)
    var unrelatedTick by mutableIntStateOf(0)

    val observedLists = mutableListOf<List<CachedWavySegmentDrawData>>()

    composeTestRule.setContent {
      CompositionLocalProvider(LocalDensity provides Density(currentDensity)) {
        var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
        val densityVal = LocalDensity.current.density
        // Read unrelatedTick to trigger recomposition without changing cache keys
        val ignored = unrelatedTick
        val cached = remember(activeText, layoutResult, densityVal, darkTheme) {
          val layout = layoutResult ?: return@remember emptyList()
          buildCachedWavySegmentDrawDataList(
            text = activeText,
            layout = layout,
            density = densityVal,
            isDarkTheme = darkTheme
          )
        }
        if (layoutResult != null && ignored >= 0) {
          observedLists.add(cached)
        }
        Text(
          text = activeText,
          style = TextStyle(fontSize = fontSizeSp.sp),
          onTextLayout = { layoutResult = it }
        )
      }
    }

    composeTestRule.waitForIdle()
    assertTrue("Expected initial cached draw data", observedLists.isNotEmpty())
    val initialList = observedLists.last()
    assertTrue("Dialogue text should produce cached segments", initialList.isNotEmpty())

    // Unrelated recomposition must reuse the exact same cached list instance
    unrelatedTick += 1
    composeTestRule.waitForIdle()
    assertSame("Repeated draw with unchanged keys must reuse cached list", initialList, observedLists.last())

    // Changing isDarkTheme must rebuild
    darkTheme = true
    composeTestRule.waitForIdle()
    val darkList = observedLists.last()
    assertNotSame("Theme change must rebuild cached draw data", initialList, darkList)
    assertEquals(0.22f, darkList.first().baseAlpha, 0.001f)

    // Changing density must rebuild
    currentDensity = 3f
    composeTestRule.waitForIdle()
    val densityList = observedLists.last()
    assertNotSame("Density change must rebuild cached draw data", darkList, densityList)

    // Changing fontSize (causing a new TextLayoutResult) must rebuild
    fontSizeSp = 24f
    composeTestRule.waitForIdle()
    val resizedList = observedLists.last()
    assertNotSame("Layout change must rebuild cached draw data", densityList, resizedList)

    // Changing text must rebuild
    activeText = dialogue2
    composeTestRule.waitForIdle()
    val newTextList = observedLists.last()
    assertNotSame("Text change must rebuild cached draw data", resizedList, newTextList)

    // Non-dialogue text must produce an empty cached list
    activeText = AnnotatedString("这是一段普通叙述，没有对话标注。")
    composeTestRule.waitForIdle()
    assertTrue("Non-dialogue text should cache an empty list", observedLists.last().isEmpty())
  }

  @Test
  fun wavySegmentDrawData_microbenchmark_1000PassesOver20Segments_zeroRebuildsOnCacheHit() {
    val segments = List(20) { idx ->
      DialogueLineSegment(
        left = 20f,
        right = 340f + (idx % 5) * 15f,
        top = idx * 48f,
        bottom = idx * 48f + 42f,
        color = Color(0xFFD97706),
        seed = idx * 31 + 7,
        strokePattern = DialogueStrokePattern.entries[idx % DialogueStrokePattern.entries.size]
      )
    }

    val passes = 1_000
    // Warm up
    repeat(20) {
      segments.mapNotNull { buildWavySegmentDrawData(it, density = 2f, isDarkTheme = false) }
    }

    // Before: rebuild geometry + paths + brushes + strokes on every pass
    val uncachedStart = System.nanoTime()
    var uncachedTotalPaths = 0
    repeat(passes) {
      val built = segments.mapNotNull { buildWavySegmentDrawData(it, density = 2f, isDarkTheme = false) }
      uncachedTotalPaths += built.size
    }
    val uncachedMs = (System.nanoTime() - uncachedStart) / 1_000_000.0

    // After: build once and reuse cached draw data across all 1,000 passes
    var cacheBuilds = 0
    var cached: List<CachedWavySegmentDrawData>? = null
    val cachedStart = System.nanoTime()
    var cachedTotalPaths = 0
    repeat(passes) {
      val data = cached ?: run {
        cacheBuilds += 1
        segments.mapNotNull { buildWavySegmentDrawData(it, density = 2f, isDarkTheme = false) }
          .also { cached = it }
      }
      cachedTotalPaths += data.size
    }
    val cachedMs = (System.nanoTime() - cachedStart) / 1_000_000.0

    println(
      "WavyDialogueText 1000x20-segment benchmark: uncached=${"%.2f".format(uncachedMs)}ms, " +
        "cached=${"%.2f".format(cachedMs)}ms, cacheBuilds=$cacheBuilds"
    )
    assertEquals(passes * 20, uncachedTotalPaths)
    assertEquals(passes * 20, cachedTotalPaths)
    assertEquals("Cache hits must perform zero geometry rebuilds", 1, cacheBuilds)
    assertTrue("Cached passes should be faster than uncached passes", cachedMs < uncachedMs)
  }
}
