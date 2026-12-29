package com.example.parser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.reader.engine.ChapterContentEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Parses local PDF comic / graphic-novel files using Android's built-in PdfRenderer (zero extra deps).
 * Copies the PDF into app-private storage (`filesDir/pdf_books/`), generates a crisp cover thumbnail
 * from page 0, and emits lightweight `[[PDF:<absPath>|<pageIndex>]]` chapters so even 300-page PDF
 * manga imports in under a second with zero storage bloat.
 */
object PdfComicParser {

  fun parse(
    inputStream: InputStream,
    filename: String,
    pdfOutputFile: File
  ): ParsedBook {
    pdfOutputFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
    return try {
      FileOutputStream(pdfOutputFile).use { out ->
        ParserLimits.copyStreamBoundedOrThrow(
          inputStream = inputStream,
          outputStream = out,
          maxBytes = ParserLimits.MAX_PDF_BYTES,
          limitErrorMessage = "PDF 文件体积超出安全限制（最大 ${ParserLimits.MAX_PDF_BYTES / (1024L * 1024L)} MB）"
        )
      }

      if (!pdfOutputFile.exists() || pdfOutputFile.length() == 0L) {
        pdfOutputFile.delete()
        throw IllegalArgumentException("所选 PDF 文件为空或无法读取")
      }

      val (pageCount, coverBytes) = inspectAndRenderCover(pdfOutputFile)
      validatePageCount(pageCount)

      val (title, author) = parseFilenameMetadata(filename)
      val absPath = pdfOutputFile.absolutePath
      val chapters = List(pageCount) { pageIdx ->
        ParsedChapter(
          title = "第 ${pageIdx + 1} 页",
          content = ChapterContentEngine.buildPdfPageMarker(absPath, pageIdx)
        )
      }

      ParsedBook(
        title = title,
        author = author,
        format = "PDF_COMIC",
        coverImageData = coverBytes,
        chapters = chapters,
        category = "漫画"
      )
    } catch (t: Throwable) {
      pdfOutputFile.delete()
      throw t
    }
  }

  internal fun validatePageCount(pageCount: Int) {
    if (pageCount <= 0) {
      throw IllegalArgumentException("未能从该 PDF 中解析出有效页面")
    }
    if (pageCount > ParserLimits.MAX_PDF_PAGES) {
      throw IllegalArgumentException("PDF 页数超出安全限制（最多 ${ParserLimits.MAX_PDF_PAGES} 页）")
    }
  }

  private fun inspectAndRenderCover(pdfFile: File): Pair<Int, ByteArray?> {
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    return try {
      pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
      renderer = PdfRenderer(pfd)
      val count = renderer.pageCount
      validatePageCount(count)
      val cover = renderPageBitmap(renderer, pageIndex = 0, targetWidthPx = 480)?.let { bmp ->
        try {
          val out = ByteArrayOutputStream()
          bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
          out.toByteArray()
        } finally {
          bmp.recycle()
        }
      }
      count to cover
    } finally {
      try { renderer?.close() } catch (_: Exception) {}
      try { pfd?.close() } catch (_: Exception) {}
    }
  }

  internal fun renderPageBitmap(
    renderer: PdfRenderer,
    pageIndex: Int,
    targetWidthPx: Int
  ): Bitmap? {
    if (pageIndex !in 0 until renderer.pageCount) return null
    val page = renderer.openPage(pageIndex)
    return try {
      val pageW = page.width.coerceAtLeast(1)
      val pageH = page.height.coerceAtLeast(1)
      val clampedW = targetWidthPx.coerceIn(240, 2000)
      val scale = clampedW.toFloat() / pageW.toFloat()
      val outW = (pageW * scale).toInt().coerceIn(1, 2000)
      val outH = (pageH * scale).toInt().coerceIn(1, 3600)
      val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(bitmap)
      canvas.drawColor(Color.WHITE)
      page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
      bitmap
    } finally {
      page.close()
    }
  }

  private fun parseFilenameMetadata(filename: String): Pair<String, String> {
    val clean = filename.substringBeforeLast(".").trim().ifBlank { "未命名漫画" }
    val bracketAuthor = Regex("^《?([^》]+?)》?\\s*[（(]([^）)]+)[）)]$").find(clean)
    if (bracketAuthor != null) {
      val t = bracketAuthor.groupValues[1].trim()
      val a = bracketAuthor.groupValues[2].trim()
      if (t.isNotBlank() && a.isNotBlank()) return t to a
    }
    if (clean.contains("-")) {
      val parts = clean.split("-", limit = 2)
      if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
        return parts[0].trim() to parts[1].trim()
      }
    }
    return clean.removeSurrounding("《", "》").ifBlank { clean } to "漫画"
  }
}

internal interface PdfRendererSession : AutoCloseable {
  val pageCount: Int
  fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap?
}

/**
 * Thread-safe on-demand PDF page renderer + LRU ImageBitmap cache + bounded LRU PdfRenderer pool
 * for crisp, low-memory comic reading without reopening the PDF on every page turn.
 */
object PdfPageBitmapCache {
  private const val MAX_OPEN_RENDERERS = 3

  private class AndroidPdfRendererSession(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
  ) : PdfRendererSession {
    override val pageCount: Int
      get() = renderer.pageCount

    override fun renderPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap? {
      return PdfComicParser.renderPageBitmap(renderer, pageIndex, targetWidthPx)
    }

    override fun close() {
      try { renderer.close() } catch (_: Exception) {}
      try { pfd.close() } catch (_: Exception) {}
    }
  }

  private class PooledPdfRenderer(
    val session: PdfRendererSession,
    val lastModified: Long,
    val fileLength: Long
  ) {
    var inUseCount: Int = 0
    var closed: Boolean = false
    var pendingClose: Boolean = false

    fun closeNow() {
      if (closed) return
      closed = true
      try { session.close() } catch (_: Exception) {}
    }
  }

  private val defaultSessionFactory: (File) -> PdfRendererSession? = { file ->
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    try {
      pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
      renderer = PdfRenderer(pfd)
      AndroidPdfRendererSession(pfd, renderer)
    } catch (_: Exception) {
      try { renderer?.close() } catch (_: Exception) {}
      try { pfd?.close() } catch (_: Exception) {}
      null
    }
  }

  @Volatile
  internal var sessionFactory: (File) -> PdfRendererSession? = defaultSessionFactory

  private val cache = object : LruCache<String, ImageBitmap>(12) {}
  private val fileLocks = ConcurrentHashMap<String, Any>()
  private val poolLock = Any()
  private val rendererPool = LinkedHashMap<String, PooledPdfRenderer>(MAX_OPEN_RENDERERS + 1, 0.75f, true)
  private val rendererOpenCounter = java.util.concurrent.atomic.AtomicInteger(0)
  private val rendererCloseCounter = java.util.concurrent.atomic.AtomicInteger(0)
  @Volatile
  private var allowedRootDir: File? = null

  internal fun pooledRendererCount(): Int = synchronized(poolLock) { rendererPool.size }

  internal fun totalRendererOpenCount(): Int = rendererOpenCounter.get()

  internal fun totalRendererCloseCount(): Int = rendererCloseCounter.get()

  internal fun resetPoolStatsForTest() {
    rendererOpenCounter.set(0)
    rendererCloseCounter.set(0)
  }

  internal fun resetSessionFactoryForTest() {
    sessionFactory = defaultSessionFactory
  }

  fun configureAllowedRoot(rootDir: File?) {
    allowedRootDir = try {
      rootDir?.canonicalFile
    } catch (_: Exception) {
      rootDir
    }
  }

  private fun resolveReadablePdfFile(pdfPath: String, allowedRoot: File?): File? {
    val effectiveRoot = allowedRoot ?: allowedRootDir
    val file = if (effectiveRoot != null) {
      ChapterContentEngine.resolveConfinedFile(pdfPath, effectiveRoot) ?: return null
    } else {
      File(pdfPath)
    }
    return if (file.exists() && file.isFile) file else null
  }

  private fun closeHandle(handle: PooledPdfRenderer) {
    if (!handle.closed) {
      handle.closeNow()
      rendererCloseCounter.incrementAndGet()
    }
  }

  private fun acquireRenderer(
    pdfPath: String,
    file: File
  ): Pair<PooledPdfRenderer, Boolean>? {
    val lastModified = file.lastModified()
    val fileLength = file.length()
    var staleToClose: PooledPdfRenderer? = null

    synchronized(poolLock) {
      val existing = rendererPool[pdfPath]
      if (existing != null) {
        if (!existing.closed &&
          !existing.pendingClose &&
          existing.lastModified == lastModified &&
          existing.fileLength == fileLength
        ) {
          existing.inUseCount++
          return existing to true
        }
        rendererPool.remove(pdfPath)
        if (existing.inUseCount == 0) {
          staleToClose = existing
        } else {
          existing.pendingClose = true
        }
      }
    }
    staleToClose?.let { closeHandle(it) }

    val session = try {
      sessionFactory(file)
    } catch (_: Exception) {
      null
    } ?: return null
    rendererOpenCounter.incrementAndGet()
    val created = PooledPdfRenderer(
      session = session,
      lastModified = lastModified,
      fileLength = fileLength
    ).apply {
      inUseCount = 1
    }

    val evictedToClose = mutableListOf<PooledPdfRenderer>()
    synchronized(poolLock) {
      val replaced = rendererPool.put(pdfPath, created)
      if (replaced != null && replaced !== created) {
        if (replaced.inUseCount == 0) {
          evictedToClose.add(replaced)
        } else {
          replaced.pendingClose = true
        }
      }
      val it = rendererPool.entries.iterator()
      while (rendererPool.size > MAX_OPEN_RENDERERS && it.hasNext()) {
        val entry = it.next()
        if (entry.key == pdfPath) continue
        val candidate = entry.value
        it.remove()
        if (candidate.inUseCount == 0) {
          evictedToClose.add(candidate)
        } else {
          candidate.pendingClose = true
        }
      }
    }
    evictedToClose.forEach { closeHandle(it) }
    return created to false
  }

  private fun invalidateRenderer(pdfPath: String, handle: PooledPdfRenderer) {
    var shouldCloseNow = false
    synchronized(poolLock) {
      if (rendererPool[pdfPath] === handle) {
        rendererPool.remove(pdfPath)
      }
      handle.pendingClose = true
      if (handle.inUseCount == 0) {
        shouldCloseNow = true
      }
    }
    if (shouldCloseNow) {
      closeHandle(handle)
    }
  }

  private fun releaseRenderer(handle: PooledPdfRenderer) {
    var shouldCloseNow = false
    synchronized(poolLock) {
      if (handle.inUseCount > 0) {
        handle.inUseCount--
      }
      if (handle.inUseCount == 0 && handle.pendingClose) {
        shouldCloseNow = true
      }
    }
    if (shouldCloseNow) {
      closeHandle(handle)
    }
  }

  private fun cacheKey(pdfPath: String, pageIndex: Int, widthBucket: Int): String {
    return "$pdfPath#$pageIndex@$widthBucket"
  }

  fun getCached(pdfPath: String, pageIndex: Int, widthBucket: Int = 1280): ImageBitmap? {
    return cache.get(cacheKey(pdfPath, pageIndex, widthBucket))
  }

  fun renderPage(
    pdfPath: String,
    pageIndex: Int,
    targetWidthPx: Int = 1280,
    allowedRoot: File? = allowedRootDir
  ): ImageBitmap? {
    val file = resolveReadablePdfFile(pdfPath, allowedRoot)
    if (file == null) {
      evictFile(pdfPath)
      return null
    }
    val bucket = ((targetWidthPx + 159) / 160) * 160
    val key = cacheKey(pdfPath, pageIndex, bucket)
    cache.get(key)?.let { return it }

    val lock = fileLocks.getOrPut(pdfPath) { Any() }
    return synchronized(lock) {
      cache.get(key)?.let { return@synchronized it }
      var attempt = 0
      while (attempt < 2) {
        attempt++
        val acquired = acquireRenderer(pdfPath, file) ?: return@synchronized null
        val (pooled, wasReused) = acquired
        var threw = false
        try {
          val bmp = pooled.session.renderPageBitmap(pageIndex, bucket)
            ?: return@synchronized null
          val imageBitmap = bmp.asImageBitmap()
          cache.put(key, imageBitmap)
          return@synchronized imageBitmap
        } catch (_: Exception) {
          threw = true
          invalidateRenderer(pdfPath, pooled)
        } finally {
          releaseRenderer(pooled)
        }
        if (!threw || !wasReused) {
          return@synchronized null
        }
      }
      null
    }
  }

  fun evictFile(pdfPath: String) {
    val lock = fileLocks[pdfPath]
    val evictAction = {
      var toClose: PooledPdfRenderer? = null
      synchronized(poolLock) {
        val existing = rendererPool.remove(pdfPath)
        if (existing != null) {
          if (existing.inUseCount == 0) {
            toClose = existing
          } else {
            existing.pendingClose = true
          }
        }
      }
      toClose?.let { closeHandle(it) }
      val prefix = "$pdfPath#"
      cache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }
      fileLocks.remove(pdfPath)
    }
    if (lock != null) {
      synchronized(lock) { evictAction() }
    } else {
      evictAction()
    }
  }

  fun clearAll() {
    val toClose = mutableListOf<PooledPdfRenderer>()
    synchronized(poolLock) {
      for (handle in rendererPool.values) {
        if (handle.inUseCount == 0) {
          toClose.add(handle)
        } else {
          handle.pendingClose = true
        }
      }
      rendererPool.clear()
    }
    toClose.forEach { closeHandle(it) }
    cache.evictAll()
    fileLocks.clear()
  }
}
