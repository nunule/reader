package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.reader.engine.DialogueEngine
import com.example.ui.components.DialogueStrokePattern
import com.example.ui.components.WavyDialogueText
import com.example.ui.components.resolveDialogueStrokePattern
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
class WavyDialogueTextAccessibilityTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun boldNonDialogueText_exposesSingleSemanticTextNodeWithoutSpeakerState() {
    val title = "第一章 破晓之光"

    composeTestRule.setContent {
      WavyDialogueText(
        text = AnnotatedString(title),
        style = TextStyle(
          fontSize = 22.sp,
          fontWeight = FontWeight(700),
          color = Color.Black
        ),
        isDarkTheme = false
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithText(title).assertCountEquals(1)

    val node = composeTestRule.onNodeWithText(title).fetchSemanticsNode()
    assertNull(node.config.getOrNull(SemanticsProperties.StateDescription))
    assertNull(node.config.getOrNull(SemanticsProperties.ContentDescription))
  }

  @Test
  fun normalWeightNonDialogueText_exposesSingleSemanticTextNodeWithoutSpeakerState() {
    val paragraph = "清晨的薄雾笼罩着山谷，远处传来微弱的钟声。"

    composeTestRule.setContent {
      WavyDialogueText(
        text = AnnotatedString(paragraph),
        style = TextStyle(
          fontSize = 18.sp,
          fontWeight = FontWeight(400),
          color = Color.Black
        ),
        isDarkTheme = false
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithText(paragraph).assertCountEquals(1)

    val node = composeTestRule.onNodeWithText(paragraph).fetchSemanticsNode()
    assertNull(node.config.getOrNull(SemanticsProperties.StateDescription))
  }

  @Test
  fun dialogueWithNamedSpeakerRules_exposesDistinctSpeakerMetadataAndPreservesSubSequence() {
    val raw = "张三说道：“今天的风真大。”李四回答：“我们快点走吧。”张三又说：“好主意。”"
    val rendered = DialogueEngine.renderText(
      text = raw,
      dialogueEnabled = true,
      primaryDialogueColor = Color(0xFFD97706),
      speakerColorRules = mapOf(
        "张三" to "#D97706",
        "李四" to "#2563EB"
      )
    )

    val speakerAnnotations = rendered.getStringAnnotations(
      tag = DialogueEngine.DIALOGUE_SPEAKER_ANNOTATION_TAG,
      start = 0,
      end = rendered.length
    )
    assertEquals(3, speakerAnnotations.size)
    assertEquals("张三", speakerAnnotations[0].item)
    assertEquals("李四", speakerAnnotations[1].item)
    assertEquals("张三", speakerAnnotations[2].item)

    // Verify subSequence across page boundaries preserves speaker metadata
    val sliced = rendered.subSequence(4, 15)
    val slicedSpeakerAnnotations = sliced.getStringAnnotations(
      tag = DialogueEngine.DIALOGUE_SPEAKER_ANNOTATION_TAG,
      start = 0,
      end = sliced.length
    )
    assertEquals(1, slicedSpeakerAnnotations.size)
    assertEquals("张三", slicedSpeakerAnnotations.first().item)

    composeTestRule.setContent {
      WavyDialogueText(
        text = rendered,
        style = TextStyle(
          fontSize = 18.sp,
          fontWeight = FontWeight(700),
          color = Color.Black
        ),
        isDarkTheme = false
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithText(raw).assertCountEquals(1)

    val node = composeTestRule.onNodeWithText(raw).fetchSemanticsNode()
    val stateDesc = node.config.getOrNull(SemanticsProperties.StateDescription)
    assertEquals("Dialogue speakers: 张三, 李四", stateDesc)
    // Must not overwrite contentDescription so TalkBack word-by-word navigation stays intact
    assertNull(node.config.getOrNull(SemanticsProperties.ContentDescription))
  }

  @Test
  fun dialogueWithCyclicSpeakers_exposesCyclicSpeakerStateAndDistinctStrokePatterns() {
    val raw = "“第一句。”“第二句。”“第三句。”“第四句。”"
    val rendered = DialogueEngine.renderText(
      text = raw,
      dialogueEnabled = true,
      primaryDialogueColor = Color(0xFFD97706),
      cycleSpeakerColors = true
    )

    val speakerAnnotations = rendered.getStringAnnotations(
      tag = DialogueEngine.DIALOGUE_SPEAKER_ANNOTATION_TAG,
      start = 0,
      end = rendered.length
    )
    assertEquals(4, speakerAnnotations.size)
    assertEquals("Speaker 1", speakerAnnotations[0].item)
    assertEquals("Speaker 2", speakerAnnotations[1].item)
    assertEquals("Speaker 3", speakerAnnotations[2].item)
    assertEquals("Speaker 4", speakerAnnotations[3].item)

    val patterns = speakerAnnotations.map { resolveDialogueStrokePattern(it.item) }
    assertEquals(
      listOf(
        DialogueStrokePattern.SOLID,
        DialogueStrokePattern.DASHED,
        DialogueStrokePattern.DOTTED,
        DialogueStrokePattern.DOUBLE_WAVE
      ),
      patterns
    )

    composeTestRule.setContent {
      WavyDialogueText(
        text = rendered,
        style = TextStyle(
          fontSize = 18.sp,
          fontWeight = FontWeight(600),
          color = Color.Black
        ),
        isDarkTheme = true
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithText(raw).assertCountEquals(1)

    val node = composeTestRule.onNodeWithText(raw).fetchSemanticsNode()
    val stateDesc = node.config.getOrNull(SemanticsProperties.StateDescription)
    assertTrue(stateDesc != null && stateDesc.contains("Speaker 1") && stateDesc.contains("Speaker 4"))
  }

  @Test
  fun blankSpeakerAnnotationAndExplicitLabel_handledGracefully() {
    val blankAnnotated = buildAnnotatedString {
      append("“空白说话人测试。”")
      addStringAnnotation(
        tag = DialogueEngine.DIALOGUE_SPEAKER_ANNOTATION_TAG,
        annotation = "   ",
        start = 0,
        end = length
      )
    }

    composeTestRule.setContent {
      WavyDialogueText(
        text = blankAnnotated,
        style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight(700), color = Color.Black),
        isDarkTheme = false
      )
    }

    composeTestRule.waitForIdle()
    val blankNode = composeTestRule.onNodeWithText("“空白说话人测试。”").fetchSemanticsNode()
    assertNull(blankNode.config.getOrNull(SemanticsProperties.StateDescription))
  }

  @Test
  fun explicitSpeakerSemanticLabel_setsStateDescription() {
    val line = "“你好，世界。”"

    composeTestRule.setContent {
      WavyDialogueText(
        text = AnnotatedString(line),
        style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight(700), color = Color.Black),
        isDarkTheme = false,
        speakerSemanticLabel = "旁白"
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithText(line).assertCountEquals(1)
    val node = composeTestRule.onNodeWithText(line).fetchSemanticsNode()
    assertEquals("旁白", node.config.getOrNull(SemanticsProperties.StateDescription))
  }
}
