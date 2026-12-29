package com.example

import com.example.parser.TxtParser
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtParserTest {

  @Test
  fun headingClassification_handlesMarkdownChineseVolumeAndProseRejection() {
    assertEquals(TxtParser.HeadingTier.TIER1_EXPLICIT, TxtParser.classifyHeadingLine("## 第一章 启程"))
    assertEquals(TxtParser.HeadingTier.TIER1_EXPLICIT, TxtParser.classifyHeadingLine("第一章 风起云涌"))
    assertEquals(TxtParser.HeadingTier.TIER1_EXPLICIT, TxtParser.classifyHeadingLine("第一卷 序幕"))
    assertEquals(TxtParser.HeadingTier.TIER1_EXPLICIT, TxtParser.classifyHeadingLine("Chapter 12: The Return"))
    assertEquals(TxtParser.HeadingTier.TIER2_STRUCTURED, TxtParser.classifyHeadingLine("1. 初见"))
    assertEquals(TxtParser.HeadingTier.NONE, TxtParser.classifyHeadingLine("2024年3月1日，天气晴朗。"))
    assertEquals(TxtParser.HeadingTier.NONE, TxtParser.classifyHeadingLine("“第一章的内容真精彩。”他说道。"))
    assertTrue(TxtParser.isLikelyChapterTitle("第三章 归途"))
    assertFalse(TxtParser.isLikelyChapterTitle("2025年1月1日"))
  }

  @Test
  fun fullWidthSpacesAndNbsp_trimIdenticallyToKotlinTrim() {
    val raw = buildString {
      append("\u3000\u3000第一章\u3000风起\u3000\n")
      append("\u3000\u00A0这是正文第一段，前后带有全角空格与不间断空格。\u00A0\u3000\n")
      append("\u3000\u3000\n")
      append("\u3000\u3000第二章\u3000云涌\u3000\n")
      append("\u3000\u3000这是正文第二段。\u3000")
    }

    val chapters = TxtParser.splitTextIntoChapters(raw)
    assertEquals(2, chapters.size)
    assertEquals("第一章\u3000风起", chapters[0].title)
    assertEquals("这是正文第一段，前后带有全角空格与不间断空格。", chapters[0].content)
    assertEquals("第二章\u3000云涌", chapters[1].title)
    assertEquals("这是正文第二段。", chapters[1].content)
  }

  @Test
  fun fakeTocClusters_areFilteredWhilePreservingRealChaptersAndPreface() {
    val raw = """
      这是一段较长的前言简介，介绍了整个故事的时代背景与主要人物命运，应当被完整保留在第一章之前。

      目录
      第一章 启程
      第二章 远航
      第三章 归来

      第一章 启程
      清晨的海风吹过码头，少年背起行囊踏上了远行的甲板。

      第二章 远航
      穿过漫长的迷雾海峡后，远方终于浮现出灯塔微弱的光芒。

      第三章 归来
      多年以后，当船帆再次映入港湾，一切早已物是人非。
    """.trimIndent()

    val chapters = TxtParser.splitTextIntoChapters(raw)
    assertEquals(4, chapters.size)
    assertEquals("前言", chapters[0].title)
    assertTrue(chapters[0].content.contains("时代背景"))
    assertEquals("第一章 启程", chapters[1].title)
    assertTrue(chapters[1].content.contains("清晨的海风"))
    assertEquals("第二章 远航", chapters[2].title)
    assertEquals("第三章 归来", chapters[3].title)
  }

  @Test
  fun duplicateHeadingsAndEmptyVolumeHeaders_areDeduplicatedAndFolded() {
    val raw = """
      第一卷 山河卷

      第一章 初始
      山谷中的钟声在黎明前敲响，惊起一片飞鸟。

      第二章 问剑
      第二章 问剑
      剑光如雪，在石阶上留下一道浅痕。
    """.trimIndent()

    val chapters = TxtParser.splitTextIntoChapters(raw)
    assertEquals(2, chapters.size)
    assertEquals("第一卷 山河卷 · 第一章 初始", chapters[0].title)
    assertTrue(chapters[0].content.contains("山谷中的钟声"))
    assertEquals("第二章 问剑", chapters[1].title)
    assertTrue(chapters[1].content.contains("剑光如雪"))
  }

  @Test
  fun largeMultiChapterBook_parsesAllChaptersAccurately() {
    val chapterCount = 500
    val novel = buildString(chapterCount * 200) {
      for (i in 1..chapterCount) {
        append("第${i}章 星辰大海第${i}幕\n")
        append("\u3000\u3000这是第${i}章的正文内容，风吹过古老的城墙，远处传来悠长的号角声。\n\n")
      }
    }

    val parsed = TxtParser.parse(
      inputStream = ByteArrayInputStream(novel.toByteArray(Charsets.UTF_8)),
      filename = "《星辰大海》（作者：测试君）.txt"
    )
    assertEquals("星辰大海", parsed.title)
    assertEquals("测试君", parsed.author)
    assertEquals(chapterCount, parsed.chapters.size)
    assertEquals("第1章 星辰大海第1幕", parsed.chapters.first().title)
    assertEquals("第500章 星辰大海第500幕", parsed.chapters.last().title)
    assertTrue(parsed.chapters.last().content.contains("这是第500章的正文内容"))
  }
}
