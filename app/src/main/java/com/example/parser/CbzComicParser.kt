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
  private const val MAX_TOTAL_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB guard for high-res manga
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
    if (!imageOutputDir.exists()) imageOutputDir.mkdirs()
    val canonicalRoot = imageOutputDir.canonicalPath + File.separator

    val pages = mutableListOf<ExtractedPage>()
    var totalBytes = 0L
    var index = 0
    val buffer = ByteArray(32 * 1024)

    ZipInputStream(java.io.BufferedInputStream(inputStream, 64 * 1024)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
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
            var entryBytes = 0L
            FileOutputStream(dest).use { out ->
              while (true) {
                val read = zis.read(buffer)
                if (read <= 0) break
                entryBytes += read
                totalBytes += read
                if (totalBytes > MAX_TOTAL_BYTES) {
                  throw IllegalArgumentException("漫画压缩包解压体积超出安全限制")
                }
                out.write(buffer, 0, read)
              }
            }
            if (entryBytes > 0L) {
              pages.add(ExtractedPage(sortPath = segments.joinToString("/"), file = dest))
            } else {
              dest.delete()
            }
          }
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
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
