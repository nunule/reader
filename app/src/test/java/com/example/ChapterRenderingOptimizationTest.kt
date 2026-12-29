package com.example

import com.example.data.ChapterSummary
import com.example.data.HighlightEntity
import com.example.preferences.ChineseConversionMode
import com.example.preferences.ReaderSettings
import com.example.reader.engine.StyledReaderBlock
import com.example.ui.screens.TocLookupIndex
import com.example.ui.screens.buildStyledBlocks
import com.example.ui.screens.enrichPlainTextTocLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChapterRenderingOptimizationTest {

  @Test
  fun `TocLookupIndex handles duplicate titles with self exclusion and prose early exit`() {
    val chapters = listOf(
      ChapterSummary(id = 1, bookId = 1L, chapterIndex = 0, title = "目录", characterCount = 10),
      ChapterSummary(id = 2, bookId = 1L, chapterIndex = 1, title = "第一章 初遇", characterCount = 100),
      ChapterSummary(id = 3, bookId = 1L, chapterIndex = 2, title = "第一章 初遇", characterCount = 100),
      ChapterSummary(id = 4, bookId = 1L, chapterIndex = 3, title = "第二章 归途", characterCount = 100)
    )

    val index = TocLookupIndex.build(chapters)

    // Exact match returns first matching chapter index != excludeChapterIndex
    assertEquals(1, index.lookup("第一章初遇", excludeChapterIndex = 0))
    // When on chapter 1, duplicate title resolves to chapter 2 (self-exclusion)
    assertEquals(2, index.lookup("第一章初遇", excludeChapterIndex = 1))
    // Unique title does not self-link
    assertNull(index.lookup("第二章归途", excludeChapterIndex = 3))

    // Prose lines with sentence punctuation or long body should be skipped cleanly by early exit
    val prose = "这是一段普通的小说正文，包含逗号和句号，不应该被误判为目录链接。第一章 初遇的故事从这里开始。"
    val enrichedProse = enrichPlainTextTocLinks(
      rawContent = prose,
      currentChapterTitle = "第一章 初遇",
      currentChapterIndex = 1,
      allChapters = chapters,
      tocLookupIndex = index
    )
    assertEquals(prose, enrichedProse)

    // TOC page lines should be enriched with toc-link markers
    val tocPage = "第一章 初遇\n第二章 归途"
    val enrichedToc = enrichPlainTextTocLinks(
      rawContent = tocPage,
      currentChapterTitle = "目录",
      currentChapterIndex = 0,
      allChapters = chapters,
      tocLookupIndex = index
    )
    assertTrue("Expected TOC link marker, got: $enrichedToc", enrichedToc.contains("[[LINK:1|第一章 初遇]]"))
  }

  @Test
  fun `buildStyledBlocks matches highlights via range sweep and unmatched fallback preserving order`() {
    val paragraphs = listOf(
      "第一段：长安城的大雪落满了朱雀大街。",
      "第二段：灯火通明处，故人踏雪而来。",
      "第三段：钟鼓楼的余音回荡在夜色里。"
    )
    val content = paragraphs.joinToString("\n")
    val p1Start = content.indexOf(paragraphs[1])
    val p2Start = content.indexOf(paragraphs[2])

    val highlights = listOf(
      // Valid offset highlight on paragraph 2
      HighlightEntity(
        id = 10L,
        bookId = 1L,
        chapterIndex = 0,
        chapterTitle = "第一章",
        selectedText = "故人踏雪而来",
        startOffset = p1Start + paragraphs[1].indexOf("故人踏雪而来"),
        endOffset = p1Start + paragraphs[1].indexOf("故人踏雪而来") + 6,
        colorHex = "#FFE082"
      ),
      // Overlapping highlight on paragraph 2 (earlier start, preserves original order)
      HighlightEntity(
        id = 11L,
        bookId = 1L,
        chapterIndex = 0,
        chapterTitle = "第一章",
        selectedText = "灯火通明处，故人",
        startOffset = p1Start + paragraphs[1].indexOf("灯火通明处，故人"),
        endOffset = p1Start + paragraphs[1].indexOf("灯火通明处，故人") + 8,
        colorHex = "#A5D6A7"
      ),
      // Zero-offset fallback highlight on paragraph 3
      HighlightEntity(
        id = 12L,
        bookId = 1L,
        chapterIndex = 0,
        chapterTitle = "第一章",
        selectedText = "钟鼓楼的余音",
        startOffset = 0,
        endOffset = 0,
        colorHex = "#90CAF9"
      ),
      // Drifted-offset fallback highlight on paragraph 1
      HighlightEntity(
        id = 13L,
        bookId = 1L,
        chapterIndex = 0,
        chapterTitle = "第一章",
        selectedText = "朱雀大街",
        startOffset = p2Start + 5,
        endOffset = p2Start + 9,
        colorHex = "#FFAB91"
      )
    )

    val settings = ReaderSettings(
      dialogueHighlightEnabled = false,
      paragraphIndentEnabled = false,
      chineseConversionMode = ChineseConversionMode.ORIGINAL
    )

    val blocks = buildStyledBlocks(
      rawContent = content,
      settings = settings,
      chapterHighlights = highlights
    )

    assertEquals(3, blocks.size)
    // Verify all 4 highlight SpanStyles were applied to the expected paragraphs in order
    val text0 = (blocks[0] as StyledReaderBlock.Text).content
    val text1 = (blocks[1] as StyledReaderBlock.Text).content
    val text2 = (blocks[2] as StyledReaderBlock.Text).content

    val spans0 = text0.spanStyles.map { text0.text.substring(it.start, it.end) }
    val spans1 = text1.spanStyles.map { text1.text.substring(it.start, it.end) }
    val spans2 = text2.spanStyles.map { text2.text.substring(it.start, it.end) }

    assertTrue("Drifted highlight should fall back to paragraph 0, got $spans0", "朱雀大街" in spans0)
    assertEquals(
      "Overlapping highlights on paragraph 1 must preserve original order",
      listOf("故人踏雪而来", "灯火通明处，故人"),
      spans1
    )
    assertTrue("Zero-offset highlight should fall back to paragraph 2, got $spans2", "钟鼓楼的余音" in spans2)
  }

  @Test
  fun `benchmark TOC enrichment and styled block construction on large synthetic chapter`() {
    val chapters = (0 until 2000).map { idx ->
      ChapterSummary(
        id = idx.toLong() + 1,
        bookId = 1L,
        chapterIndex = idx,
        title = "第${idx + 1}章 风起云涌之卷_${idx}",
        characterCount = 500
      )
    }
    val tocIndex = TocLookupIndex.build(chapters)

    val lines = (0 until 200).map { idx ->
      if (idx % 10 == 0) {
        "第${idx + 2}章 风起云涌之卷_${idx + 1}"
      } else {
        "第${idx + 1}段：这是一段用于基准测试的长篇中文小说正文内容，描述了主角在风雪夜归途中的所见所闻与心境变化。"
      }
    }
    val rawContent = lines.joinToString("\n")

    val highlights = (0 until 20).map { idx ->
      val line = lines[idx * 5 + 1]
      val start = rawContent.indexOf(line) + 4
      HighlightEntity(
        id = idx.toLong() + 1,
        bookId = 1L,
        chapterIndex = 0,
        chapterTitle = "第1章",
        selectedText = "这是一段用于基准测试",
        startOffset = start,
        endOffset = start + 10,
        colorHex = "#FFE082"
      )
    }

    val settings = ReaderSettings(
      dialogueHighlightEnabled = false,
      paragraphIndentEnabled = true,
      chineseConversionMode = ChineseConversionMode.ORIGINAL
    )

    // Warm up once
    val enrichedWarm = enrichPlainTextTocLinks(rawContent, "第1章", 0, chapters, tocIndex)
    assertNotNull(buildStyledBlocks(enrichedWarm, settings, "第1章", 0, chapters, highlights, tocIndex))

    val t0 = System.nanoTime()
    val enriched = enrichPlainTextTocLinks(rawContent, "第1章", 0, chapters, tocIndex)
    val blocks = buildStyledBlocks(enriched, settings, "第1章", 0, chapters, highlights, tocIndex)
    val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0

    println("Chapter rendering benchmark (B=2000, L=200, P=200, H=20): ${"%.2f".format(elapsedMs)} ms")
    assertEquals(200, blocks.size)
    assertTrue("Expected fast chapter rendering (<1500ms in Robolectric), took ${elapsedMs}ms", elapsedMs < 1500.0)
  }
}
