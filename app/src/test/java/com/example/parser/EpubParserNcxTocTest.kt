package com.example.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EpubParserNcxTocTest {

  private fun buildEpubWithNcx(
    ncxXml: String,
    chapters: Map<String, String> = mapOf(
      "OEBPS/Text/ch1.xhtml" to "<html><body><p>第一章正文内容，用来测试目录解析是否准确无误。</p></body></html>",
      "OEBPS/Text/ch2.xhtml" to "<html><body><p>第二章正文内容，用来测试嵌套目录与命名空间前缀。</p></body></html>",
      "OEBPS/Text/ch3.xhtml" to "<html><body><p>第三章正文内容，用来测试 CDATA 与异常 XML 容错。</p></body></html>"
    )
  ): ByteArray {
    val manifestItems = buildString {
      appendLine("""<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""")
      chapters.keys.forEachIndexed { idx, path ->
        val rel = path.removePrefix("OEBPS/")
        appendLine("""<item id="c$idx" href="$rel" media-type="application/xhtml+xml"/>""")
      }
    }
    val spineItems = chapters.keys.indices.joinToString("\n") { idx ->
      """<itemref idref="c$idx"/>"""
    }
    val opf = """
      <?xml version="1.0" encoding="UTF-8"?>
      <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
        <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
          <dc:title>NCX 测试书</dc:title>
          <dc:creator>测试作者</dc:creator>
        </metadata>
        <manifest>
          $manifestItems
        </manifest>
        <spine toc="ncx">
          $spineItems
        </spine>
      </package>
    """.trimIndent()
    val container = """
      <?xml version="1.0" encoding="UTF-8"?>
      <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
        <rootfiles>
          <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
        </rootfiles>
      </container>
    """.trimIndent()

    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zos ->
      fun put(name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
      put("META-INF/container.xml", container)
      put("OEBPS/content.opf", opf)
      put("OEBPS/toc.ncx", ncxXml)
      chapters.forEach { (path, html) -> put(path, html) }
    }
    return out.toByteArray()
  }

  @Test
  fun parseNcxToc_handlesNestedNavPointsInReadingOrder() {
    val ncx = """
      <?xml version="1.0" encoding="UTF-8"?>
      <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
        <docTitle><text>忽略的书名</text></docTitle>
        <navMap>
          <navPoint id="np1" playOrder="1">
            <navLabel><text>第一卷  启程</text></navLabel>
            <content src="Text/ch1.xhtml"/>
            <navPoint id="np1_1" playOrder="2">
              <navLabel><text>第一节 山谷晨雾</text></navLabel>
              <content src="Text/ch2.xhtml"/>
            </navPoint>
          </navPoint>
          <navPoint id="np2" playOrder="3">
            <navLabel><text>第二卷 归途</text></navLabel>
            <content src="Text/ch3.xhtml"/>
          </navPoint>
        </navMap>
      </ncx>
    """.trimIndent()

    val parsed = EpubParser.parse(ByteArrayInputStream(buildEpubWithNcx(ncx)), "nested.epub", null)
    val titles = parsed.chapters.map { it.title }
    assertEquals(listOf("第一卷 启程", "第一节 山谷晨雾", "第二卷 归途"), titles)
  }

  @Test
  fun parseNcxToc_handlesNamespacePrefixesAndCdataLabels() {
    val ncx = """
      <?xml version="1.0" encoding="UTF-8"?>
      <ncx:ncx xmlns:ncx="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
        <ncx:navMap>
          <ncx:navPoint id="np1" playOrder="1">
            <ncx:navLabel><ncx:text><![CDATA[第一章  风起云涌]]></ncx:text></ncx:navLabel>
            <ncx:content src="Text/ch1.xhtml"/>
          </ncx:navPoint>
          <ncx:navPoint id="np2" playOrder="2">
            <ncx:navLabel><ncx:text>第二章 &amp; 尾声</ncx:text></ncx:navLabel>
            <ncx:content src="Text/ch2.xhtml"/>
          </ncx:navPoint>
          <ncx:navPoint id="np3" playOrder="3">
            <ncx:navLabel><ncx:text><![CDATA[第三章 终局]]></ncx:text></ncx:navLabel>
            <ncx:content src="Text/ch3.xhtml"/>
          </ncx:navPoint>
        </ncx:navMap>
      </ncx:ncx>
    """.trimIndent()

    val parsed = EpubParser.parse(ByteArrayInputStream(buildEpubWithNcx(ncx)), "ns_cdata.epub", null)
    val titles = parsed.chapters.map { it.title }
    assertEquals(listOf("第一章 风起云涌", "第二章 & 尾声", "第三章 终局"), titles)
  }

  @Test
  fun parseNcxToc_malformedXmlReturnsCollectedEntriesBeforeErrorWithoutStalling() {
    val ncx = """
      <?xml version="1.0" encoding="UTF-8"?>
      <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
        <navMap>
          <navPoint id="np1" playOrder="1">
            <navLabel><text>有效第一章</text></navLabel>
            <content src="Text/ch1.xhtml"/>
          </navPoint>
          <navPoint id="np2" playOrder="2">
            <navLabel><text>损坏的标签</navLabel>
            <content src="Text/ch2.xhtml"
    """.trimIndent()

    val parsed = EpubParser.parse(ByteArrayInputStream(buildEpubWithNcx(ncx)), "malformed.epub", null)
    assertTrue("Expected valid first chapter title from partial NCX parse: ${parsed.chapters.map { it.title }}",
      parsed.chapters.any { it.title == "有效第一章" }
    )
  }

  @Test
  fun parseNcxToc_blocksDoctypeEntityExpansion() {
    val ncx = """
      <?xml version="1.0" encoding="UTF-8"?>
      <!DOCTYPE ncx [
        <!ENTITY bomb "EXPANDED_SECRET">
      ]>
      <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
        <navMap>
          <navPoint id="np1" playOrder="1">
            <navLabel><text>安全章节</text></navLabel>
            <content src="Text/ch1.xhtml"/>
          </navPoint>
          <navPoint id="np2" playOrder="2">
            <navLabel><text>&bomb;</text></navLabel>
            <content src="Text/ch2.xhtml"/>
          </navPoint>
        </navMap>
      </ncx>
    """.trimIndent()

    val parsed = EpubParser.parse(ByteArrayInputStream(buildEpubWithNcx(ncx)), "doctype.epub", null)
    val titles = parsed.chapters.map { it.title }
    assertFalse("DTD entity must never be expanded: $titles", titles.any { it.contains("EXPANDED_SECRET") })
  }

  @Test
  fun parseNcxToc_adversarialRepeatedNavLabelsWithoutContentCompletesInLinearTime() {
    // 120-repetition case from vulnerability report (previously ~26.5s)
    val ncx120 = "<ncx><navMap>" + "<navLabel><text>a</text></navLabel>\n".repeat(120) + "</navMap></ncx>"
    val epub120 = buildEpubWithNcx(ncx120)
    val start120 = System.nanoTime()
    EpubParser.parse(ByteArrayInputStream(epub120), "test_120.epub", null)
    val elapsed120Ms = (System.nanoTime() - start120) / 1_000_000.0
    assertTrue("Expected linear-time NCX parse for N=120, got ${elapsed120Ms}ms", elapsed120Ms < 500.0)

    // 500-repetition regression check (< 200 ms)
    val ncx500 = "<ncx><navMap>" + "<navLabel><text>a</text></navLabel>\n".repeat(500) + "</navMap></ncx>"
    val epub500 = buildEpubWithNcx(ncx500)
    val start500 = System.nanoTime()
    EpubParser.parse(ByteArrayInputStream(epub500), "test_500.epub", null)
    val elapsed500Ms = (System.nanoTime() - start500) / 1_000_000.0
    assertTrue("Expected linear-time NCX parse for N=500 (< 200ms), got ${elapsed500Ms}ms", elapsed500Ms < 200.0)
  }
}
