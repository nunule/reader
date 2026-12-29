package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.parser.EpubParser
import com.example.parser.TxtParser
import com.example.preferences.ReaderSettings
import com.example.ui.components.EditableRangeSlider
import com.example.ui.components.LiquidGlassBottomBar
import com.example.ui.components.computeOpticalWeightStyle
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.NavigationTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TocAndSliderSmoothnessTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `txt parser recognizes diverse chinese volume compact traditional and special chapters`() {
    val content = "\uFEFF" + """
      这是一段写在最前面的内容简介与前言说明，字数超过二十五个字，不应该被解析器静默丢弃。

      目录
      第一章初遇
      第 2 章 风起
      【第叁話 暗涌】
      番外 归途

      楔子 霜降
      霜降之夜，山风微寒，远村灯火若隐若现。

      第一卷 尘世篇

      第一章初遇
      少年站在渡口，望着江面雾气升腾。第一章里他还没有意识到命运已经悄然改变。

      第 2 章 风起
      北风卷起竹叶，客栈外传来马蹄声。

      【第叁話 暗涌】
      古寺钟声敲响，夜色深沉。

      番外 归途
      多年以后，故人重逢于长安城南。

      后记
      感谢每一位读到这里的读者。
    """.trimIndent()

    val book = TxtParser.parse(ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)), "长夜行 - 墨白.txt")
    assertEquals("长夜行", book.title)
    assertEquals("墨白", book.author)

    val titles = book.chapters.map { it.title }
    // Preface preserved, fake TOC cluster skipped, empty volume folded into 第一章初遇
    assertTrue("Expected 前言 to be preserved: $titles", titles.first() == "前言")
    assertTrue("Expected 楔子 霜降: $titles", titles.any { it.contains("楔子") })
    assertTrue("Expected volume folded into 第一章初遇: $titles", titles.any { it.contains("第一卷") && it.contains("第一章初遇") })
    assertTrue("Expected 第 2 章 风起: $titles", titles.any { it.contains("第 2 章") })
    assertTrue("Expected 第叁話 暗涌: $titles", titles.any { it.contains("第叁話") })
    assertTrue("Expected 番外 归途: $titles", titles.any { it.contains("番外") })
    assertTrue("Expected 后记: $titles", titles.any { it.contains("后记") })
    assertEquals("Should skip fake TOC cluster and produce exactly 7 real chapters: $titles", 7, book.chapters.size)
  }

  @Test
  fun `txt parser recognizes numbered chinese-list bracketed and english headings`() {
    val numberedBook = TxtParser.parse(
      ByteArrayInputStream(
        """
        序言
        这是全书的序言部分，介绍创作背景与结构安排。

        1. 晨光初现
        清晨的第一缕阳光洒在窗台，房间里逐渐亮堂起来。

        2、旧街漫步
        青石板路上还残留着昨夜细雨的痕迹。

        3. 归航
        暮色降临，渔船缓缓驶入港湾。
        """.trimIndent().toByteArray()
      ),
      "散文集.txt"
    )
    assertEquals(4, numberedBook.chapters.size)
    assertEquals("序言", numberedBook.chapters[0].title)
    assertEquals("1. 晨光初现", numberedBook.chapters[1].title)
    assertEquals("2、旧街漫步", numberedBook.chapters[2].title)
    assertEquals("3. 归航", numberedBook.chapters[3].title)

    val englishBook = TxtParser.parse(
      ByteArrayInputStream(
        """
        Prologue
        Long before the storm arrived, the harbor slept quietly.

        Chapter 1: The Departure
        The sails caught the morning wind as the ship left port.

        Chapter II - Across the Strait
        Grey waves rolled under a pale silver sky.

        Epilogue
        Years later, the lighthouse still stood on the cliff.
        """.trimIndent().toByteArray()
      ),
      "Sea Voyage.txt"
    )
    assertEquals(4, englishBook.chapters.size)
    assertEquals("Prologue", englishBook.chapters[0].title)
    assertEquals("Chapter 1: The Departure", englishBook.chapters[1].title)
    assertEquals("Chapter II - Across the Strait", englishBook.chapters[2].title)
    assertEquals("Epilogue", englishBook.chapters[3].title)

    // Prose sentences must NOT trigger false positive headings
    assertFalse(TxtParser.isLikelyChapterTitle("1000个人走进广场，然后大家开始热烈讨论起来。"))
    assertFalse(TxtParser.isLikelyChapterTitle("2024年春天的某个午后，风轻轻吹过树梢。"))
    assertTrue(TxtParser.isLikelyChapterTitle("（一）春晓"))
    assertTrue(TxtParser.isLikelyChapterTitle("## 第二节 方法论"))
  }

  @Test
  fun `epub parser reads epub2 ncx toc titles and decodes numeric entities`() {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zos ->
      fun put(name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
      put(
        "META-INF/container.xml",
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>
        """.trimIndent()
      )
      put(
        "OEBPS/content.opf",
        """
        <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>NCX 测试书</dc:title>
            <dc:creator>古人</dc:creator>
          </metadata>
          <manifest>
            <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
            <item id="c1" href="Text/part1.xhtml" media-type="application/xhtml+xml"/>
            <item id="c2" href="Text/part2.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine toc="ncx">
            <itemref idref="c1"/>
            <itemref idref="c2"/>
          </spine>
        </package>
        """.trimIndent()
      )
      put(
        "OEBPS/toc.ncx",
        """
        <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
          <navMap>
            <navPoint id="np1" playOrder="1">
              <navLabel><text>第一回 &#x4E2D;&#25991;开篇</text></navLabel>
              <content src="Text/part1.xhtml"/>
              <navPoint id="np2" playOrder="2">
                <navLabel><text>第二回 嵌套章节</text></navLabel>
                <content src="Text/part2.xhtml"/>
              </navPoint>
            </navPoint>
          </navMap>
        </ncx>
        """.trimIndent()
      )
      put(
        "OEBPS/Text/part1.xhtml",
        "<html><head><title>Unknown</title></head><body><p>正文一，包含数字实体 &#x4E66;&#26412;。</p></body></html>"
      )
      put(
        "OEBPS/Text/part2.xhtml",
        "<html><head><title>Unknown</title></head><body><p>正文二，嵌套目录也能识别。</p></body></html>"
      )
    }

    val parsed = EpubParser.parse(ByteArrayInputStream(out.toByteArray()), "ncx_book.epub")
    assertEquals(2, parsed.chapters.size)
    assertEquals("第一回 中文开篇", parsed.chapters[0].title)
    assertEquals("第二回 嵌套章节", parsed.chapters[1].title)
    assertTrue(parsed.chapters[0].content.contains("书本"))
  }

  @Test
  fun `epub parser reads epub3 nav xhtml and splits single xhtml by fragment anchors`() {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zos ->
      fun put(name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
      put(
        "META-INF/container.xml",
        """
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles><rootfile full-path="OPS/package.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>
        """.trimIndent()
      )
      put(
        "OPS/package.opf",
        """
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>EPUB3 分段锚点书</dc:title>
            <dc:creator>作者甲</dc:creator>
          </metadata>
          <manifest>
            <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
            <item id="all" href="book.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="nav"/>
            <itemref idref="all"/>
          </spine>
        </package>
        """.trimIndent()
      )
      put(
        "OPS/nav.xhtml",
        """
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
          <body>
            <nav epub:type="toc">
              <ol>
                <li><a href="book.xhtml#sec1">第一章 黎明</a></li>
                <li><a href="book.xhtml#sec2">第二章 正午</a></li>
                <li><a href="book.xhtml#sec3">第三章 黄昏</a></li>
              </ol>
            </nav>
          </body>
        </html>
        """.trimIndent()
      )
      put(
        "OPS/book.xhtml",
        """
        <html xmlns="http://www.w3.org/1999/xhtml">
          <head><title>EPUB3 分段锚点书</title></head>
          <body>
            <section id="sec1"><p>黎明时分，微光穿过窗棂。</p></section>
            <section id="sec2"><p>正午阳光炽烈，街道安静。</p></section>
            <section id="sec3"><p>黄昏将至，晚霞映红天际。</p></section>
          </body>
        </html>
        """.trimIndent()
      )
    }

    val parsed = EpubParser.parse(ByteArrayInputStream(out.toByteArray()), "epub3_anchor.epub")
    assertEquals(3, parsed.chapters.size)
    assertEquals("第一章 黎明", parsed.chapters[0].title)
    assertTrue(parsed.chapters[0].content.contains("黎明时分"))
    assertEquals("第二章 正午", parsed.chapters[1].title)
    assertTrue(parsed.chapters[1].content.contains("正午阳光"))
    assertEquals("第三章 黄昏", parsed.chapters[2].title)
    assertTrue(parsed.chapters[2].content.contains("黄昏将至"))
  }

  @Test
  fun `optical font weight synthesis scales continuously across 100 to 1000`() {
    val fontSizePx = 54f
    val w100 = computeOpticalWeightStyle(100, fontSizePx)
    val w250 = computeOpticalWeightStyle(250, fontSizePx)
    val w400 = computeOpticalWeightStyle(400, fontSizePx)
    val w500 = computeOpticalWeightStyle(500, fontSizePx)
    val w600 = computeOpticalWeightStyle(600, fontSizePx)
    val w700 = computeOpticalWeightStyle(700, fontSizePx)
    val w900 = computeOpticalWeightStyle(900, fontSizePx)

    assertTrue("100 should be optically lighter than 250", w100.alphaFactor < w250.alphaFactor)
    assertTrue("250 should be optically lighter than 400", w250.alphaFactor < w400.alphaFactor)
    assertEquals(0f, w400.strokeWidthPx, 0.001f)
    assertEquals(1f, w400.alphaFactor, 0.001f)
    assertTrue("500 should add crisp optical stroke", w500.strokeWidthPx > 0.5f)
    assertTrue("600 should be bolder than 500", w600.strokeWidthPx > w500.strokeWidthPx)
    assertTrue("700 should be bolder than 600", w700.strokeWidthPx > w600.strokeWidthPx)
    assertTrue("900 should be bolder than 700", w900.strokeWidthPx > w700.strokeWidthPx)
    assertEquals("粗体 700", ReaderSettings.formatFontWeightLabel(700))
    assertEquals("中等 500", ReaderSettings.formatFontWeightLabel(500))
  }

  @Test
  fun `editable range slider renders and updates cleanly`() {
    var weight by mutableFloatStateOf(400f)
    var maxWeight by mutableFloatStateOf(700f)

    composeTestRule.setContent {
      ReaderLifeTheme {
        EditableRangeSlider(
          label = "字体粗细",
          value = weight,
          minValue = 100f,
          currentMax = maxWeight,
          defaultMax = 700f,
          hardMax = 1000f,
          stepIncrement = 50f,
          unitSuffix = "",
          isDecimal = false,
          valueFormatter = { v -> ReaderSettings.formatFontWeightLabel(v.toInt()) },
          testTagPrefix = "test_weight",
          onValueChange = { weight = it },
          onMaxChange = { maxWeight = it }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("test_weight_slider").assertIsDisplayed()
    composeTestRule.onNodeWithText("常规 400").assertIsDisplayed()
  }

  @Test
  fun `liquid glass bottom bar displays all three tabs and switches selection`() {
    var selectedTab by mutableStateOf(NavigationTab.BOOKSHELF)

    composeTestRule.setContent {
      ReaderLifeTheme {
        LiquidGlassBottomBar(
          currentTab = selectedTab,
          onSelectTab = { selectedTab = it }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_bookshelf").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_stats").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_settings").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_stats").performClick()
    composeTestRule.waitForIdle()
    assertEquals(NavigationTab.STATS, selectedTab)

    composeTestRule.onNodeWithTag("nav_tab_settings").performClick()
    composeTestRule.waitForIdle()
    assertEquals(NavigationTab.SETTINGS, selectedTab)
  }

  @Test
  fun `txt parser rejects stray prose lines and duplicate consecutive headings without inflating chapter count`() {
    val content = """
      第一章 初遇

      第一章 初遇
      第一场雪下得很大，街上行人稀少。
      第一节课老师讲了很多故事，大家听得津津有味。
      第一回合双方势均力敌，谁也不肯退让。
      第二关终于过了，众人松了一口气。
      第一首曲子真好听。
      结局 谁也没想到会是这样。
      Day 3 of the journey was rainy.

      第二章 重逢
      多年以后，他们在江南的茶馆再次相遇。
      “第一章的故事你还记得吗？”她轻声问道。

      第三章 远行
      天色微明，汽笛拉响，列车驶向远方。
    """.trimIndent()

    val book = TxtParser.parse(ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)), "防误判测试.txt")
    val titles = book.chapters.map { it.title }
    assertEquals("Should recognize exactly 3 real chapters without phantom splits: $titles", 3, book.chapters.size)
    assertEquals("第一章 初遇", titles[0])
    assertEquals("第二章 重逢", titles[1])
    assertEquals("第三章 远行", titles[2])
    assertTrue(book.chapters[0].content.contains("第一场雪下得很大"))
    assertTrue(book.chapters[0].content.contains("第二关终于过了"))
  }

  @Test
  fun `epub parser skips pure-link epub2 toc page in spine and avoids duplicate chapters`() {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zos ->
      fun put(name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
      put(
        "META-INF/container.xml",
        """
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>
        """.trimIndent()
      )
      put(
        "OEBPS/content.opf",
        """
        <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>无冗余目录测试</dc:title>
            <dc:creator>作者乙</dc:creator>
          </metadata>
          <manifest>
            <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
            <item id="html_toc" href="Text/toc.xhtml" media-type="application/xhtml+xml"/>
            <item id="c1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
            <item id="c2" href="Text/ch2.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine toc="ncx">
            <itemref idref="html_toc"/>
            <itemref idref="c1"/>
            <itemref idref="c1"/>
            <itemref idref="c2"/>
          </spine>
        </package>
        """.trimIndent()
      )
      put(
        "OEBPS/toc.ncx",
        """
        <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
          <navMap>
            <navPoint id="n1" playOrder="1"><navLabel><text>第一章 启程</text></navLabel><content src="Text/ch1.xhtml"/></navPoint>
            <navPoint id="n2" playOrder="2"><navLabel><text>第二章 抵达</text></navLabel><content src="Text/ch2.xhtml"/></navPoint>
          </navMap>
        </ncx>
        """.trimIndent()
      )
      put(
        "OEBPS/Text/toc.xhtml",
        """
        <html><head><title>目录</title></head><body>
          <h1>目录</h1>
          <ul>
            <li><a href="ch1.xhtml">第一章 启程</a></li>
            <li><a href="ch2.xhtml">第二章 抵达</a></li>
            <li><a href="ch2.xhtml#end">尾声</a></li>
          </ul>
        </body></html>
        """.trimIndent()
      )
      put("OEBPS/Text/ch1.xhtml", "<html><body><p>这是第一章的正文内容。</p></body></html>")
      put("OEBPS/Text/ch2.xhtml", "<html><body><p>这是第二章的正文内容。</p></body></html>")
    }

    val parsed = EpubParser.parse(ByteArrayInputStream(out.toByteArray()), "epub2_with_toc.epub")
    assertEquals("Should skip toc.xhtml and deduplicate spine idref", 2, parsed.chapters.size)
    assertEquals("第一章 启程", parsed.chapters[0].title)
    assertEquals("第二章 抵达", parsed.chapters[1].title)
  }

  @Test
  fun `reader settings sheet switches cleanly across all four rounded pill tabs`() {
    var settings by mutableStateOf(ReaderSettings())

    composeTestRule.setContent {
      ReaderLifeTheme {
        com.example.ui.screens.ReaderSettingsSheetContent(
          settings = settings,
          onUpdateSettings = { settings = it(settings) },
          onPickWatermarkImage = {},
          onClearWatermarkImage = {},
          onImportFont = {},
          onDeleteCustomFont = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("reader_settings_sheet_container").assertIsDisplayed()
    composeTestRule.onNodeWithTag("reader_settings_tab_0").assertIsDisplayed()
    composeTestRule.onNodeWithTag("reader_settings_tab_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("reader_settings_tab_2").assertIsDisplayed()
    composeTestRule.onNodeWithTag("reader_settings_tab_3").assertIsDisplayed()

    composeTestRule.onNodeWithTag("reader_settings_tab_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("阅读纸张").assertIsDisplayed()

    composeTestRule.onNodeWithTag("reader_settings_tab_2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("翻页动画").assertIsDisplayed()

    composeTestRule.onNodeWithTag("reader_settings_tab_3").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("角色对话彩笔波浪高亮").assertIsDisplayed()
  }

  @Test
  fun `toc sheet renders spacious layout pill tabs reverse toggle and fast scrollbar`() {
    val sampleChapters = (1..30).map { idx ->
      com.example.data.ChapterSummary(
        id = idx.toLong(),
        bookId = 1L,
        chapterIndex = idx - 1,
        title = "第${idx}章 测试章节",
        characterCount = 4
      )
    }
    var selectedChapter = -1
    var closed = false

    composeTestRule.setContent {
      ReaderLifeTheme {
        com.example.ui.screens.TocBottomSheetContent(
          chapters = sampleChapters,
          bookmarks = emptyList(),
          currentChapterIndex = 5,
          bookTitle = "测试长篇",
          onSelectChapter = { selectedChapter = it },
          onSelectBookmark = {},
          onDeleteBookmark = {},
          onClose = { closed = true }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("toc_sheet_container").assertIsDisplayed()
    composeTestRule.onNodeWithTag("toc_tab_0").assertIsDisplayed()
    composeTestRule.onNodeWithTag("toc_tab_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("toc_fast_scrollbar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("toc_reverse_order_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("toc_tab_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("暂无书签", substring = true).assertIsDisplayed()

    composeTestRule.onNodeWithTag("toc_tab_0").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("toc_reverse_order_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("第30章 测试章节").assertIsDisplayed()

    composeTestRule.onNodeWithTag("toc_close_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(closed)
    assertEquals(-1, selectedChapter)
  }
}
