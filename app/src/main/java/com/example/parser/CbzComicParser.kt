package com.example.parser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.reader.engine.ChapterContentEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Parses CBZ (Comic Book ZIP) archives safely:
 * - Blocks Zip Slip / path traversal entries
 * - Enforces file count & total byte limits
 * - Naturally sorts image pages (e.g. page_2.jpg before page_10.jpg)
 * - Extracts pages to app-private storage & generates JPEG cover thumbnail from page 1
 */
object CbzComicParser {
  private const val MAX_IMAGE_ENTRIES = 5_000
  private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")

  private data class ExtractedPage(
    val sortPath: String,
    val file: File
  )

  fun parse(
    inputStream: InputStream,
    filename: String,
    imageOutputDir: File
  ): ParsedBook {
    val dirExistedBefore = imageOutputDir.exists()
    if (!dirExistedBefore) imageOutputDir.mkdirs()
    val canonicalRoot = imageOutputDir.canonicalPath + File.separator

    val pages = mutableListOf<ExtractedPage>()
    val createdFiles = mutableListOf<File>()
    var totalEntries = 0
    var totalBytes = 0L
    var index = 0
    val buffer = ByteArray(ParserLimits.DEFAULT_BUFFER_SIZE)

    fun accountExtractedBytes(delta: Int) {
      totalBytes += delta
      if (totalBytes > ParserLimits.MAX_TOTAL_EXTRACTED_BYTES) {
        throw IllegalArgumentException("漫画压缩包解压体积超出安全限制")
      }
    }

    try {
      ZipInputStream(java.io.BufferedInputStream(inputStream, 64 * 1024)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          totalEntries++
          if (totalEntries > ParserLimits.MAX_TOTAL_ZIP_ENTRIES) {
            throw IllegalArgumentException("漫画压缩包条目数量超出安全限制（最多 ${ParserLimits.MAX_TOTAL_ZIP_ENTRIES} 个条目）")
          }

          var consumedEntry = false
          if (!entry.isDirectory) {
            val rawName = entry.name.replace('\\', '/').trim()
            val segments = rawName.split('/').filter { it.isNotEmpty() && it != "." }
            val isTraversal = rawName.startsWith("/") || rawName.contains('\u0000') || segments.any { it == ".." }
            if (isTraversal) {
              throw SecurityException("检测到非法压缩包路径：${entry.name}")
            }
            val fileName = segments.lastOrNull().orEmpty()
            val isHiddenOrMeta = segments.any { it.startsWith("__MACOSX") || it.startsWith(".") }
            val ext = fileName.substringAfterLast('.', "").lowercase()

            if (!isHiddenOrMeta && ext in IMAGE_EXTENSIONS) {
              if (pages.size >= MAX_IMAGE_ENTRIES) {
                throw IllegalArgumentException("漫画压缩包图片数量超出上限")
              }
              val safeOutName = "cbz_%04d.%s".format(index++, ext)
              val dest = File(imageOutputDir, safeOutName)
              if (!dest.canonicalPath.startsWith(canonicalRoot)) {
                throw SecurityException("检测到非法输出路径：$safeOutName")
              }
              createdFiles.add(dest)
              val entryBytes = try {
                FileOutputStream(dest).use { out ->
                  ParserLimits.copyStreamBoundedOrThrow(
                    inputStream = zis,
                    outputStream = out,
                    maxBytes = ParserLimits.MAX_SINGLE_IMAGE_BYTES,
                    limitErrorMessage = "单张漫画图片体积超出安全限制（最大 ${ParserLimits.MAX_SINGLE_IMAGE_BYTES / (1024L * 1024L)} MB）",
                    buffer = buffer,
                    onBytesRead = ::accountExtractedBytes
                  )
                }
              } catch (t: Throwable) {
                dest.delete()
                throw t
              }
              consumedEntry = true
              if (entryBytes > 0L) {
                pages.add(ExtractedPage(sortPath = segments.joinToString("/"), file = dest))
              } else {
                dest.delete()
                createdFiles.remove(dest)
              }
            }
          }
          if (!consumedEntry) {
            ParserLimits.drainStreamBoundedOrThrow(
              inputStream = zis,
              maxBytes = ParserLimits.MAX_TOTAL_EXTRACTED_BYTES,
              limitErrorMessage = "漫画压缩包解压体积超出安全限制",
              buffer = buffer,
              onBytesRead = ::accountExtractedBytes
            )
          }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }
    } catch (t: Throwable) {
      createdFiles.forEach { it.delete() }
      if (!dirExistedBefore) {
        imageOutputDir.deleteRecursively()
      }
      throw t
    }

    if (pages.isEmpty()) {
      imageOutputDir.deleteRecursively()
      throw IllegalArgumentException("压缩包中未发现可阅读的漫画图片（支持 JPG/PNG/WEBP）")
    }

    // Natural sort so page_2.jpg comes before page_10.jpg and ch1/p2 comes before ch2/p1
    val sorted = pages.sortedWith(Comparator { a, b -> compareNatural(a.sortPath, b.sortPath) })

    val coverBytes = buildCoverThumbnail(sorted.first().file)

    val chapters = sorted.mapIndexed { idx, page ->
      val pageNum = idx + 1
      ParsedChapter(
        title = "第 $pageNum 页",
        content = ChapterContentEngine.buildImageMarker(page.file.absolutePath, "第 $pageNum 页")
      )
    }

    val cleanTitle = filename
      .substringBeforeLast('.')
      .trim()
      .ifBlank { "未命名漫画" }

    return ParsedBook(
      title = cleanTitle,
      author = "CBZ 漫画",
      format = "CBZ_COMIC",
      chapters = chapters,
      coverImageData = coverBytes,
      category = "漫画",
      extractedImageCount = sorted.size
    )
  }

  private fun buildCoverThumbnail(imageFile: File): ByteArray? {
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(imageFile.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
      var sample = 1
      while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 960) {
        sample *= 2
      }
      val raw = BitmapFactory.decodeFile(
        imageFile.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample }
      ) ?: return null
      val out = ByteArrayOutputStream()
      raw.compress(Bitmap.CompressFormat.JPEG, 82, out)
      raw.recycle()
      out.toByteArray()
    } catch (_: Exception) {
      null
    }
  }

  /**
   * Natural alphanumeric comparator (case-insensitive): compares contiguous digit runs numerically.
   */
  internal fun compareNatural(a: String, b: String): Int {
    var ia = 0
    var ib = 0
    val na = a.length
    val nb = b.length
    while (ia < na && ib < nb) {
      val ca = a[ia]
      val cb = b[ib]
      if (ca.isDigit() && cb.isDigit()) {
        var ja = ia
        while (ja < na && a[ja].isDigit()) ja++
        var jb = ib
        while (jb < nb && b[jb].isDigit()) jb++
        val numA = a.substring(ia, ja).trimStart('0')
        val numB = b.substring(ib, jb).trimStart('0')
        if (numA.length != numB.length) return numA.length.compareTo(numB.length)
        val cmp = numA.compareTo(numB)
        if (cmp != 0) return cmp
        ia = ja
        ib = jb
      } else {
        val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
        if (cmp != 0) return cmp
        ia++
        ib++
      }
    }
    return (na - ia).compareTo(nb - ib)
  }
}
