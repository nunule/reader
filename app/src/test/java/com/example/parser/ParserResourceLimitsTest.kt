package com.example.parser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ParserResourceLimitsTest {

  private class RepeatingInputStream(
    private val totalBytes: Long,
    private val fillByte: Byte = 'A'.code.toByte()
  ) : InputStream() {
    private var remaining = totalBytes

    override fun read(): Int {
      if (remaining <= 0L) return -1
      remaining--
      return fillByte.toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (remaining <= 0L) return -1
      val toRead = minOf(len.toLong(), remaining).toInt()
      b.fill(fillByte, off, off + toRead)
      remaining -= toRead
      return toRead
    }
  }

  private fun writeRepeatedBytes(zos: ZipOutputStream, totalBytes: Long, fillByte: Byte = 'A'.code.toByte()) {
    val chunk = ByteArray(64 * 1024) { fillByte }
    var remaining = totalBytes
    while (remaining > 0L) {
      val n = minOf(chunk.size.toLong(), remaining).toInt()
      zos.write(chunk, 0, n)
      remaining -= n
    }
  }

  @Test
  fun parserLimits_readCopyAndDrainEnforceExactBounds() {
    val payload = ByteArray(1024) { (it % 251).toByte() }

    // Exact bound succeeds
    val readOk = ParserLimits.readStreamBoundedOrThrow(
      ByteArrayInputStream(payload),
      maxBytes = 1024,
      limitErrorMessage = "too big"
    )
    assertArrayEquals(payload, readOk)

    // Exceeding bound by 1 byte throws IllegalArgumentException
    try {
      ParserLimits.readStreamBoundedOrThrow(
        ByteArrayInputStream(payload),
        maxBytes = 1023,
        limitErrorMessage = "read limit exceeded"
      )
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      assertEquals("read limit exceeded", e.message)
    }

    // Copy exact bound succeeds; limit+1 throws
    val out = ByteArrayOutputStream()
    val copied = ParserLimits.copyStreamBoundedOrThrow(
      ByteArrayInputStream(payload),
      out,
      maxBytes = 1024L,
      limitErrorMessage = "copy limit exceeded"
    )
    assertEquals(1024L, copied)
    assertArrayEquals(payload, out.toByteArray())

    try {
      ParserLimits.copyStreamBoundedOrThrow(
        ByteArrayInputStream(payload),
        ByteArrayOutputStream(),
        maxBytes = 1023L,
        limitErrorMessage = "copy limit exceeded"
      )
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      assertEquals("copy limit exceeded", e.message)
    }

    // Drain exact bound succeeds; limit+1 throws
    assertEquals(
      1024L,
      ParserLimits.drainStreamBoundedOrThrow(
        ByteArrayInputStream(payload),
        maxBytes = 1024L,
        limitErrorMessage = "drain limit exceeded"
      )
    )
    try {
      ParserLimits.drainStreamBoundedOrThrow(
        ByteArrayInputStream(payload),
        maxBytes = 1023L,
        limitErrorMessage = "drain limit exceeded"
      )
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      assertEquals("drain limit exceeded", e.message)
    }
  }

  @Test
  fun epubParser_rejectsHighCompressionMultiEntryTextBomb() {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.setLevel(Deflater.BEST_COMPRESSION)
      // Ten 10 MB XHTML entries (~100 MB uncompressed, ~100 KB compressed)
      for (i in 1..10) {
        zos.putNextEntry(ZipEntry("OEBPS/Text/ch_$i.xhtml"))
        writeRepeatedBytes(zos, 10L * 1024L * 1024L, 'a'.code.toByte())
        zos.closeEntry()
      }
    }
    val imgDir = Files.createTempDirectory("epub_bomb_test").toFile()
    try {
      EpubParser.parse(ByteArrayInputStream(baos.toByteArray()), "inert.epub", imageOutputDir = imgDir)
      fail("Expected IllegalArgumentException for exceeding EPUB in-memory limit")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("超出安全限制") == true)
    } finally {
      imgDir.deleteRecursively()
    }
  }

  @Test
  fun epubParser_rejectsOversizedSingleTextEntryInsteadOfSilentTruncation() {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.setLevel(Deflater.BEST_COMPRESSION)
      zos.putNextEntry(ZipEntry("OEBPS/Text/huge.xhtml"))
      writeRepeatedBytes(zos, ParserLimits.MAX_SINGLE_TEXT_ENTRY_BYTES.toLong() + 1024L, 'x'.code.toByte())
      zos.closeEntry()
    }
    try {
      EpubParser.parse(ByteArrayInputStream(baos.toByteArray()), "huge_chapter.epub", imageOutputDir = null)
      fail("Expected IllegalArgumentException for single text entry exceeding limit")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("单个文本条目") == true)
    }
  }

  @Test
  fun epubParser_rejectsExcessiveTotalZipEntries() {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      for (i in 1..(ParserLimits.MAX_TOTAL_ZIP_ENTRIES + 5)) {
        zos.putNextEntry(ZipEntry("pad_$i.bin"))
        zos.closeEntry()
      }
    }
    try {
      EpubParser.parse(ByteArrayInputStream(baos.toByteArray()), "many_entries.epub", imageOutputDir = null)
      fail("Expected IllegalArgumentException for exceeding total ZIP entry limit")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("条目数量") == true)
    }
  }

  @Test
  fun epubParser_rejectsOversizedSingleDiskImageAndCleansUpPartialFiles() {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.setLevel(Deflater.BEST_COMPRESSION)
      // One valid small image first, then an oversized image > MAX_SINGLE_IMAGE_BYTES
      zos.putNextEntry(ZipEntry("OEBPS/Images/ok.png"))
      zos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4))
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("OEBPS/Images/huge.png"))
      writeRepeatedBytes(zos, ParserLimits.MAX_SINGLE_IMAGE_BYTES + 64L * 1024L, 0x22)
      zos.closeEntry()
    }
    val parentDir = Files.createTempDirectory("epub_img_limit").toFile()
    val imgDir = File(parentDir, "extracted")
    try {
      EpubParser.parse(ByteArrayInputStream(baos.toByteArray()), "huge_img.epub", imageOutputDir = imgDir)
      fail("Expected IllegalArgumentException for oversized EPUB image")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("单张图片") == true)
      assertFalse("Partial output directory must be cleaned up on error", imgDir.exists())
    } finally {
      parentDir.deleteRecursively()
    }
  }

  @Test
  fun cbzComicParser_rejects25000NonImageEntriesOnEntryCap() {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      for (i in 1..25_000) {
        zos.putNextEntry(ZipEntry("pad_$i.txt"))
        zos.closeEntry()
      }
    }
    val parentDir = Files.createTempDirectory("cbz_entries_limit").toFile()
    val imgDir = File(parentDir, "cbz_out")
    try {
      CbzComicParser.parse(ByteArrayInputStream(baos.toByteArray()), "inert.cbz", imageOutputDir = imgDir)
      fail("Expected IllegalArgumentException for exceeding CBZ entry count cap")
    } catch (e: IllegalArgumentException) {
      assertTrue(
        "Expected entry-count cap error rather than missing-image error, got: ${e.message}",
        e.message?.contains("条目数量") == true
      )
      assertFalse("Output directory must be cleaned up on error", imgDir.exists())
    } finally {
      parentDir.deleteRecursively()
    }
  }

  @Test
  fun cbzComicParser_rejectsOversizedSingleImageAndCleansUpPartialFiles() {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.setLevel(Deflater.BEST_COMPRESSION)
      zos.putNextEntry(ZipEntry("001.jpg"))
      zos.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("002.jpg"))
      writeRepeatedBytes(zos, ParserLimits.MAX_SINGLE_IMAGE_BYTES + 64L * 1024L, 0x33)
      zos.closeEntry()
    }
    val parentDir = Files.createTempDirectory("cbz_img_limit").toFile()
    val imgDir = File(parentDir, "cbz_out")
    try {
      CbzComicParser.parse(ByteArrayInputStream(baos.toByteArray()), "huge_page.cbz", imageOutputDir = imgDir)
      fail("Expected IllegalArgumentException for oversized CBZ image")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("单张漫画图片") == true)
      assertFalse("Partial CBZ files must be cleaned up on error", imgDir.exists())
    } finally {
      parentDir.deleteRecursively()
    }
  }

  @Test
  fun txtParser_rejects80MbStreamWithIllegalArgumentException() {
    val stream = RepeatingInputStream(80L * 1024L * 1024L, 'a'.code.toByte())
    try {
      TxtParser.parse(stream, "inert.txt")
      fail("Expected IllegalArgumentException for oversized TXT stream")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("TXT 文件体积") == true)
    }
  }

  @Test
  fun pdfComicParser_rejectsOversizedStreamAndDeletesPartialFile() {
    val parentDir = Files.createTempDirectory("pdf_limit_test").toFile()
    val pdfFile = File(parentDir, "oversized.pdf")
    val stream = RepeatingInputStream(ParserLimits.MAX_PDF_BYTES + 1024L * 1024L, 0x25)
    try {
      PdfComicParser.parse(stream, "oversized.pdf", pdfFile)
      fail("Expected IllegalArgumentException for oversized PDF stream")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("PDF 文件体积") == true)
      assertFalse("Partial PDF output file must be deleted on error", pdfFile.exists())
    } finally {
      parentDir.deleteRecursively()
    }
  }

  @Test
  fun pdfComicParser_validatePageCountEnforcesCap() {
    PdfComicParser.validatePageCount(1)
    PdfComicParser.validatePageCount(ParserLimits.MAX_PDF_PAGES)

    try {
      PdfComicParser.validatePageCount(0)
      fail("Expected IllegalArgumentException for 0 pages")
    } catch (_: IllegalArgumentException) {
      // expected
    }

    try {
      PdfComicParser.validatePageCount(ParserLimits.MAX_PDF_PAGES + 1)
      fail("Expected IllegalArgumentException for exceeding MAX_PDF_PAGES")
    } catch (e: IllegalArgumentException) {
      assertTrue("Unexpected error message: ${e.message}", e.message?.contains("PDF 页数") == true)
    }
  }
}
