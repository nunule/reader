package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.example.parser.PdfPageBitmapCache
import com.example.parser.PdfRendererSession
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.backup.RestoreMode
import com.example.data.AppDatabase
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.toSummary
import com.example.data.DatabaseMigrations
import com.example.parser.EpubParser
import com.example.preferences.ComicReadingMode
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.preferences.UserProfile
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.ReaderContentBlock
import com.example.reader.engine.StyledReaderBlock
import com.example.ui.components.ComicPageItem
import com.example.ui.components.ComicPageSource
import com.example.ui.components.ComicReaderView
import com.example.ui.components.PagedReaderView
import com.example.ui.components.extractComicPages
import com.example.ui.components.isComicBookFormat
import com.example.ui.screens.enrichPlainTextTocLinks
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.PageTurnEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ComicAndTocNavigationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var prefsManager: PreferencesManager
  private lateinit var tempDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
      .build()
    prefsManager = PreferencesManager(context)
    tempDir = File(context.cacheDir, "comic_toc_test_${System.nanoTime()}").apply { mkdirs() }
    File(context.filesDir, "pdf_books").deleteRecursively()
  }

  @After
  fun tearDown() {
    database.close()
    tempDir.deleteRecursively()
    File(context.filesDir, "pdf_books").deleteRecursively()
  }

  private fun createPngBytes(width: Int = 24, height: Int = 36, color: Int = Color.BLUE): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(color)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      entries.forEach { (name, data) ->
        zos.putNextEntry(ZipEntry(name))
        zos.write(data)
        zos.closeEntry()
      }
    }
    return baos.toByteArray()
  }

  @Test
  fun `epub parser eliminates bogus di-N-zhang titles merges calibre splits and resolves in-book toc links`() {
    val png = createPngBytes()
    val containerXml = """
      <?xml version="1.0"?>
      <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
        <rootfiles>
          <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
        </rootfiles>
      </container>
    """.trimIndent()

    val contentOpf = """
      <?xml version="1.0" encoding="UTF-8"?>
      <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
        <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
          <dc:title>山河笔记</dc:title>
          <dc:creator>林深</dc:creator>
        </metadata>
        <manifest>
          <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
          <item id="cover_page" href="Text/cover.xhtml" media-type="application/xhtml+xml"/>
          <item id="copyright" href="Text/copyright.xhtml" media-type="application/xhtml+xml"/>
          <item id="toc_page" href="Text/toc.xhtml" media-type="application/xhtml+xml"/>
          <item id="ch1" href="Text/part0001.xhtml" media-type="application/xhtml+xml"/>
          <item id="ch1_cont" href="Text/part0001_split_001.xhtml" media-type="application/xhtml+xml"/>
          <item id="ch2" href="Text/part0002.xhtml" media-type="application/xhtml+xml"/>
          <item id="img1" href="Images/cover.png" media-type="image/png"/>
        </manifest>
        <spine toc="ncx">
          <itemref idref="cover_page"/>
          <itemref idref="copyright"/>
          <itemref idref="toc_page"/>
          <itemref idref="ch1"/>
          <itemref idref="ch1_cont"/>
          <itemref idref="ch2"/>
        </spine>
      </package>
    """.trimIndent()

    val tocNcx = """
      <?xml version="1.0" encoding="UTF-8"?>
      <ncx:ncx xmlns:ncx="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
        <ncx:navMap>
          <ncx:navPoint id="np0" playOrder="1">
            <ncx:navLabel><ncx:text>目录</ncx:text></ncx:navLabel>
            <ncx:content src="Text/toc.xhtml"/>
          </ncx:navPoint>
          <ncx:navPoint id="np1" playOrder="2">
            <ncx:navLabel><ncx:text>序幕：启程</ncx:text></ncx:navLabel>
            <ncx:content src="Text/part0001.xhtml"/>
          </ncx:navPoint>
          <ncx:navPoint id="np2" playOrder="3">
            <ncx:navLabel><ncx:text><![CDATA[第二回 寒夜听雨]]></ncx:text></ncx:navLabel>
            <ncx:content src="Text/part0002.xhtml"/>
          </ncx:navPoint>
        </ncx:navMap>
      </ncx:ncx>
    """.trimIndent()

    val coverXhtml = """
      <html xmlns="http://www.w3.org/1999/xhtml"><head><title>Cover</title></head>
      <body><div><img src="../Images/cover.png" alt="封面"/></div></body></html>
    """.trimIndent()

    val copyrightXhtml = """
      <html xmlns="http://www.w3.org/1999/xhtml"><head><title>part0000</title></head>
      <body><p>版权所有，侵权必究。ISBN 978-7-0000-0000-1</p></body></html>
    """.trimIndent()

    val tocXhtml = """
      <html xmlns="http://www.w3.org/1999/xhtml"><head><title>目录</title></head>
      <body>
        <h1>目录</h1>
        <ul>
          <li><a href="part0001.xhtml">序幕：启程</a></li>
          <li><a href="part0002.xhtml">第二回 寒夜听雨</a></li>
        </ul>
      </body></html>
    """.trimIndent()

    val ch1Xhtml = """
      <html xmlns="http://www.w3.org/1999/xhtml"><head><title>part0001</title></head>
      <body><h1>序幕：启程</h1><p>清晨的山谷雾气弥漫，远处的钟声刚刚敲响。</p></body></html>
    """.trimIndent()

    val ch1SplitXhtml = """
      <html xmlns="http://www.w3.org/1999/xhtml"><head><title>part0001_split_001</title></head>
      <body><p>这是被 Calibre 自动切分到第二个 HTML 文件的后半段正文，不应该在目录里多出一条假章节。</p></body></html>
    """.trimIndent()

    val ch2Xhtml = """
      <html xmlns="http://www.w3.org/1999/xhtml"><head><title>part0002</title></head>
      <body><h2>第二回 寒夜听雨</h2><p>雨滴打在青瓦之上，发出清脆的回响。</p></body></html>
    """.trimIndent()

    val epubBytes = buildZipBytes(
      mapOf(
        "META-INF/container.xml" to containerXml.toByteArray(),
        "OEBPS/content.opf" to contentOpf.toByteArray(),
        "OEBPS/toc.ncx" to tocNcx.toByteArray(),
        "OEBPS/Text/cover.xhtml" to coverXhtml.toByteArray(),
        "OEBPS/Text/copyright.xhtml" to copyrightXhtml.toByteArray(),
        "OEBPS/Text/toc.xhtml" to tocXhtml.toByteArray(),
        "OEBPS/Text/part0001.xhtml" to ch1Xhtml.toByteArray(),
        "OEBPS/Text/part0001_split_001.xhtml" to ch1SplitXhtml.toByteArray(),
        "OEBPS/Text/part0002.xhtml" to ch2Xhtml.toByteArray(),
        "OEBPS/Images/cover.png" to png
      )
    )

    val imgOut = File(tempDir, "epub_toc_imgs")
    val parsed = EpubParser.parse(ByteArrayInputStream(epubBytes), "山河笔记.epub", imageOutputDir = imgOut)
    val titles = parsed.chapters.map { it.title }

    // 1. No fabricated "第 N 章" anywhere!
    assertFalse("Should NEVER invent bogus '第 N 章' titles: $titles", titles.any { Regex("^第\\s*\\d+\\s*章$").matches(it) })
    // 2. Semantic front-matter labels + CDATA NCX label recognized
    assertTrue("Expected 封面 in $titles", titles.contains("封面"))
    assertTrue("Expected 版权信息 in $titles", titles.contains("版权信息"))
    assertTrue("Expected 目录 in $titles", titles.contains("目录"))
    assertTrue("Expected 序幕：启程 in $titles", titles.contains("序幕：启程"))
    assertTrue("Expected CDATA label 第二回 寒夜听雨 in $titles", titles.contains("第二回 寒夜听雨"))
    // 3. Calibre split continuation merged into 序幕：启程 instead of creating an extra phantom chapter
    assertEquals("Calibre split continuation must merge into previous chapter: $titles", 5, parsed.chapters.size)
    val ch1Idx = titles.indexOf("序幕：启程")
    assertTrue(
      "Merged continuation paragraph must be preserved in 序幕：启程",
      parsed.chapters[ch1Idx].content.contains("Calibre 自动切分")
    )

    // 4. In-book TOC page has resolved [[LINK:<targetIdx>|<label>]] markers pointing to real chapters
    val tocChapter = parsed.chapters[titles.indexOf("目录")]
    val tocBlocks = ChapterContentEngine.parseBlocks(tocChapter.content, indentChars = 0)
    val linkBlocks = tocBlocks.filterIsInstance<ReaderContentBlock.LinkBlock>()
    assertEquals("Expected 2 jumpable TOC links: $tocBlocks", 2, linkBlocks.size)
    assertEquals(ch1Idx, linkBlocks[0].targetChapterIndex)
    assertEquals("序幕：启程", linkBlocks[0].label)
    assertEquals(titles.indexOf("第二回 寒夜听雨"), linkBlocks[1].targetChapterIndex)
    assertEquals("第二回 寒夜听雨", linkBlocks[1].label)
  }

  @Test
  fun `plain-text in-book toc page is auto-promoted into clickable links and tapping jumps to chapter`() {
    val allChapters = listOf(
      ChapterEntity(id = 1, bookId = 1, chapterIndex = 0, title = "目录", content = "目录\n第一章 初见\n第二章 远行", characterCount = 15),
      ChapterEntity(id = 2, bookId = 1, chapterIndex = 1, title = "第一章 初见", content = "这是第一章内容", characterCount = 7),
      ChapterEntity(id = 3, bookId = 1, chapterIndex = 2, title = "第二章 远行", content = "这是第二章内容", characterCount = 7)
    )

    val enrichedContent = enrichPlainTextTocLinks(
      rawContent = allChapters[0].content,
      currentChapterTitle = allChapters[0].title,
      currentChapterIndex = allChapters[0].chapterIndex,
      allChapters = allChapters.map { it.toSummary() }
    )
    val enrichedBlocks = ChapterContentEngine.parseBlocks(enrichedContent, indentChars = 0)
    val links = enrichedBlocks.filterIsInstance<ReaderContentBlock.LinkBlock>()
    assertEquals("Should auto-promote 2 plain-text TOC entries: $enrichedBlocks", 2, links.size)
    assertEquals(1, links[0].targetChapterIndex)
    assertEquals(2, links[1].targetChapterIndex)

    // Verify tapping the rendered link inside PagedReaderView fires onJumpToChapter(2)
    var jumpedTo = -1
    val styledBlocks = enrichedBlocks.map { block ->
      when (block) {
        is ReaderContentBlock.LinkBlock -> StyledReaderBlock.Link(
          targetChapterIndex = block.targetChapterIndex,
          label = block.label,
          startOffset = block.startOffset,
          endOffset = block.endOffset
        )
        is ReaderContentBlock.TextBlock -> StyledReaderBlock.Text(
          content = AnnotatedString(block.text),
          startOffset = block.startOffset,
          endOffset = block.endOffset
        )
        is ReaderContentBlock.ImageBlock -> StyledReaderBlock.Image(
          imagePath = block.imagePath,
          altText = block.altText,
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
      ReaderLifeTheme {
        PagedReaderView(
          chapterIndex = 0,
          totalChapters = 3,
          chapterTitle = "目录",
          renderedContent = AnnotatedString(""),
          settings = ReaderSettings(),
          customWatermarkBitmap = null,
          initialCharOffset = 0,
          restoreRequest = null,
          pageTurnEvents = MutableSharedFlow<PageTurnEvent>(),
          onToggleControls = {},
          onRequestPrevChapterEnd = {},
          onRequestNextChapter = {},
          onRestoreConsumed = {},
          onProgressChanged = { _, _, _, _ -> },
          styledBlocks = styledBlocks,
          onJumpToChapter = { target -> jumpedTo = target }
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("in_book_toc_link_2").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertEquals(2, jumpedTo)
  }

  @Test
  fun `epub parser auto-detects comic epubs and extracts all comic pages`() {
    val img1 = createPngBytes(40, 60, Color.RED)
    val img2 = createPngBytes(40, 60, Color.GREEN)
    val img3 = createPngBytes(40, 60, Color.BLUE)

    val containerXml = """
      <?xml version="1.0"?>
      <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
        <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
      </container>
    """.trimIndent()

    val contentOpf = """
      <?xml version="1.0" encoding="UTF-8"?>
      <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
        <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
          <dc:title>星际少年漫画</dc:title>
          <dc:creator>漫画家A</dc:creator>
          <meta property="rendition:layout">pre-paginated</meta>
        </metadata>
        <manifest>
          <item id="p1" href="p1.xhtml" media-type="application/xhtml+xml"/>
          <item id="p2" href="p2.xhtml" media-type="application/xhtml+xml"/>
          <item id="p3" href="p3.xhtml" media-type="application/xhtml+xml"/>
          <item id="i1" href="images/001.png" media-type="image/png"/>
          <item id="i2" href="images/002.png" media-type="image/png"/>
          <item id="i3" href="images/003.png" media-type="image/png"/>
        </manifest>
        <spine>
          <itemref idref="p1"/>
          <itemref idref="p2"/>
          <itemref idref="p3"/>
        </spine>
      </package>
    """.trimIndent()

    val epubBytes = buildZipBytes(
      mapOf(
        "META-INF/container.xml" to containerXml.toByteArray(),
        "OEBPS/content.opf" to contentOpf.toByteArray(),
        "OEBPS/p1.xhtml" to "<html><body><img src='images/001.png'/></body></html>".toByteArray(),
        "OEBPS/p2.xhtml" to "<html><body><img src='images/002.png'/></body></html>".toByteArray(),
        "OEBPS/p3.xhtml" to "<html><body><img src='images/003.png'/></body></html>".toByteArray(),
        "OEBPS/images/001.png" to img1,
        "OEBPS/images/002.png" to img2,
        "OEBPS/images/003.png" to img3
      )
    )

    val imgOut = File(tempDir, "comic_epub_imgs")
    val parsed = EpubParser.parse(ByteArrayInputStream(epubBytes), "星际少年漫画.epub", imageOutputDir = imgOut)

    assertEquals("EPUB_COMIC", parsed.format)
    assertEquals("漫画", parsed.category)
    assertTrue(isComicBookFormat(parsed.format))
    assertEquals(3, parsed.chapters.size)
    assertNotNull("Comic EPUB should fall back cover to first comic image", parsed.coverImageData)

    val chapterEntities = parsed.chapters.mapIndexed { idx, ch ->
      ChapterEntity(id = idx.toLong() + 1, bookId = 1, chapterIndex = idx, title = ch.title, content = ch.content, characterCount = 0)
    }
    val comicPages = extractComicPages(chapterEntities)
    assertEquals(3, comicPages.size)
    assertTrue(comicPages.all { it.source is ComicPageSource.ImageFile })
  }

  @Test
  fun `comic reader view renders pages and switches between webtoon ltr and rtl modes`() {
    val imgFile = File(tempDir, "page_1.png").apply { writeBytes(createPngBytes(120, 180, Color.DKGRAY)) }
    val comicBook = BookEntity(
      id = 42L,
      title = "测试漫画",
      author = "画师",
      format = "EPUB_COMIC",
      coverColorHex = "#1E293B",
      coverPattern = "MINIMAL",
      category = "漫画"
    )
    val chapters = listOf(
      ChapterEntity(
        id = 1L,
        bookId = 42L,
        chapterIndex = 0,
        title = "第 1 页",
        content = ChapterContentEngine.buildImageMarker(imgFile.absolutePath, "第 1 页"),
        characterCount = 0
      ),
      ChapterEntity(
        id = 2L,
        bookId = 42L,
        chapterIndex = 1,
        title = "第 2 页",
        content = ChapterContentEngine.buildImageMarker(imgFile.absolutePath, "第 2 页"),
        characterCount = 0
      )
    )

    var selectedMode = ComicReadingMode.WEBTOON
    var darkBg = true
    var tocOpened = false

    composeTestRule.setContent {
      ReaderLifeTheme {
        ComicReaderView(
          book = comicBook,
          chapters = chapters,
          settings = ReaderSettings(comicReadingMode = selectedMode, comicDarkBackground = darkBg),
          isCurrentBookmarked = false,
          restoreRequest = null,
          pageTurnEvents = MutableSharedFlow<PageTurnEvent>(),
          onBack = {},
          onOpenToc = { tocOpened = true },
          onToggleBookmark = { _, _ -> },
          onToggleFavorite = {},
          onUpdateComicMode = { selectedMode = it },
          onToggleComicDarkBg = { darkBg = it },
          onRestoreConsumed = {},
          onPageChanged = { _, _, _ -> }
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("comic_reader_container").assertIsDisplayed()
    composeTestRule.onNodeWithTag("comic_webtoon_list").assertIsDisplayed()
    // Tap center of comic viewport to reveal floating HUD controls (wait past double-tap timeout)
    composeTestRule.onNodeWithTag("comic_webtoon_list").performClick()
    composeTestRule.mainClock.advanceTimeBy(500L)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("comic_mode_tab_2").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertEquals(ComicReadingMode.PAGE_RTL, selectedMode)

    composeTestRule.onNodeWithTag("comic_bg_toggle_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertFalse(darkBg)

    composeTestRule.onNodeWithTag("comic_toc_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertTrue(tocOpened)
  }

  @Test
  fun `backup manager preserves pdf comic files and comic reading preferences across replace-all restore`() = runBlocking {
    val dao = database.bookDao()
    val pdfDir = File(context.filesDir, "pdf_books").apply { mkdirs() }
    val pdfFile = File(pdfDir, "demo_comic.pdf")
    val fakePdfPayload = "%PDF-1.4\n%ReaderLifeTestComicPayload\n%%EOF".toByteArray()
    pdfFile.writeBytes(fakePdfPayload)

    val bookId = dao.insertBook(
      BookEntity(
        title = "机械城",
        author = "PDF 漫画",
        format = "PDF_COMIC",
        coverColorHex = "#1E293B",
        coverPattern = "MINIMAL",
        totalCharacters = 0,
        currentChapterIndex = 1,
        currentScrollOffset = 0,
        category = "漫画"
      )
    )
    dao.insertChapters(
      listOf(
        ChapterEntity(
          bookId = bookId,
          chapterIndex = 0,
          title = "第 1 页",
          content = ChapterContentEngine.buildPdfPageMarker(pdfFile.absolutePath, 0),
          characterCount = 0
        ),
        ChapterEntity(
          bookId = bookId,
          chapterIndex = 1,
          title = "第 2 页",
          content = ChapterContentEngine.buildPdfPageMarker(pdfFile.absolutePath, 1),
          characterCount = 0
        )
      )
    )

    val originalSettings = ReaderSettings(
      comicReadingMode = ComicReadingMode.PAGE_RTL,
      comicDarkBackground = false
    )
    val backupBytesOut = ByteArrayOutputStream()
    val exportResult = BackupManager.exportFullBackup(
      context = context,
      database = database,
      settings = originalSettings,
      profile = UserProfile(),
      outputStream = backupBytesOut
    )
    assertEquals(1, exportResult.pdfBookCount)

    val backupBytes = backupBytesOut.toByteArray()
    val preview = BackupManager.inspectBackup(ByteArrayInputStream(backupBytes))
    assertEquals(1, preview.pdfBookCount)

    // Wipe local PDF file & DB to simulate reinstall / device switch
    pdfFile.delete()
    assertFalse(pdfFile.exists())
    dao.deleteAllChapters()
    dao.deleteAllBooks()

    val restoreResult = BackupManager.restoreFullBackup(
      context = context,
      database = database,
      prefsManager = prefsManager,
      inputStream = ByteArrayInputStream(backupBytes),
      mode = RestoreMode.REPLACE_ALL
    )

    assertEquals(1, restoreResult.restoredBooks)
    assertEquals(1, restoreResult.restoredPdfBooks)
    assertEquals(ComicReadingMode.PAGE_RTL, restoreResult.updatedSettings.comicReadingMode)
    assertFalse(restoreResult.updatedSettings.comicDarkBackground)

    val restoredBooks = dao.getAllBooksOnce()
    assertEquals(1, restoredBooks.size)
    assertEquals("PDF_COMIC", restoredBooks[0].format)
    val restoredChapters = dao.getChaptersForBookOnce(restoredBooks[0].id)
    assertEquals(2, restoredChapters.size)
    val extractedPdfPages = ChapterContentEngine.extractPdfPages(restoredChapters[1].content)
    assertEquals(1, extractedPdfPages.size)
    assertEquals(1, extractedPdfPages[0].second)
    val restoredPdfFile = File(extractedPdfPages[0].first)
    assertTrue("Restored PDF file must exist on disk", restoredPdfFile.exists())
    assertArrayEquals(fakePdfPayload, restoredPdfFile.readBytes())
  }

  private fun createFakePdfFile(file: File, pageCount: Int) {
    file.writeText("%PDF-1.4\n%pages=$pageCount\n%%EOF")
  }

  private fun installFakePdfSessionFactory(closedSessions: MutableList<String>): Unit {
    PdfPageBitmapCache.sessionFactory = { file ->
      val text = file.readText()
      val pages = Regex("%pages=(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 1
      object : PdfRendererSession {
        @Volatile
        private var closed = false
        override val pageCount: Int = pages

        override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap? {
          check(!closed) { "Attempted to render from a closed PdfRendererSession" }
          if (pageIndex !in 0 until pageCount) return null
          return Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888)
        }

        override fun close() {
          if (!closed) {
            closed = true
            closedSessions.add(file.name)
          }
        }
      }
    }
  }

  @Test
  fun `pdf page bitmap cache reuses pooled PdfRenderer across pages and cleans up on evict and clearAll`() {
    val pdfDir = File(tempDir, "pdf_pool_test").apply { mkdirs() }
    val pdfA = File(pdfDir, "book_a.pdf")
    createFakePdfFile(pdfA, pageCount = 6)

    val closedSessions = mutableListOf<String>()
    PdfPageBitmapCache.clearAll()
    PdfPageBitmapCache.configureAllowedRoot(pdfDir)
    PdfPageBitmapCache.resetPoolStatsForTest()
    installFakePdfSessionFactory(closedSessions)
    try {
      // Render 4 distinct pages from the same PDF: should open PdfRenderer exactly once!
      for (pageIdx in 0 until 4) {
        val rendered = PdfPageBitmapCache.renderPage(pdfA.absolutePath, pageIndex = pageIdx, targetWidthPx = 320, allowedRoot = pdfDir)
        assertNotNull("Page $pageIdx should render cleanly", rendered)
      }
      assertEquals("Multiple pages from one PDF must reuse a single open PdfRenderer", 1, PdfPageBitmapCache.totalRendererOpenCount())
      assertEquals(1, PdfPageBitmapCache.pooledRendererCount())
      assertEquals(0, PdfPageBitmapCache.totalRendererCloseCount())

      // evictFile must close and remove the pooled handle
      PdfPageBitmapCache.evictFile(pdfA.absolutePath)
      assertEquals(0, PdfPageBitmapCache.pooledRendererCount())
      assertEquals(1, PdfPageBitmapCache.totalRendererCloseCount())
      assertEquals(listOf("book_a.pdf"), closedSessions)

      // Opening 4 distinct PDFs must evict the least-recently-used handle to respect pool capacity (<= 3)
      val pdfs = (1..4).map { idx ->
        File(pdfDir, "lru_$idx.pdf").also { createFakePdfFile(it, pageCount = 2) }
      }
      PdfPageBitmapCache.resetPoolStatsForTest()
      pdfs.forEach { file ->
        assertNotNull(PdfPageBitmapCache.renderPage(file.absolutePath, pageIndex = 0, targetWidthPx = 320, allowedRoot = pdfDir))
      }
      assertEquals(4, PdfPageBitmapCache.totalRendererOpenCount())
      assertTrue("Pooled renderers must stay bounded at <= 3", PdfPageBitmapCache.pooledRendererCount() <= 3)
      assertEquals(1, PdfPageBitmapCache.totalRendererCloseCount())

      // clearAll must close all remaining pooled handles
      PdfPageBitmapCache.clearAll()
      assertEquals(0, PdfPageBitmapCache.pooledRendererCount())
      assertEquals(PdfPageBitmapCache.totalRendererOpenCount(), PdfPageBitmapCache.totalRendererCloseCount())
    } finally {
      PdfPageBitmapCache.clearAll()
      PdfPageBitmapCache.resetSessionFactoryForTest()
      PdfPageBitmapCache.configureAllowedRoot(null)
    }
  }

  @Test
  fun `pdf page bitmap cache invalidates pooled renderer when file is replaced or deleted`() {
    val pdfDir = File(tempDir, "pdf_invalidation_test").apply { mkdirs() }
    val pdfFile = File(pdfDir, "mutable.pdf")
    createFakePdfFile(pdfFile, pageCount = 2)

    val closedSessions = mutableListOf<String>()
    PdfPageBitmapCache.clearAll()
    PdfPageBitmapCache.configureAllowedRoot(pdfDir)
    PdfPageBitmapCache.resetPoolStatsForTest()
    installFakePdfSessionFactory(closedSessions)
    try {
      assertNotNull(PdfPageBitmapCache.renderPage(pdfFile.absolutePath, pageIndex = 0, targetWidthPx = 320, allowedRoot = pdfDir))
      assertEquals(1, PdfPageBitmapCache.totalRendererOpenCount())
      assertEquals(1, PdfPageBitmapCache.pooledRendererCount())

      // Replace file with a different page count/size and modified timestamp
      createFakePdfFile(pdfFile, pageCount = 12)
      pdfFile.setLastModified(pdfFile.lastModified() + 5_000L)

      assertNotNull(PdfPageBitmapCache.renderPage(pdfFile.absolutePath, pageIndex = 3, targetWidthPx = 320, allowedRoot = pdfDir))
      assertEquals("Replacing file metadata must reopen a fresh PdfRenderer", 2, PdfPageBitmapCache.totalRendererOpenCount())
      assertEquals("Stale handle must be closed on replacement", 1, PdfPageBitmapCache.totalRendererCloseCount())
      assertEquals(1, PdfPageBitmapCache.pooledRendererCount())

      // Delete file -> rendering must return null and close/evict the pooled handle
      assertTrue(pdfFile.delete())
      val deletedRender = PdfPageBitmapCache.renderPage(pdfFile.absolutePath, pageIndex = 1, targetWidthPx = 320, allowedRoot = pdfDir)
      assertEquals(null, deletedRender)
      assertEquals(0, PdfPageBitmapCache.pooledRendererCount())
      assertEquals(2, PdfPageBitmapCache.totalRendererCloseCount())
    } finally {
      PdfPageBitmapCache.clearAll()
      PdfPageBitmapCache.resetSessionFactoryForTest()
      PdfPageBitmapCache.configureAllowedRoot(null)
    }
  }
}
