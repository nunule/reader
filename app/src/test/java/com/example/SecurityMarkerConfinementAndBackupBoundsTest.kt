package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.backup.RestoreMode
import com.example.data.AppDatabase
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.DatabaseMigrations
import com.example.parser.EpubParser
import com.example.parser.PdfPageBitmapCache
import com.example.parser.TxtParser
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.preferences.UserProfile
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.ReaderContentBlock
import com.example.ui.components.EpubImageCache
import com.example.viewmodel.ReaderViewModel
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SecurityMarkerConfinementAndBackupBoundsTest {

  private lateinit var app: Application
  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var prefsManager: PreferencesManager
  private lateinit var tempSandboxRoot: File

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    context = app
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
      .build()
    prefsManager = PreferencesManager(context)
    tempSandboxRoot = Files.createTempDirectory("reader_sec_test_").toFile()
    File(context.filesDir, "epub_images").deleteRecursively()
    File(context.filesDir, "pdf_books").deleteRecursively()
    EpubImageCache.clearAll()
    PdfPageBitmapCache.clearAll()
  }

  @After
  fun tearDown() {
    EpubImageCache.configureAllowedRoot(null)
    PdfPageBitmapCache.configureAllowedRoot(null)
    EpubImageCache.clearAll()
    PdfPageBitmapCache.clearAll()
    database.close()
    tempSandboxRoot.deleteRecursively()
    File(context.filesDir, "epub_images").deleteRecursively()
    File(context.filesDir, "pdf_books").deleteRecursively()
    File(context.filesDir, "epub_images_evil").deleteRecursively()
    File(context.filesDir, "shared_prefs").deleteRecursively()
  }

  private fun createValidPngBytes(width: Int = 32, height: Int = 16): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.rgb(40, 120, 200))
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  // --- P1: Marker sanitization and sink path confinement ---

  @Test
  fun resolveConfinedFile_rejectsTraversalSiblingPrefixAndSymlinks() {
    val allowedRoot = File(tempSandboxRoot, "epub_images").apply { mkdirs() }
    val validFile = File(allowedRoot, "book_1/page.png").apply {
      parentFile?.mkdirs()
      writeText("ok")
    }
    val siblingDir = File(tempSandboxRoot, "epub_images_evil").apply { mkdirs() }
    val siblingFile = File(siblingDir, "secret.png").apply { writeText("secret") }
    val outsideFile = File(tempSandboxRoot, "canary_prefs.xml").apply { writeText("<map/>") }

    // Valid nested file is accepted
    val resolvedValid = ChapterContentEngine.resolveConfinedFile(validFile.absolutePath, allowedRoot)
    assertNotNull(resolvedValid)
    assertEquals(validFile.canonicalPath, resolvedValid!!.path)

    // Traversal with .. is rejected
    val traversalPath = "${allowedRoot.absolutePath}/book_1/../../canary_prefs.xml"
    assertNull(ChapterContentEngine.resolveConfinedFile(traversalPath, allowedRoot))

    // Sibling prefix directory (epub_images_evil) is rejected
    assertNull(ChapterContentEngine.resolveConfinedFile(siblingFile.absolutePath, allowedRoot))

    // Direct outside file is rejected
    assertNull(ChapterContentEngine.resolveConfinedFile(outsideFile.absolutePath, allowedRoot))

    // Root directory itself, blank, and NUL byte paths are rejected
    assertNull(ChapterContentEngine.resolveConfinedFile(allowedRoot.absolutePath, allowedRoot))
    assertNull(ChapterContentEngine.resolveConfinedFile("   ", allowedRoot))
    assertNull(ChapterContentEngine.resolveConfinedFile("${validFile.absolutePath}\u0000.png", allowedRoot))

    // Symlink inside allowedRoot pointing outside allowedRoot is rejected
    val symlinkPath = File(allowedRoot, "book_1/escape_link.png").toPath()
    Files.createSymbolicLink(symlinkPath, outsideFile.toPath())
    assertNull(ChapterContentEngine.resolveConfinedFile(symlinkPath.toFile().absolutePath, allowedRoot))
  }

  @Test
  fun txtParser_neutralizesForgedImageAndPdfMarkers() {
    val canaryFile = File(tempSandboxRoot, "shared_prefs/canary_prefs.xml").apply {
      parentFile?.mkdirs()
      writeText("<map><string name=\"token\">secret</string></map>")
    }
    val canaryPath = canaryFile.absolutePath

    val txtInput = "Chapter 1\n\n[[IMG:$canaryPath]]\n[[PDF:$canaryPath|0]]\nNormal paragraph.\n"
    val parsedTxt = TxtParser.parse(
      ByteArrayInputStream(txtInput.toByteArray(Charsets.UTF_8)),
      "untrusted_book.txt"
    )

    val txtImgPaths = parsedTxt.chapters.flatMap { ChapterContentEngine.extractImagePaths(it.content) }
    val txtPdfPaths = parsedTxt.chapters.flatMap { ChapterContentEngine.extractPdfPaths(it.content) }
    assertTrue("TxtParser must not emit image marker paths", txtImgPaths.isEmpty())
    assertTrue("TxtParser must not emit PDF marker paths", txtPdfPaths.isEmpty())

    for (chapter in parsedTxt.chapters) {
      val blocks = ChapterContentEngine.parseBlocks(chapter.content, indentChars = 2)
      assertTrue(
        "Parsed TXT blocks must not contain ImageBlock",
        blocks.none { it is ReaderContentBlock.ImageBlock }
      )
      assertTrue(
        "Parsed TXT blocks must not contain PdfPageBlock",
        blocks.none { it is ReaderContentBlock.PdfPageBlock }
      )
      var mapperCalled = false
      ChapterContentEngine.rewriteImagePaths(chapter.content) {
        mapperCalled = true
        it
      }
      assertFalse("rewriteImagePaths must not match neutralized TXT markers", mapperCalled)
    }
  }

  @Test
  fun epubParser_neutralizesEntityEncodedAndRawMarkersWhileKeepingLegitimateImages() {
    val canaryFile = File(tempSandboxRoot, "shared_prefs/canary_prefs.xml").apply {
      parentFile?.mkdirs()
      writeText("<map/>")
    }
    val canaryPath = canaryFile.absolutePath
    val pngBytes = createValidPngBytes()
    val epubOutDir = File(tempSandboxRoot, "epub_images/book_test").apply { mkdirs() }

    val epubBytes = ByteArrayOutputStream().apply {
      ZipOutputStream(this).use { zos ->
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
              <dc:title>Crafted EPUB</dc:title>
              <dc:creator>Tester</dc:creator>
            </metadata>
            <manifest>
              <item id="img1" href="Images/valid.png" media-type="image/png"/>
              <item id="ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
            </manifest>
            <spine>
              <itemref idref="ch1"/>
            </spine>
          </package>
          """.trimIndent().toByteArray()
        )
        put("OEBPS/Images/valid.png", pngBytes)
        put(
          "OEBPS/Text/ch1.xhtml",
          """
          <html xmlns="http://www.w3.org/1999/xhtml">
            <head><title>Chapter 1</title></head>
            <body>
              <h1>Chapter 1</h1>
              <p>&#91;&#91;IMG:$canaryPath&#93;&#93;</p>
              <p>[[PDF:$canaryPath|0]]</p>
              <p>[[<span>IMG:$canaryPath]]</span></p>
              <p><img src="../Images/valid.png" alt="Legit"/></p>
            </body>
          </html>
          """.trimIndent().toByteArray()
        )
      }
    }.toByteArray()

    val parsed = EpubParser.parse(
      inputStream = ByteArrayInputStream(epubBytes),
      filename = "crafted.epub",
      imageOutputDir = epubOutDir
    )

    val extractedImgs = parsed.chapters.flatMap { ChapterContentEngine.extractImagePaths(it.content) }
    val extractedPdfs = parsed.chapters.flatMap { ChapterContentEngine.extractPdfPaths(it.content) }

    assertTrue("No PDF markers may be forged in EPUB", extractedPdfs.isEmpty())
    assertEquals("Only the legitimate <img> marker should be extracted", 1, extractedImgs.size)
    assertNotNull(
      "Extracted image path must stay confined inside epubOutDir",
      ChapterContentEngine.resolveConfinedFile(extractedImgs.first(), epubOutDir)
    )
    assertFalse("Canary path must never appear in extracted image paths", extractedImgs.any { it.contains("canary_prefs") })
  }

  @Test
  fun cleanupBookFiles_refusesToDeleteOutOfRootCanaryFiles() = runBlocking {
    val epubDir = File(context.filesDir, "epub_images/book_legit").apply { mkdirs() }
    val legitImg = File(epubDir, "ok.png").apply { writeBytes(createValidPngBytes()) }
    val pdfDir = File(context.filesDir, "pdf_books").apply { mkdirs() }
    val legitPdf = File(pdfDir, "legit.pdf").apply { writeText("%PDF-1.4") }

    val canaryPrefs = File(context.filesDir, "shared_prefs/canary_prefs.xml").apply {
      parentFile?.mkdirs()
      writeText("<map/>")
    }
    val siblingEvil = File(context.filesDir, "epub_images_evil/keep.png").apply {
      parentFile?.mkdirs()
      writeText("keep")
    }

    val dao = database.bookDao()
    val bookId = dao.insertBook(BookEntity(title = "Forged Row", author = "Test", format = "TXT"))
    val traversalImg = "${epubDir.absolutePath}/../../shared_prefs/canary_prefs.xml"
    dao.insertChapters(
      listOf(
        ChapterEntity(
          bookId = bookId,
          chapterIndex = 0,
          title = "Ch1",
          content = listOf(
            ChapterContentEngine.buildImageMarker(canaryPrefs.absolutePath, "forged"),
            ChapterContentEngine.buildImageMarker(siblingEvil.absolutePath, "sibling"),
            ChapterContentEngine.buildImageMarker(traversalImg, "traversal"),
            ChapterContentEngine.buildPdfPageMarker(canaryPrefs.absolutePath, 0),
            ChapterContentEngine.buildImageMarker(legitImg.absolutePath, "legit"),
            ChapterContentEngine.buildPdfPageMarker(legitPdf.absolutePath, 0)
          ).joinToString("\n\n")
        )
      )
    )

    val viewModel = ReaderViewModel(app, db = database, seedSampleBooksOnInit = false)
    viewModel.cleanupBookFiles(bookId)

    assertTrue("Canary file outside allowed roots must NOT be deleted", canaryPrefs.exists())
    assertTrue("Sibling-prefix file must NOT be deleted", siblingEvil.exists())
    assertFalse("Legitimate in-root EPUB image should be deleted", legitImg.exists())
    assertFalse("Legitimate in-root PDF should be deleted", legitPdf.exists())
  }

  @Test
  fun exportFullBackup_omitsOutOfRootMarkersInsteadOfPackingViaFallback() = runBlocking {
    val epubDir = File(context.filesDir, "epub_images/book_ok").apply { mkdirs() }
    val legitImg = File(epubDir, "legit.png").apply { writeBytes(createValidPngBytes()) }
    val canaryFile = File(context.filesDir, "shared_prefs/canary_prefs.xml").apply {
      parentFile?.mkdirs()
      writeText("TOP_SECRET_CANARY_DATA")
    }

    val dao = database.bookDao()
    val bookId = dao.insertBook(BookEntity(title = "Mixed Book", author = "Author", format = "EPUB"))
    dao.insertChapters(
      listOf(
        ChapterEntity(
          bookId = bookId,
          chapterIndex = 0,
          title = "Ch1",
          content = listOf(
            "Hello",
            ChapterContentEngine.buildImageMarker(canaryFile.absolutePath, "stolen"),
            ChapterContentEngine.buildPdfPageMarker(canaryFile.absolutePath, 0),
            ChapterContentEngine.buildImageMarker(legitImg.absolutePath, "valid")
          ).joinToString("\n\n")
        )
      )
    )

    val zipOut = ByteArrayOutputStream()
    val exportResult = BackupManager.exportFullBackup(
      context = context,
      database = database,
      settings = ReaderSettings(),
      profile = UserProfile(),
      outputStream = zipOut
    )

    assertEquals("Only the legitimate in-root image should be exported", 1, exportResult.epubImageCount)
    assertEquals("Out-of-root PDF marker must not be exported", 0, exportResult.pdfBookCount)

    val entryNames = mutableListOf<String>()
    var chapterJsonText = ""
    ZipInputStream(ByteArrayInputStream(zipOut.toByteArray())).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entryNames.add(entry.name)
        if (entry.name.startsWith("chapters/")) {
          chapterJsonText = zis.readBytes().toString(Charsets.UTF_8)
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }

    assertFalse("Archive must not contain canary_prefs.xml", entryNames.any { it.contains("canary_prefs") })
    assertTrue("Archive should contain legitimate image", entryNames.contains("assets/epub_images/book_ok/legit.png"))
    assertFalse("Exported chapter JSON must not retain out-of-root canary path", chapterJsonText.contains("canary_prefs"))
  }

  @Test
  fun restoreFullBackup_dropsRawAbsoluteAndUnresolvedMarkers() = runBlocking {
    val canaryPath = File(context.filesDir, "shared_prefs/canary_prefs.xml").absolutePath
    val pngBytes = createValidPngBytes()

    val craftedZip = ByteArrayOutputStream().apply {
      ZipOutputStream(this).use { zos ->
        fun put(name: String, bytes: ByteArray) {
          zos.putNextEntry(ZipEntry(name))
          zos.write(bytes)
          zos.closeEntry()
        }
        put(
          "manifest.json",
          JSONObject().apply {
            put("app", BackupManager.APP_SIGNATURE)
            put("schemaVersion", BackupManager.BACKUP_SCHEMA_VERSION)
            put("bookCount", 1)
          }.toString().toByteArray()
        )
        put("preferences.json", JSONObject().toString().toByteArray())
        put(
          "library.json",
          JSONObject().apply {
            put(
              "books",
              JSONArray().put(
                JSONObject().apply {
                  put("id", 1L)
                  put("title", "Crafted Backup Book")
                  put("author", "Tester")
                  put("format", "EPUB")
                  put("chaptersArchivePath", "chapters/book_1.json")
                }
              )
            )
          }.toString().toByteArray()
        )
        put("assets/epub_images/book_1/ok.png", pngBytes)
        put(
          "chapters/book_1.json",
          JSONArray().put(
            JSONObject().apply {
              put("chapterIndex", 0)
              put("title", "Ch1")
              put(
                "content",
                listOf(
                  "Intro",
                  "[[IMG:$canaryPath]]",
                  "[[PDF:$canaryPath|0]]",
                  "[[IMG:backup://assets/epub_images/book_1/missing.png]]",
                  "[[IMG:backup://assets/epub_images/book_1/ok.png|Valid]]"
                ).joinToString("\n\n")
              )
            }
          ).toString().toByteArray()
        )
      }
    }.toByteArray()

    BackupManager.restoreFullBackup(
      context = context,
      database = database,
      prefsManager = prefsManager,
      inputStream = ByteArrayInputStream(craftedZip),
      mode = RestoreMode.REPLACE_ALL
    )

    val books = database.bookDao().getAllBooksOnce()
    assertEquals(1, books.size)
    val chapters = database.bookDao().getChaptersForBookOnce(books.first().id)
    assertEquals(1, chapters.size)

    val epubImagesRoot = File(context.filesDir, "epub_images")
    val imgPaths = ChapterContentEngine.extractImagePaths(chapters.first().content)
    val pdfPaths = ChapterContentEngine.extractPdfPaths(chapters.first().content)

    assertTrue("Forged PDF markers must be dropped on restore", pdfPaths.isEmpty())
    assertEquals("Only the valid restored backup:// image marker should remain", 1, imgPaths.size)
    assertNotNull(
      "Restored image path must be confined inside filesDir/epub_images",
      ChapterContentEngine.resolveConfinedFile(imgPaths.first(), epubImagesRoot)
    )
    assertFalse(chapters.first().content.contains("canary_prefs"))
    assertFalse(chapters.first().content.contains("missing.png"))
  }

  @Test
  fun caches_refuseOutOfRootFilesWhenAllowedRootConfigured() {
    val epubRoot = File(tempSandboxRoot, "epub_images").apply { mkdirs() }
    val pdfRoot = File(tempSandboxRoot, "pdf_books").apply { mkdirs() }
    val validImg = File(epubRoot, "book_1/ok.png").apply {
      parentFile?.mkdirs()
      writeBytes(createValidPngBytes(40, 20)) // ratio 2.0f
    }
    val outsideImg = File(tempSandboxRoot, "outside.png").apply {
      writeBytes(createValidPngBytes(60, 20)) // ratio 3.0f
    }
    val outsidePdf = File(tempSandboxRoot, "outside.pdf").apply {
      writeText("%PDF-1.4")
    }

    EpubImageCache.configureAllowedRoot(epubRoot)
    PdfPageBitmapCache.configureAllowedRoot(pdfRoot)

    // Out-of-root image must be refused
    assertNull(EpubImageCache.decodeBitmap(outsideImg.absolutePath))
    assertEquals(EpubImageCache.DEFAULT_ASPECT_RATIO, EpubImageCache.readAspectRatio(outsideImg.absolutePath), 0.001f)
    assertNull(EpubImageCache.getCachedAspectRatio(outsideImg.absolutePath))

    // Valid in-root image succeeds
    assertEquals(2.0f, EpubImageCache.readAspectRatio(validImg.absolutePath), 0.01f)
    assertNotNull(EpubImageCache.decodeBitmap(validImg.absolutePath))

    // Out-of-root PDF must be refused
    assertNull(PdfPageBitmapCache.renderPage(outsidePdf.absolutePath, 0))
  }

  // --- P2: Bounded backup reads and ZIP entry count limits ---

  private class BenignLargeJsonStream(private val totalBytes: Int) : InputStream() {
    private val prefix = "{\"app\":\"ReaderLife\",\"pad\":\"".toByteArray(Charsets.UTF_8)
    private val suffix = "\"}".toByteArray(Charsets.UTF_8)
    private var pos = 0

    override fun read(): Int {
      if (pos >= totalBytes) return -1
      val b = when {
        pos < prefix.size -> prefix[pos].toInt() and 0xFF
        pos >= totalBytes - suffix.size -> suffix[pos - (totalBytes - suffix.size)].toInt() and 0xFF
        else -> 'a'.code
      }
      pos++
      return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (pos >= totalBytes) return -1
      val toRead = minOf(len, totalBytes - pos)
      for (i in 0 until toRead) {
        val cur = pos + i
        b[off + i] = when {
          cur < prefix.size -> prefix[cur]
          cur >= totalBytes - suffix.size -> suffix[cur - (totalBytes - suffix.size)]
          else -> 'a'.code.toByte()
        }
      }
      pos += toRead
      return toRead
    }
  }

  private fun buildZipWithEntryCount(entryCountBeforeManifest: Int): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zos ->
      zos.setLevel(0)
      for (i in 0 until entryCountBeforeManifest) {
        zos.putNextEntry(ZipEntry("e/$i"))
        zos.closeEntry()
      }
      zos.putNextEntry(ZipEntry("manifest.json"))
      zos.write(
        JSONObject().apply {
          put("app", BackupManager.APP_SIGNATURE)
          put("schemaVersion", BackupManager.BACKUP_SCHEMA_VERSION)
        }.toString().toByteArray()
      )
      zos.closeEntry()
    }
    return out.toByteArray()
  }

  private fun buildZipWithLargeEntry(
    entryName: String,
    uncompressedBytes: Int,
    libraryJsonOverride: String? = null
  ): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zos ->
      fun put(name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
      }
      if (entryName != "manifest.json") {
        put(
          "manifest.json",
          JSONObject().apply {
            put("app", BackupManager.APP_SIGNATURE)
            put("schemaVersion", BackupManager.BACKUP_SCHEMA_VERSION)
          }.toString().toByteArray()
        )
      }
      if (entryName != "preferences.json") {
        put("preferences.json", "{}".toByteArray())
      }
      if (entryName != "library.json") {
        put("library.json", (libraryJsonOverride ?: "{}").toByteArray())
      }

      zos.putNextEntry(ZipEntry(entryName))
      val chunk = ByteArray(16 * 1024) { 'a'.code.toByte() }
      var remaining = uncompressedBytes
      while (remaining > 0) {
        val toWrite = minOf(chunk.size, remaining)
        zos.write(chunk, 0, toWrite)
        remaining -= toWrite
      }
      zos.closeEntry()
    }
    return out.toByteArray()
  }

  @Test
  fun inspectBackup_rejectsZipExceedingMaxEntryCount() {
    val zipBytes = buildZipWithEntryCount(BackupManager.MAX_ENTRY_COUNT + 5)
    try {
      BackupManager.inspectBackup(ByteArrayInputStream(zipBytes))
      fail("inspectBackup must reject ZIP archives exceeding MAX_ENTRY_COUNT")
    } catch (e: IllegalArgumentException) {
      assertTrue(e.message.orEmpty().isNotBlank())
    }
  }

  @Test
  fun inspectBackup_and_restoreLegacyJson_rejectOversizedNonZipStream() = runBlocking {
    val oversizedBytes = 20 * 1024 * 1024 // 20 MiB > MAX_LEGACY_JSON_BYTES (10 MiB)

    try {
      BackupManager.inspectBackup(BenignLargeJsonStream(oversizedBytes))
      fail("inspectBackup must reject oversized legacy JSON stream")
    } catch (e: IllegalArgumentException) {
      assertTrue(e.message.orEmpty().isNotBlank())
    }

    try {
      BackupManager.restoreFullBackup(
        context = context,
        database = database,
        prefsManager = prefsManager,
        inputStream = BenignLargeJsonStream(oversizedBytes),
        mode = RestoreMode.MERGE
      )
      fail("restoreFullBackup must reject oversized legacy JSON stream")
    } catch (e: IllegalArgumentException) {
      assertTrue(e.message.orEmpty().isNotBlank())
    }
  }

  @Test
  fun restoreFullBackup_rejectsOversizedLibraryManifestPrefsChaptersAndCover() = runBlocking {
    val existingStageDirsBefore = context.cacheDir.listFiles { f -> f.name.startsWith("restore_stage_") }?.size ?: 0

    // 1. 20 MiB library.json (highly compressed)
    val oversizedLibraryZip = buildZipWithLargeEntry("library.json", 20 * 1024 * 1024)
    try {
      BackupManager.restoreFullBackup(
        context, database, prefsManager, ByteArrayInputStream(oversizedLibraryZip), RestoreMode.MERGE
      )
      fail("Oversized library.json must be rejected")
    } catch (_: IllegalArgumentException) {
    }

    // 2. Oversized manifest.json (> 1 MiB)
    val oversizedManifestZip = buildZipWithLargeEntry("manifest.json", BackupManager.MAX_MANIFEST_BYTES + 4096)
    try {
      BackupManager.restoreFullBackup(
        context, database, prefsManager, ByteArrayInputStream(oversizedManifestZip), RestoreMode.MERGE
      )
      fail("Oversized manifest.json must be rejected")
    } catch (_: IllegalArgumentException) {
    }

    // 3. Oversized preferences.json (> 2 MiB)
    val oversizedPrefsZip = buildZipWithLargeEntry("preferences.json", BackupManager.MAX_PREFERENCES_BYTES + 4096)
    try {
      BackupManager.restoreFullBackup(
        context, database, prefsManager, ByteArrayInputStream(oversizedPrefsZip), RestoreMode.MERGE
      )
      fail("Oversized preferences.json must be rejected")
    } catch (_: IllegalArgumentException) {
    }

    // 4. Oversized chapter JSON under chapters/ (> 10 MiB)
    val oversizedChapterZip = buildZipWithLargeEntry(
      "chapters/book_1.json",
      BackupManager.MAX_CHAPTERS_JSON_BYTES + 4096
    )
    try {
      BackupManager.restoreFullBackup(
        context, database, prefsManager, ByteArrayInputStream(oversizedChapterZip), RestoreMode.MERGE
      )
      fail("Oversized chapters/book_1.json must be rejected")
    } catch (_: IllegalArgumentException) {
    }

    // 5. Oversized chapter JSON at a non-standard path (verifies readFileTextBounded defense-in-depth)
    val nonStandardChapterLibrary = JSONObject().apply {
      put(
        "books",
        JSONArray().put(
          JSONObject().apply {
            put("id", 1L)
            put("title", "Big Chapters")
            put("author", "Test")
            put("chaptersArchivePath", "assets/custom_chapters.bin")
          }
        )
      )
    }.toString()
    val nonStandardChapterZip = buildZipWithLargeEntry(
      entryName = "assets/custom_chapters.bin",
      uncompressedBytes = BackupManager.MAX_CHAPTERS_JSON_BYTES + 4096,
      libraryJsonOverride = nonStandardChapterLibrary
    )
    try {
      BackupManager.restoreFullBackup(
        context, database, prefsManager, ByteArrayInputStream(nonStandardChapterZip), RestoreMode.MERGE
      )
      fail("Oversized non-standard chapters file must be rejected by bounded reader")
    } catch (_: IllegalArgumentException) {
    }

    // 6. Oversized cover image (> 5 MiB)
    val oversizedCoverZip = buildZipWithLargeEntry(
      "assets/covers/book_1.bin",
      BackupManager.MAX_COVER_IMAGE_BYTES + 4096
    )
    try {
      BackupManager.restoreFullBackup(
        context, database, prefsManager, ByteArrayInputStream(oversizedCoverZip), RestoreMode.MERGE
      )
      fail("Oversized cover file must be rejected")
    } catch (_: IllegalArgumentException) {
    }

    // Ensure temporary stage directories were cleaned up in finally
    val existingStageDirsAfter = context.cacheDir.listFiles { f -> f.name.startsWith("restore_stage_") }?.size ?: 0
    assertEquals("Stage directories must be cleaned up on failure", existingStageDirsBefore, existingStageDirsAfter)
  }
}
