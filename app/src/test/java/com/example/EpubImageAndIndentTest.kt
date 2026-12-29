package com.example

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import com.example.parser.EpubParser
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderSettings
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.DialogueEngine
import com.example.reader.engine.ReaderContentBlock
import com.example.reader.engine.StyledReaderBlock
import com.example.ui.components.PagedReaderView
import com.example.ui.screens.ReaderSettingsSheetContent
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class EpubImageAndIndentTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createValidPngBytes(width: Int = 32, height: Int = 24): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.rgb(92, 130, 214))
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun buildTestEpubBytes(pngBytes: ByteArray): ByteArray {
    val base64Png = android.util.Base64.encodeToString(pngBytes, android.util.Base64.NO_WRAP)
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zos ->
      fun put(name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
      }
      put(
        "META-INF/container.xml",
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
        """.trimIndent().toByteArray()
      )
      put(
        "OEBPS/content.opf",
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>图文测试书</dc:title>
            <dc:creator>测试作者</dc:creator>
          </metadata>
          <manifest>
            <item id="cover-img" href="Images/cover.png" media-type="image/png" properties="cover-image"/>
            <item id="img1" href="Images/scene.png" media-type="image/png"/>
            <item id="img2" href="Images/svg_plate.png" media-type="image/png"/>
            <item id="ch_cover" href="Text/cover_page.xhtml" media-type="application/xhtml+xml"/>
            <item id="ch1" href="Text/chapter1.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="ch_cover"/>
            <itemref idref="ch1"/>
          </spine>
        </package>
        """.trimIndent().toByteArray()
      )
      put("OEBPS/Images/cover.png", pngBytes)
      put("OEBPS/Images/scene.png", pngBytes)
      put("OEBPS/Images/svg_plate.png", pngBytes)

      // Image-only SVG cover page (must NOT be dropped!)
      put(
        "OEBPS/Text/cover_page.xhtml",
        """
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:xlink="http://www.w3.org/1999/xlink">
          <head><title>扉页插画</title></head>
          <body>
            <svg viewBox="0 0 600 800"><image width="600" height="800" xlink:href="../Images/svg_plate.png"/></svg>
          </body>
        </html>
        """.trimIndent().toByteArray()
      )

      // Mixed text + relative <img> + inline data-uri <img>
      put(
        "OEBPS/Text/chapter1.xhtml",
        """
        <html xmlns="http://www.w3.org/1999/xhtml">
          <head><title>第一章</title></head>
          <body>
            <h1>第一章 江南细雨</h1>
            <p>清晨的薄雾还未散尽，河畔传来轻柔的桨声。</p>
            <p><img src="../Images/scene.png" alt="江南雨景"/></p>
            <p>“你看这幅画，像不像去年的姑苏？”他笑着说道。</p>
            <p><img src="data:image/png;base64,$base64Png" alt="内嵌小图"/></p>
          </body>
        </html>
        """.trimIndent().toByteArray()
      )
    }
    return out.toByteArray()
  }

  @Test
  fun epubParser_extractsHtmlImgSvgImageAndDataUriToDisk() {
    val png = createValidPngBytes()
    val epubBytes = buildTestEpubBytes(png)
    val tempDir: File = Files.createTempDirectory("epub_img_test").toFile()
    try {
      val parsed = EpubParser.parse(
        inputStream = ByteArrayInputStream(epubBytes),
        filename = "illustrated.epub",
        imageOutputDir = tempDir
      )

      assertEquals("图文测试书", parsed.title)
      assertEquals("测试作者", parsed.author)
      assertNotNull("EPUB cover should be extracted", parsed.coverImageData)
      assertEquals("Both SVG cover page and chapter 1 should be kept", 2, parsed.chapters.size)

      // Chapter 0: SVG image-only page
      val ch0Blocks = ChapterContentEngine.parseBlocks(parsed.chapters[0].content, indentChars = 2)
      assertEquals(1, ch0Blocks.size)
      assertTrue(ch0Blocks[0] is ReaderContentBlock.ImageBlock)
      val svgImgFile = File((ch0Blocks[0] as ReaderContentBlock.ImageBlock).imagePath)
      assertTrue("SVG extracted image file must exist on disk", svgImgFile.exists() && svgImgFile.length() > 0)

      // Chapter 1: text + scene.png + text + base64 inline png
      val ch1Blocks = ChapterContentEngine.parseBlocks(parsed.chapters[1].content, indentChars = 2)
      val imgBlocks = ch1Blocks.filterIsInstance<ReaderContentBlock.ImageBlock>()
      assertEquals("Chapter 1 should contain 2 images (relative + data URI)", 2, imgBlocks.size)
      assertEquals("江南雨景", imgBlocks[0].altText)
      assertEquals("内嵌小图", imgBlocks[1].altText)
      imgBlocks.forEach { block ->
        assertTrue("Extracted image must exist: ${block.imagePath}", File(block.imagePath).exists())
      }

      val textBlocks = ch1Blocks.filterIsInstance<ReaderContentBlock.TextBlock>()
      assertTrue(textBlocks.size >= 2)
      assertTrue(
        "Text block should start with 2 full-width spaces",
        textBlocks.first().text.startsWith("\u3000\u3000")
      )
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun paragraphIndentation_defaultsToTwoCharsAndFormatsCleanlyWithoutDoubleIndent() {
    val defaultSettings = ReaderSettings()
    assertTrue(defaultSettings.paragraphIndentEnabled)
    assertEquals(2, defaultSettings.paragraphIndentChars)
    assertEquals(2, defaultSettings.effectiveIndentChars)

    val raw = "　　第一段已有缩进。\n\n   第二段有半角空格。\n\n第三段顶格。"

    val indented2 = ChapterContentEngine.formatParagraphIndentation(raw, 2)
    val lines2 = indented2.lines().filter { it.isNotEmpty() }
    assertEquals(3, lines2.size)
    assertEquals("\u3000\u3000第一段已有缩进。", lines2[0])
    assertEquals("\u3000\u3000第二段有半角空格。", lines2[1])
    assertEquals("\u3000\u3000第三段顶格。", lines2[2])

    // Switching to 0 (no indent) strips pre-existing indentation cleanly
    val noIndent = ChapterContentEngine.formatParagraphIndentation(raw, 0)
    val lines0 = noIndent.lines().filter { it.isNotEmpty() }
    assertEquals("第一段已有缩进。", lines0[0])
    assertEquals("第二段有半角空格。", lines0[1])
    assertEquals("第三段顶格。", lines0[2])

    // Switching to 4 chars indents by exactly 4 full-width spaces
    val indented4 = ChapterContentEngine.formatParagraphIndentation(raw, 4)
    assertTrue(indented4.startsWith("\u3000\u3000\u3000\u3000第一段"))
  }

  @Test
  fun pagedReaderView_rendersExtractedEpubInlineImageCleanly() {
    val png = createValidPngBytes(120, 90)
    val tempFile = File.createTempFile("epub_render_test", ".png")
    tempFile.writeBytes(png)
    try {
      val rawChapter = """
        第一段文字介绍这幅插画的背景。

        ${ChapterContentEngine.buildImageMarker(tempFile.absolutePath, "测试插画")}

        “这幅画真是太好看了！”她惊叹道。
      """.trimIndent()

      val styledBlocks = ChapterContentEngine.parseBlocks(rawChapter, indentChars = 2).map { block ->
        when (block) {
          is ReaderContentBlock.TextBlock -> StyledReaderBlock.Text(
            content = DialogueEngine.renderText(block.text, true, Color(0xFFD97706)),
            startOffset = block.startOffset,
            endOffset = block.endOffset
          )
          is ReaderContentBlock.ImageBlock -> StyledReaderBlock.Image(
            imagePath = block.imagePath,
            altText = block.altText,
            startOffset = block.startOffset,
            endOffset = block.endOffset
          )
          is ReaderContentBlock.LinkBlock -> StyledReaderBlock.Link(
            targetChapterIndex = block.targetChapterIndex,
            label = block.label,
            startOffset = block.startOffset,
            endOffset = block.endOffset
          )
          is ReaderContentBlock.PdfPageBlock -> StyledReaderBlock.Text(
            content = AnnotatedString(""),
            startOffset = block.startOffset,
            endOffset = block.endOffset
          )
        }
      }

      composeTestRule.setContent {
        PagedReaderView(
          chapterIndex = 0,
          totalChapters = 1,
          chapterTitle = "图文测试章",
          renderedContent = AnnotatedString(""),
          settings = ReaderSettings(pageTurnMode = PageTurnMode.COVER),
          customWatermarkBitmap = null,
          initialCharOffset = 0,
          restoreRequest = null,
          pageTurnEvents = MutableSharedFlow(),
          onToggleControls = {},
          onRequestPrevChapterEnd = {},
          onRequestNextChapter = {},
          onRestoreConsumed = {},
          onProgressChanged = { _, _, _, _ -> },
          styledBlocks = styledBlocks
        )
      }

      composeTestRule.waitForIdle()
      val imgNodes = composeTestRule.onAllNodesWithTag("epub_inline_image").fetchSemanticsNodes()
      assertTrue("PagedReaderView should render EPUB inline image node", imgNodes.isNotEmpty())
    } finally {
      tempFile.delete()
    }
  }

  @Test
  fun readerSettingsSheet_controlsParagraphIndentAtBottom() {
    var settings by mutableStateOf(ReaderSettings())

    composeTestRule.setContent {
      ReaderSettingsSheetContent(
        settings = settings,
        onUpdateSettings = { transform -> settings = transform(settings) },
        onPickWatermarkImage = {},
        onClearWatermarkImage = {},
        onImportFont = {},
        onDeleteCustomFont = {}
      )
    }

    composeTestRule.waitForIdle()
    assertEquals(2, settings.effectiveIndentChars)

    // Scroll to bottom and toggle paragraph indent OFF via switch
    composeTestRule.onNodeWithTag("paragraph_indent_switch").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertFalse(settings.paragraphIndentEnabled)
    assertEquals(0, settings.effectiveIndentChars)

    // Select 4-character preset chip -> re-enables with 4 chars
    composeTestRule.onNodeWithTag("paragraph_indent_preset_4").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue(settings.paragraphIndentEnabled)
    assertEquals(4, settings.paragraphIndentChars)
    assertEquals(4, settings.effectiveIndentChars)

    // Select 0 ("不缩进") preset chip -> disables indentation
    composeTestRule.onNodeWithTag("paragraph_indent_preset_0").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(0, settings.effectiveIndentChars)
  }

  @Test
  fun epubHtmlUnescape_decodesNamedAndNumericEntitiesAndPreservesUnknownSequences() {
    // Plain string with no '&' returns immediately
    val plain = "没有任何实体的纯文本内容"
    assertEquals(plain, EpubParser.htmlUnescape(plain))

    // Named entities + decimal & hex numeric entities + supplementary plane code point
    val encoded = "&ldquo;Hello&nbsp;&amp;&nbsp;World&rdquo;&mdash;&hellip;&emsp;&#65;&#x4E2D;&#X6587;&#x1F4D6;"
    assertEquals("“Hello & World”—…　A中文📖", EpubParser.htmlUnescape(encoded))

    // Unknown entities, unclosed ampersands, and out-of-range numeric entities pass through verbatim
    val edgeCases = "a & b &unknown; &lt;tag&gt; &#0; &#99999999; &#xZZ; trailing &"
    assertEquals("a & b &unknown; <tag> &#0; &#99999999; &#xZZ; trailing &", EpubParser.htmlUnescape(edgeCases))
  }

  @Test
  fun epubExtractAttr_handlesQuoteStylesAndCaseInsensitiveLookups() {
    val attrs = "id='sec1' HREF=\"chapter1.xhtml#frag\" Data-Src='img/a.png' alt=\"Cover Image\""
    assertEquals("sec1", EpubParser.extractAttr(attrs, "id"))
    assertEquals("chapter1.xhtml#frag", EpubParser.extractAttr(attrs, "href"))
    assertEquals("chapter1.xhtml#frag", EpubParser.extractAttr(attrs, "HREF"))
    assertEquals("img/a.png", EpubParser.extractAttr(attrs, "data-src"))
    assertEquals("Cover Image", EpubParser.extractAttr(attrs, "alt"))
    assertEquals(null, EpubParser.extractAttr(attrs, "missing"))
  }

  @Test
  fun epubMultiFragmentXhtml_splitsCleanlyWithMixedCaseIdAndNameAnchors() {
    val bodyHtml = """
      <p>前导段落</p>
      <div ID="Part_One" name="alias_one"><h2>第一章 启程</h2><p>清晨的薄雾笼罩着河面。</p></div>
      <section NAME='Part_Two'><h2>第二章 远航</h2><p>白帆在微风中缓缓升起。</p></section>
      <a id="part_one">duplicate anchor should not overwrite earliest offset</a>
    """.trimIndent()

    val index = EpubParser.indexAnchorTagStarts(bodyHtml)
    assertEquals(bodyHtml.indexOf("<div ID=\"Part_One\""), index["part_one"])
    assertEquals(bodyHtml.indexOf("<div ID=\"Part_One\""), index["alias_one"])
    assertEquals(bodyHtml.indexOf("<section NAME='Part_Two'"), index["part_two"])

    val containerXml = """
      <?xml version="1.0"?>
      <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
        <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
      </container>
    """.trimIndent()
    val contentOpf = """
      <?xml version="1.0" encoding="UTF-8"?>
      <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
        <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
          <dc:title>合集测试</dc:title>
          <dc:creator>测试作者</dc:creator>
        </metadata>
        <manifest>
          <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
          <item id="all" href="all.xhtml" media-type="application/xhtml+xml"/>
        </manifest>
        <spine toc="ncx">
          <itemref idref="all"/>
        </spine>
      </package>
    """.trimIndent()
    val tocNcx = """
      <?xml version="1.0" encoding="UTF-8"?>
      <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
        <navMap>
          <navPoint id="np1" playOrder="1">
            <navLabel><text>第一章 启程</text></navLabel>
            <content src="all.xhtml#part_one"/>
          </navPoint>
          <navPoint id="np2" playOrder="2">
            <navLabel><text>第二章 远航</text></navLabel>
            <content src="all.xhtml#part_two"/>
          </navPoint>
        </navMap>
      </ncx>
    """.trimIndent()
    val combinedXhtml = "<html><body>$bodyHtml</body></html>"

    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      mapOf(
        "META-INF/container.xml" to containerXml,
        "OEBPS/content.opf" to contentOpf,
        "OEBPS/toc.ncx" to tocNcx,
        "OEBPS/all.xhtml" to combinedXhtml
      ).forEach { (name, text) ->
        zos.putNextEntry(ZipEntry(name))
        zos.write(text.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
    }

    val parsed = EpubParser.parse(ByteArrayInputStream(baos.toByteArray()), "合集测试.epub")
    assertEquals(2, parsed.chapters.size)
    assertEquals("第一章 启程", parsed.chapters[0].title)
    assertTrue(parsed.chapters[0].content.contains("清晨的薄雾笼罩着河面"))
    assertFalse(parsed.chapters[0].content.contains("白帆在微风中缓缓升起"))
    assertEquals("第二章 远航", parsed.chapters[1].title)
    assertTrue(parsed.chapters[1].content.contains("白帆在微风中缓缓升起"))
  }
}
