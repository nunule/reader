package com.example.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.room.withTransaction
import com.example.data.AppDatabase
import com.example.data.BookEntity
import com.example.data.BookmarkEntity
import com.example.data.ChapterEntity
import com.example.data.HighlightEntity
import com.example.data.ReadingSessionEntity
import com.example.parser.PdfPageBitmapCache
import com.example.preferences.AppThemeMode
import com.example.preferences.AppUiStyle
import com.example.preferences.CharacterShortcutMode
import com.example.preferences.ChineseConversionMode
import com.example.preferences.ComicReadingMode
import com.example.preferences.CustomFontEntry
import com.example.preferences.CustomFontLoader
import com.example.preferences.PageTurnMode
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.preferences.ReaderTheme
import com.example.preferences.SYSTEM_FONT_ID
import com.example.preferences.TapZonePreset
import com.example.preferences.UserProfile
import com.example.reader.engine.ChapterContentEngine
import com.example.ui.components.BookCoverCache
import com.example.ui.components.EpubImageCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class RestoreMode {
  REPLACE_ALL,
  MERGE
}

data class BackupExportResult(
  val bookCount: Int,
  val chapterCount: Int,
  val bookmarkCount: Int,
  val sessionCount: Int,
  val fontCount: Int,
  val epubImageCount: Int,
  val hasWatermark: Boolean,
  val exportedAt: Long,
  val pdfBookCount: Int = 0,
  val highlightCount: Int = 0
)

data class BackupPreview(
  val schemaVersion: Int,
  val isLegacyJson: Boolean,
  val exportedAt: Long,
  val bookCount: Int,
  val chapterCount: Int,
  val bookmarkCount: Int,
  val sessionCount: Int,
  val fontCount: Int,
  val epubImageCount: Int,
  val hasWatermark: Boolean,
  val pdfBookCount: Int = 0,
  val highlightCount: Int = 0
)

data class BackupRestoreResult(
  val mode: RestoreMode,
  val restoredBooks: Int,
  val restoredChapters: Int,
  val restoredBookmarks: Int,
  val restoredSessions: Int,
  val restoredFonts: Int,
  val restoredEpubImages: Int,
  val restoredWatermark: Boolean,
  val updatedSettings: ReaderSettings,
  val updatedProfile: UserProfile,
  val restoredPdfBooks: Int = 0,
  val restoredHighlights: Int = 0
)

/**
 * Full-package offline backup & cross-device restore engine for ReaderLife.
 * Packages books, chapters, reading progress, bookmarks, reading statistics, covers,
 * EPUB inline images, imported custom fonts, watermark image, and all preferences into
 * a single portable ZIP archive with device-independent relative asset paths.
 */
object BackupManager {

  const val BACKUP_SCHEMA_VERSION = 2
  const val APP_SIGNATURE = "ReaderLife"
  private const val EPUB_IMAGE_PORTABLE_PREFIX = "backup://"
  internal const val MAX_ENTRY_COUNT = 20_000
  private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 1024L * 1024L * 1024L // 1 GB safety guard
  internal const val MAX_LEGACY_JSON_BYTES = 8 * 1024 * 1024 // 8 MiB
  internal const val MAX_MANIFEST_BYTES = 1 * 1024 * 1024 // 1 MiB
  internal const val MAX_PREFERENCES_BYTES = 2 * 1024 * 1024 // 2 MiB
  internal const val MAX_LIBRARY_JSON_BYTES = 10 * 1024 * 1024 // 10 MiB
  internal const val MAX_CHAPTERS_JSON_BYTES = 10 * 1024 * 1024 // 10 MiB
  internal const val MAX_COVER_IMAGE_BYTES = 5 * 1024 * 1024 // 5 MiB
  internal const val MAX_WATERMARK_IMAGE_BYTES = 4 * 1024 * 1024 // 4 MiB
  internal const val MAX_CUSTOM_FONT_BYTES = 32 * 1024 * 1024 // 32 MiB
  private const val MAX_RESTORED_IMAGE_PIXELS = 100_000_000L
  private const val MAX_RESTORED_COVER_DIM_PX = 960
  private const val MAX_RESTORED_WATERMARK_DIM_PX = 1280

  fun buildDefaultBackupFilename(nowMillis: Long = System.currentTimeMillis()): String {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date(nowMillis))
    return "ReaderLife_Backup_$stamp.zip"
  }

  suspend fun exportFullBackup(
    context: Context,
    database: AppDatabase,
    settings: ReaderSettings,
    profile: UserProfile,
    outputStream: OutputStream
  ): BackupExportResult {
    val dao = database.bookDao()
    val books = dao.getAllBooksOnce()
    val bookmarks = dao.getAllBookmarksOnce()
    val highlights = dao.getAllHighlightsOnce()
    val sessions = dao.getAllReadingSessionsOnce()
    val exportedAt = System.currentTimeMillis()
    val filesDir = context.filesDir
    val epubImagesRoot = File(filesDir, "epub_images")
    val pdfBooksRoot = File(filesDir, "pdf_books")

    var totalChapterCount = 0
    val writtenEntries = mutableSetOf<String>()
    val epubImageArchiveMap = linkedMapOf<String, Pair<String, File>>() // absPath -> (archivePath, file)
    val pdfArchiveMap = linkedMapOf<String, Pair<String, File>>() // absPath -> (archivePath, file)

    fun registerEpubImagePath(rawPath: String): String? {
      val cleanPath = rawPath.substringBefore("?").trim()
      val confined = ChapterContentEngine.resolveConfinedFile(cleanPath, epubImagesRoot)
        ?: return null
      val canonicalKey = confined.path
      val existingMapping = epubImageArchiveMap[canonicalKey]
      return if (existingMapping != null) {
        "$EPUB_IMAGE_PORTABLE_PREFIX${existingMapping.first}"
      } else if (confined.exists() && confined.isFile) {
        val relUnderRoot = computeRelativePath(epubImagesRoot, confined)
          ?: return null
        val archivePath = "assets/epub_images/${relUnderRoot.trimStart('/')}"
        epubImageArchiveMap[canonicalKey] = archivePath to confined
        "$EPUB_IMAGE_PORTABLE_PREFIX$archivePath"
      } else {
        null
      }
    }

    fun registerPdfPath(rawPdfPath: String): String? {
      val cleanPath = rawPdfPath.substringBefore("?").trim()
      val confined = ChapterContentEngine.resolveConfinedFile(cleanPath, pdfBooksRoot)
        ?: return null
      val canonicalKey = confined.path
      val existingMapping = pdfArchiveMap[canonicalKey]
      return if (existingMapping != null) {
        "$EPUB_IMAGE_PORTABLE_PREFIX${existingMapping.first}"
      } else if (confined.exists() && confined.isFile) {
        val relUnderRoot = computeRelativePath(pdfBooksRoot, confined)
          ?: return null
        val archivePath = "assets/pdf_books/${relUnderRoot.trimStart('/')}"
        pdfArchiveMap[canonicalKey] = archivePath to confined
        "$EPUB_IMAGE_PORTABLE_PREFIX$archivePath"
      } else {
        null
      }
    }

    // Precompute manifest metadata (counts & asset paths on disk) before writing ZIP entries
    // so manifest.json can be written as the first entry for instant preview inspection.
    val exportableFonts = mutableListOf<Triple<CustomFontEntry, File, Pair<String, String>>>()
    val fontsJson = JSONArray()
    settings.customFonts.forEach { font ->
      val file = File(font.filePath)
      if (file.exists() && file.isFile) {
        val safeName = sanitizeFileName(file.name.ifBlank { "${font.id}.ttf" })
        val archivePath = "assets/fonts/$safeName"
        exportableFonts.add(Triple(font, file, safeName to archivePath))
        fontsJson.put(
          JSONObject().apply {
            put("id", font.id)
            put("displayName", font.displayName)
            put("fileName", safeName)
            put("archivePath", archivePath)
          }
        )
      }
    }
    val exportedFontCount = exportableFonts.size

    var watermarkFile: File? = null
    var watermarkArchivePath: String? = null
    val rawWatermarkPath = settings.customWatermarkPath?.substringBefore("?")?.trim()
    if (!rawWatermarkPath.isNullOrEmpty()) {
      val wmFile = File(rawWatermarkPath)
      if (wmFile.exists() && wmFile.isFile) {
        watermarkFile = wmFile
        watermarkArchivePath = "assets/watermark_bg.jpg"
      }
    }

    for (book in books) {
      val chapters = dao.getChaptersForBookOnce(book.id)
      totalChapterCount += chapters.size
      for (chapter in chapters) {
        val content = chapter.content
        if (content.contains("[[IMG:")) {
          ChapterContentEngine.rewriteImagePathsOrDrop(content, ::registerEpubImagePath)
        }
        if (content.contains("[[PDF:")) {
          ChapterContentEngine.rewritePdfPathsOrDrop(content, ::registerPdfPath)
        }
      }
    }

    ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
      fun writeBytesEntry(entryName: String, bytes: ByteArray) {
        if (!writtenEntries.add(entryName)) return
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(bytes)
        zos.closeEntry()
      }

      fun writeFileEntry(entryName: String, file: File) {
        if (!file.exists() || !file.isFile || !writtenEntries.add(entryName)) return
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { input ->
          input.copyTo(zos, bufferSize = 16 * 1024)
        }
        zos.closeEntry()
      }

      // 0. Write manifest.json as the very first ZIP entry so inspectBackup finishes without scanning payloads
      val manifestJson = JSONObject().apply {
        put("app", APP_SIGNATURE)
        put("schemaVersion", BACKUP_SCHEMA_VERSION)
        put("dbVersion", 2)
        put("exportedAt", exportedAt)
        put("bookCount", books.size)
        put("chapterCount", totalChapterCount)
        put("bookmarkCount", bookmarks.size)
        put("highlightCount", highlights.size)
        put("sessionCount", sessions.size)
        put("fontCount", exportedFontCount)
        put("epubImageCount", epubImageArchiveMap.size)
        put("pdfBookCount", pdfArchiveMap.size)
        put("hasWatermark", watermarkArchivePath != null)
      }
      writeBytesEntry("manifest.json", manifestJson.toString(2).toByteArray(Charsets.UTF_8))

      // 1. Export books, covers, chapters, and rewrite referenced EPUB inline images & PDFs
      val booksJson = JSONArray()

      for (book in books) {
        val coverArchivePath = if (book.coverImageData != null && book.coverImageData.isNotEmpty()) {
          val path = "assets/covers/book_${book.id}.bin"
          writeBytesEntry(path, book.coverImageData)
          path
        } else null

        val chapters = dao.getChaptersForBookOnce(book.id)

        val chaptersJson = JSONArray()
        for (chapter in chapters) {
          val imgRewritten = ChapterContentEngine.rewriteImagePathsOrDrop(chapter.content, ::registerEpubImagePath)
          val portableContent = ChapterContentEngine.rewritePdfPathsOrDrop(imgRewritten, ::registerPdfPath)
          chaptersJson.put(
            JSONObject().apply {
              put("chapterIndex", chapter.chapterIndex)
              put("title", chapter.title)
              put("content", portableContent)
              put("characterCount", chapter.characterCount)
            }
          )
        }

        val chaptersArchivePath = "chapters/book_${book.id}.json"
        writeBytesEntry(chaptersArchivePath, chaptersJson.toString().toByteArray(Charsets.UTF_8))

        booksJson.put(
          JSONObject().apply {
            put("id", book.id)
            put("title", book.title)
            put("author", book.author)
            put("format", book.format)
            put("coverColorHex", book.coverColorHex)
            put("coverPattern", book.coverPattern)
            if (coverArchivePath != null) put("coverArchivePath", coverArchivePath)
            put("chaptersArchivePath", chaptersArchivePath)
            put("totalCharacters", book.totalCharacters)
            put("currentChapterIndex", book.currentChapterIndex)
            put("currentScrollOffset", book.currentScrollOffset)
            put("createdAt", book.createdAt)
            put("lastReadAt", book.lastReadAt)
            put("category", book.category)
            put("isFavorite", book.isFavorite)
            put("isPinned", book.isPinned)
          }
        )
      }

      // 2. Write all discovered EPUB inline image files and PDF comic files
      epubImageArchiveMap.values.forEach { (archivePath, file) ->
        writeFileEntry(archivePath, file)
      }
      pdfArchiveMap.values.forEach { (archivePath, file) ->
        writeFileEntry(archivePath, file)
      }

      // 3. Export bookmarks & reading sessions into library.json
      val bookmarksJson = JSONArray().apply {
        bookmarks.forEach { bm ->
          put(
            JSONObject().apply {
              put("bookId", bm.bookId)
              put("chapterIndex", bm.chapterIndex)
              put("chapterTitle", bm.chapterTitle)
              put("snippet", bm.snippet)
              put("scrollOffset", bm.scrollOffset)
              put("createdAt", bm.createdAt)
            }
          )
        }
      }

      val sessionsJson = JSONArray().apply {
        sessions.forEach { s ->
          put(
            JSONObject().apply {
              put("bookId", s.bookId)
              put("bookTitle", s.bookTitle)
              put("startTimeMillis", s.startTimeMillis)
              put("endTimeMillis", s.endTimeMillis)
              put("durationSeconds", s.durationSeconds)
              put("charactersRead", s.charactersRead)
            }
          )
        }
      }

      val highlightsJson = JSONArray().apply {
        highlights.forEach { hl ->
          put(
            JSONObject().apply {
              put("bookId", hl.bookId)
              put("chapterIndex", hl.chapterIndex)
              put("chapterTitle", hl.chapterTitle)
              put("startOffset", hl.startOffset)
              put("endOffset", hl.endOffset)
              put("selectedText", hl.selectedText)
              put("note", hl.note)
              put("colorHex", hl.colorHex)
              put("createdAt", hl.createdAt)
            }
          )
        }
      }

      val libraryJson = JSONObject().apply {
        put("books", booksJson)
        put("bookmarks", bookmarksJson)
        put("highlights", highlightsJson)
        put("sessions", sessionsJson)
      }
      writeBytesEntry("library.json", libraryJson.toString().toByteArray(Charsets.UTF_8))

      // 4. Write custom fonts & watermark image
      exportableFonts.forEach { (_, file, paths) ->
        writeFileEntry(paths.second, file)
      }
      if (watermarkFile != null && watermarkArchivePath != null) {
        writeFileEntry(watermarkArchivePath, watermarkFile)
      }

      // 5. Export full UserProfile & ReaderSettings
      val preferencesJson = JSONObject().apply {
        put(
          "profile",
          JSONObject().apply {
            put("nickname", profile.nickname)
            put("motto", profile.motto)
            put("avatarSeed", profile.avatarSeed)
            put("dailyGoalMinutes", profile.dailyGoalMinutes)
            put("yearlyGoalBooks", profile.yearlyGoalBooks)
            put("notificationEnabled", profile.notificationEnabled)
            put("reminderTime", profile.reminderTime)
          }
        )
        put(
          "settings",
          JSONObject().apply {
            put("appThemeMode", settings.appThemeMode.name)
            put("appUiStyle", settings.appUiStyle.name)
            put("fontSizeSp", settings.fontSizeSp.toDouble())
            put("fontWeightValue", settings.fontWeightValue)
            put("lineHeightFactor", settings.lineHeightFactor.toDouble())
            put("letterSpacingSp", settings.letterSpacingSp.toDouble())
            put("marginHorizontalDp", settings.marginHorizontalDp.toDouble())
            put("marginVerticalDp", settings.marginVerticalDp.toDouble())
            put("theme", settings.theme.name)
            if (watermarkArchivePath != null) put("watermarkArchivePath", watermarkArchivePath)
            put("watermarkAlpha", settings.watermarkAlpha.toDouble())
            put("selectedFontId", settings.selectedFontId)
            put("customFonts", fontsJson)
            put("pageTurnMode", settings.pageTurnMode.name)
            put("dialogueHighlightEnabled", settings.dialogueHighlightEnabled)
            put("dialogueColorHex", settings.dialogueColorHex)
            put("cycleSpeakerColors", settings.cycleSpeakerColors)
            put(
              "speakerColorRules",
              JSONObject().apply {
                settings.speakerColorRules.forEach { (k, v) -> put(k, v) }
              }
            )
            put(
              "sliderMaxOverrides",
              JSONObject().apply {
                settings.sliderMaxOverrides.forEach { (k, v) -> put(k, v.toDouble()) }
              }
            )
            put("volumeKeyPagingEnabled", settings.volumeKeyPagingEnabled)
            put("tapToTurnPageEnabled", settings.tapToTurnPageEnabled)
            put("characterShortcutMode", settings.characterShortcutMode.name)
            put("paragraphIndentEnabled", settings.paragraphIndentEnabled)
            put("paragraphIndentChars", settings.paragraphIndentChars)
            put("paragraphSpacingDp", settings.paragraphSpacingDp.toDouble())
            put("comicReadingMode", settings.comicReadingMode.name)
            put("comicDarkBackground", settings.comicDarkBackground)
            put("useSystemBrightness", settings.useSystemBrightness)
            put("readerBrightness", settings.readerBrightness.toDouble())
            put("keepScreenOnMinutes", settings.keepScreenOnMinutes)
            put("fullScreenImmersive", settings.fullScreenImmersive)
            put("showBottomStatusBar", settings.showBottomStatusBar)
            put("showStatusBarTime", settings.showStatusBarTime)
            put("showStatusBarBattery", settings.showStatusBarBattery)
            put("showStatusBarPage", settings.showStatusBarPage)
            put("showStatusBarProgress", settings.showStatusBarProgress)
            put("chineseConversionMode", settings.chineseConversionMode.name)
            put("tapZonePreset", settings.tapZonePreset.name)
            put("autoScrollSpeed", settings.autoScrollSpeed.toDouble())
            put("autoPageIntervalSec", settings.autoPageIntervalSec)
            put(
              "customShelfGroups",
              JSONArray().apply { settings.customShelfGroups.forEach { put(it) } }
            )
          }
        )
      }
      writeBytesEntry("preferences.json", preferencesJson.toString(2).toByteArray(Charsets.UTF_8))
    }

    return BackupExportResult(
      bookCount = books.size,
      chapterCount = totalChapterCount,
      bookmarkCount = bookmarks.size,
      sessionCount = sessions.size,
      fontCount = exportedFontCount,
      epubImageCount = epubImageArchiveMap.size,
      hasWatermark = watermarkArchivePath != null,
      exportedAt = exportedAt,
      pdfBookCount = pdfArchiveMap.size,
      highlightCount = highlights.size
    )
  }

  /**
   * Inspects a candidate backup stream (ZIP full archive or legacy v1 JSON) without altering local data.
   */
  fun inspectBackup(inputStream: InputStream): BackupPreview {
    val buffered = BufferedInputStream(inputStream)
    buffered.mark(16)
    val header = ByteArray(4)
    val read = buffered.read(header)
    buffered.reset()
    if (read < 2) {
      throw IllegalArgumentException("所选文件为空或无法识别")
    }

    val isZip = (header[0].toInt() and 0xFF) == 0x50 && (header[1].toInt() and 0xFF) == 0x4B
    if (!isZip) {
      val text = readStreamBounded(
        buffered,
        MAX_LEGACY_JSON_BYTES,
        "旧版 JSON 备份文件体积超出安全限制"
      ).toString(Charsets.UTF_8).trim()
      if (!text.startsWith("{")) {
        throw IllegalArgumentException("不是有效的 ReaderLife 备份文件")
      }
      val json = JSONObject(text)
      if (!APP_SIGNATURE.equals(json.optString("app"), ignoreCase = true)) {
        throw IllegalArgumentException("该 JSON 文件不是 ReaderLife 导出的备份")
      }
      return BackupPreview(
        schemaVersion = 1,
        isLegacyJson = true,
        exportedAt = json.optLong("exportedAt", 0L),
        bookCount = json.optJSONArray("books")?.length() ?: 0,
        chapterCount = 0,
        bookmarkCount = json.optJSONArray("bookmarks")?.length() ?: 0,
        sessionCount = json.optJSONArray("sessions")?.length() ?: 0,
        fontCount = 0,
        epubImageCount = 0,
        hasWatermark = false
      )
    }

    var manifestJson: JSONObject? = null
    var entryCount = 0
    ZipInputStream(buffered).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entryCount++
        if (entryCount > MAX_ENTRY_COUNT) {
          throw IllegalArgumentException("备份压缩包文件数量超出安全限制")
        }
        if (!entry.isDirectory && entry.name == "manifest.json") {
          val bytes = readStreamBounded(zis, MAX_MANIFEST_BYTES, "清单文件体积超出安全限制")
          manifestJson = JSONObject(bytes.toString(Charsets.UTF_8))
          break
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }

    val manifest = manifestJson ?: throw IllegalArgumentException("压缩包中缺少 manifest.json，不是有效的 ReaderLife 整包备份")
    if (!APP_SIGNATURE.equals(manifest.optString("app"), ignoreCase = true)) {
      throw IllegalArgumentException("备份文件来源标识不匹配")
    }

    return BackupPreview(
      schemaVersion = manifest.optInt("schemaVersion", BACKUP_SCHEMA_VERSION),
      isLegacyJson = false,
      exportedAt = manifest.optLong("exportedAt", 0L),
      bookCount = manifest.optInt("bookCount", 0),
      chapterCount = manifest.optInt("chapterCount", 0),
      bookmarkCount = manifest.optInt("bookmarkCount", 0),
      sessionCount = manifest.optInt("sessionCount", 0),
      fontCount = manifest.optInt("fontCount", 0),
      epubImageCount = manifest.optInt("epubImageCount", 0),
      hasWatermark = manifest.optBoolean("hasWatermark", false),
      pdfBookCount = manifest.optInt("pdfBookCount", 0),
      highlightCount = manifest.optInt("highlightCount", 0)
    )
  }

  /**
   * Restores a full-package ZIP backup (or legacy v1 JSON summary) safely using staged extraction
   * and an atomic Room transaction.
   */
  suspend fun restoreFullBackup(
    context: Context,
    database: AppDatabase,
    prefsManager: PreferencesManager,
    inputStream: InputStream,
    mode: RestoreMode
  ): BackupRestoreResult {
    val buffered = BufferedInputStream(inputStream)
    buffered.mark(16)
    val header = ByteArray(4)
    val read = buffered.read(header)
    buffered.reset()
    if (read < 2) {
      throw IllegalArgumentException("所选备份文件为空")
    }

    val isZip = (header[0].toInt() and 0xFF) == 0x50 && (header[1].toInt() and 0xFF) == 0x4B
    if (!isZip) {
      return restoreLegacyJson(database, prefsManager, buffered)
    }

    val stageDir = File(context.cacheDir, "restore_stage_${UUID.randomUUID().toString().take(8)}")
    try {
      stageDir.mkdirs()
      extractZipSafely(buffered, stageDir)

      val manifestFile = File(stageDir, "manifest.json")
      val libraryFile = File(stageDir, "library.json")
      val prefsFile = File(stageDir, "preferences.json")
      if (!manifestFile.exists() || !libraryFile.exists() || !prefsFile.exists()) {
        throw IllegalArgumentException("备份包结构不完整，已取消恢复以保护现有数据")
      }

      val manifestJson = JSONObject(readFileTextBounded(manifestFile, MAX_MANIFEST_BYTES, "清单文件"))
      if (!APP_SIGNATURE.equals(manifestJson.optString("app"), ignoreCase = true)) {
        throw IllegalArgumentException("备份包签名不匹配，无法恢复")
      }

      val libraryJson = JSONObject(readFileTextBounded(libraryFile, MAX_LIBRARY_JSON_BYTES, "书库索引文件"))
      val prefsJson = JSONObject(readFileTextBounded(prefsFile, MAX_PREFERENCES_BYTES, "偏好配置文件"))

      val filesDir = context.filesDir
      val fontsDir = File(filesDir, "fonts").apply { if (!exists()) mkdirs() }
      val epubImagesRoot = File(filesDir, "epub_images").apply { if (!exists()) mkdirs() }
      val pdfBooksRoot = File(filesDir, "pdf_books").apply { if (!exists()) mkdirs() }

      // 1. Restore binary assets (fonts, watermark, EPUB images)
      val currentSettings = prefsManager.loadSettings()
      val currentProfile = prefsManager.loadProfile()
      val parsedProfile = decodeProfile(prefsJson.optJSONObject("profile"), currentProfile)

      val settingsObj = prefsJson.optJSONObject("settings")
      val restoredFontEntries = mutableListOf<CustomFontEntry>()
      val restoredFontFiles = mutableSetOf<String>()

      val fontsArr = settingsObj?.optJSONArray("customFonts")
      if (fontsArr != null) {
        for (i in 0 until fontsArr.length()) {
          val obj = fontsArr.optJSONObject(i) ?: continue
          val id = obj.optString("id").trim()
          val displayName = obj.optString("displayName").trim()
          val archivePath = safeRelativeEntryPath(obj.optString("archivePath")) ?: continue
          val fileName = sanitizeFileName(obj.optString("fileName").ifBlank { "$id.ttf" })
          val stagedFont = resolveSafeChild(stageDir, archivePath) ?: continue
          if (!stagedFont.exists() || !stagedFont.isFile) continue

          val destFont = File(fontsDir, fileName)
          stagedFont.copyTo(destFont, overwrite = true)
          restoredFontFiles.add(destFont.name)
          restoredFontEntries.add(
            CustomFontEntry(
              id = id.ifBlank { fileName.substringBeforeLast(".") },
              displayName = displayName.ifBlank { fileName.substringBeforeLast(".") },
              filePath = destFont.absolutePath
            )
          )
        }
      }

      var restoredWatermark = false
      var restoredWatermarkPath: String? = null
      val wmArchivePath = settingsObj?.optString("watermarkArchivePath", "")
        ?.takeIf { it.isNotBlank() }
        ?.let { safeRelativeEntryPath(it) }
      if (wmArchivePath != null) {
        val stagedWm = resolveSafeChild(stageDir, wmArchivePath)
        if (stagedWm != null && stagedWm.exists() && stagedWm.isFile) {
          val wmBytes = readFileBytesBounded(stagedWm, MAX_WATERMARK_IMAGE_BYTES, "水印图片")
          val sanitizedWm = sanitizeRestoredImageBytes(wmBytes, MAX_RESTORED_WATERMARK_DIM_PX)
          if (sanitizedWm != null) {
            val destWm = File(filesDir, "watermark_bg.jpg")
            FileOutputStream(destWm).use { it.write(sanitizedWm) }
            restoredWatermark = true
            restoredWatermarkPath = "${destWm.absolutePath}?t=${System.currentTimeMillis()}"
          }
        }
      }

      // Copy staged EPUB inline images into filesDir/epub_images/... and keep mapping table
      val restoredEpubImageMap = mutableMapOf<String, String>() // archivePath -> new absPath
      val stagedEpubRoot = File(stageDir, "assets/epub_images")
      if (stagedEpubRoot.exists() && stagedEpubRoot.isDirectory) {
        stagedEpubRoot.walkTopDown().filter { it.isFile }.forEach { stagedFile ->
          val relPath = computeRelativePath(stagedEpubRoot, stagedFile) ?: return@forEach
          val safeRel = safeRelativeEntryPath(relPath) ?: return@forEach
          val destFile = resolveSafeChild(epubImagesRoot, safeRel) ?: return@forEach
          destFile.parentFile?.mkdirs()
          stagedFile.copyTo(destFile, overwrite = true)
          val archiveKey = "assets/epub_images/$safeRel"
          restoredEpubImageMap[archiveKey] = destFile.absolutePath
        }
      }

      // Copy staged PDF comic files into filesDir/pdf_books/... and keep mapping table
      val restoredPdfMap = mutableMapOf<String, String>() // archivePath -> new absPath
      val stagedPdfRoot = File(stageDir, "assets/pdf_books")
      if (stagedPdfRoot.exists() && stagedPdfRoot.isDirectory) {
        stagedPdfRoot.walkTopDown().filter { it.isFile }.forEach { stagedFile ->
          val relPath = computeRelativePath(stagedPdfRoot, stagedFile) ?: return@forEach
          val safeRel = safeRelativeEntryPath(relPath) ?: return@forEach
          val destFile = resolveSafeChild(pdfBooksRoot, safeRel) ?: return@forEach
          destFile.parentFile?.mkdirs()
          stagedFile.copyTo(destFile, overwrite = true)
          val archiveKey = "assets/pdf_books/$safeRel"
          restoredPdfMap[archiveKey] = destFile.absolutePath
        }
      }

      // 2. Restore Room database atomically inside a transaction
      val dao = database.bookDao()
      var insertedBooksCount = 0
      var insertedChaptersCount = 0
      var insertedBookmarksCount = 0
      var insertedHighlightsCount = 0
      var insertedSessionsCount = 0

      val booksArr = libraryJson.optJSONArray("books") ?: JSONArray()
      val bookmarksArr = libraryJson.optJSONArray("bookmarks") ?: JSONArray()
      val highlightsArr = libraryJson.optJSONArray("highlights") ?: JSONArray()
      val sessionsArr = libraryJson.optJSONArray("sessions") ?: JSONArray()

      database.withTransaction {
        val oldToNewBookId = mutableMapOf<Long, Long>()

        if (mode == RestoreMode.REPLACE_ALL) {
          dao.deleteAllHighlights()
          dao.deleteAllBookmarks()
          dao.deleteAllChapters()
          dao.deleteAllBooks()
          dao.deleteAllReadingSessions()
        }

        val existingBooksByKey = if (mode == RestoreMode.MERGE) {
          dao.getAllBooksOnce().associateBy { bookKey(it.title, it.author) }
        } else emptyMap()

        for (i in 0 until booksArr.length()) {
          val obj = booksArr.optJSONObject(i) ?: continue
          val oldId = obj.optLong("id", 0L)
          val title = obj.optString("title", "未命名书籍")
          val author = obj.optString("author", "佚名")

          val existingMatch = existingBooksByKey[bookKey(title, author)]
          if (mode == RestoreMode.MERGE && existingMatch != null) {
            if (oldId != 0L) oldToNewBookId[oldId] = existingMatch.id
            continue
          }

          val coverBytes = obj.optString("coverArchivePath", "")
            .takeIf { it.isNotBlank() }
            ?.let { safeRelativeEntryPath(it) }
            ?.let { resolveSafeChild(stageDir, it) }
            ?.takeIf { it.exists() && it.isFile }
            ?.let { readFileBytesBounded(it, MAX_COVER_IMAGE_BYTES, "封面图片") }
            ?.let { sanitizeRestoredImageBytes(it, MAX_RESTORED_COVER_DIM_PX) }

          val newBookId = dao.insertBook(
            BookEntity(
              id = 0L,
              title = title,
              author = author,
              format = obj.optString("format", "TXT"),
              coverColorHex = obj.optString("coverColorHex", "#4F46E5"),
              coverPattern = obj.optString("coverPattern", "MINIMAL"),
              coverImageData = coverBytes,
              totalCharacters = obj.optInt("totalCharacters", 0),
              currentChapterIndex = obj.optInt("currentChapterIndex", 0),
              currentScrollOffset = obj.optInt("currentScrollOffset", 0),
              createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
              lastReadAt = obj.optLong("lastReadAt", System.currentTimeMillis()),
              category = obj.optString("category", "已导入"),
              isFavorite = obj.optBoolean("isFavorite", false),
              isPinned = obj.optBoolean("isPinned", false)
            )
          )
          if (oldId != 0L) oldToNewBookId[oldId] = newBookId
          insertedBooksCount++

          val chaptersPath = obj.optString("chaptersArchivePath", "")
            .takeIf { it.isNotBlank() }
            ?.let { safeRelativeEntryPath(it) }
            ?.let { resolveSafeChild(stageDir, it) }

          if (chaptersPath != null && chaptersPath.exists() && chaptersPath.isFile) {
            val chArr = JSONArray(readFileTextBounded(chaptersPath, MAX_CHAPTERS_JSON_BYTES, "章节数据文件"))
            val chapterEntities = ArrayList<ChapterEntity>(chArr.length())
            for (cIdx in 0 until chArr.length()) {
              val chObj = chArr.optJSONObject(cIdx) ?: continue
              val rawContent = chObj.optString("content", "")
              val imgRemapped = ChapterContentEngine.rewriteImagePathsOrDrop(rawContent) { tokenPath ->
                if (tokenPath.startsWith(EPUB_IMAGE_PORTABLE_PREFIX)) {
                  val archiveKey = tokenPath.removePrefix(EPUB_IMAGE_PORTABLE_PREFIX)
                  val restoredPath = restoredEpubImageMap[archiveKey] ?: return@rewriteImagePathsOrDrop null
                  ChapterContentEngine.resolveConfinedFile(restoredPath, epubImagesRoot)?.path
                } else {
                  null
                }
              }
              val remappedContent = ChapterContentEngine.rewritePdfPathsOrDrop(imgRemapped) { tokenPath ->
                if (tokenPath.startsWith(EPUB_IMAGE_PORTABLE_PREFIX)) {
                  val archiveKey = tokenPath.removePrefix(EPUB_IMAGE_PORTABLE_PREFIX)
                  val restoredPath = restoredPdfMap[archiveKey] ?: return@rewritePdfPathsOrDrop null
                  ChapterContentEngine.resolveConfinedFile(restoredPath, pdfBooksRoot)?.path
                } else {
                  null
                }
              }
              chapterEntities.add(
                ChapterEntity(
                  id = 0L,
                  bookId = newBookId,
                  chapterIndex = chObj.optInt("chapterIndex", cIdx),
                  title = chObj.optString("title", "第 ${cIdx + 1} 章"),
                  content = remappedContent,
                  characterCount = chObj.optInt(
                    "characterCount",
                    ChapterContentEngine.stripImageMarkers(remappedContent).length
                  )
                )
              )
            }
            if (chapterEntities.isNotEmpty()) {
              dao.insertChapters(chapterEntities)
              insertedChaptersCount += chapterEntities.size
            }
          }
        }

        // Restore bookmarks
        val existingBookmarkKeys = if (mode == RestoreMode.MERGE) {
          dao.getAllBookmarksOnce().map { "${it.bookId}|${it.chapterIndex}|${it.scrollOffset}" }.toMutableSet()
        } else mutableSetOf()

        val bookmarksToInsert = mutableListOf<BookmarkEntity>()
        for (i in 0 until bookmarksArr.length()) {
          val obj = bookmarksArr.optJSONObject(i) ?: continue
          val oldBookId = obj.optLong("bookId", 0L)
          val mappedBookId = oldToNewBookId[oldBookId] ?: continue
          val chIdx = obj.optInt("chapterIndex", 0)
          val offset = obj.optInt("scrollOffset", 0)
          val bmKey = "$mappedBookId|$chIdx|$offset"
          if (mode == RestoreMode.MERGE && !existingBookmarkKeys.add(bmKey)) continue

          bookmarksToInsert.add(
            BookmarkEntity(
              id = 0L,
              bookId = mappedBookId,
              chapterIndex = chIdx,
              chapterTitle = obj.optString("chapterTitle", ""),
              snippet = obj.optString("snippet", ""),
              scrollOffset = offset,
              createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
          )
        }
        if (bookmarksToInsert.isNotEmpty()) {
          dao.insertBookmarks(bookmarksToInsert)
          insertedBookmarksCount = bookmarksToInsert.size
        }

        // Restore highlights & reading notes
        val existingHighlightKeys = if (mode == RestoreMode.MERGE) {
          dao.getAllHighlightsOnce()
            .map { "${it.bookId}|${it.chapterIndex}|${it.startOffset}|${it.endOffset}|${it.selectedText}" }
            .toMutableSet()
        } else mutableSetOf()

        val highlightsToInsert = mutableListOf<HighlightEntity>()
        for (i in 0 until highlightsArr.length()) {
          val obj = highlightsArr.optJSONObject(i) ?: continue
          val oldBookId = obj.optLong("bookId", 0L)
          val mappedBookId = oldToNewBookId[oldBookId] ?: continue
          val chIdx = obj.optInt("chapterIndex", 0)
          val startOff = obj.optInt("startOffset", 0)
          val endOff = obj.optInt("endOffset", startOff)
          val selectedText = obj.optString("selectedText", "")
          if (selectedText.isBlank()) continue
          val hlKey = "$mappedBookId|$chIdx|$startOff|$endOff|$selectedText"
          if (mode == RestoreMode.MERGE && !existingHighlightKeys.add(hlKey)) continue
          highlightsToInsert.add(
            HighlightEntity(
              id = 0L,
              bookId = mappedBookId,
              chapterIndex = chIdx,
              chapterTitle = obj.optString("chapterTitle", ""),
              startOffset = startOff,
              endOffset = endOff,
              selectedText = selectedText,
              note = obj.optString("note", ""),
              colorHex = obj.optString("colorHex", "#FDE68A"),
              createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
          )
        }
        if (highlightsToInsert.isNotEmpty()) {
          dao.insertHighlights(highlightsToInsert)
          insertedHighlightsCount = highlightsToInsert.size
        }

        // Restore reading sessions
        val existingSessionKeys = if (mode == RestoreMode.MERGE) {
          dao.getAllReadingSessionsOnce().map { "${it.startTimeMillis}|${it.durationSeconds}" }.toMutableSet()
        } else mutableSetOf()

        val sessionsToInsert = mutableListOf<ReadingSessionEntity>()
        for (i in 0 until sessionsArr.length()) {
          val obj = sessionsArr.optJSONObject(i) ?: continue
          val startMs = obj.optLong("startTimeMillis", 0L)
          val duration = obj.optLong("durationSeconds", 0L)
          val sKey = "$startMs|$duration"
          if (mode == RestoreMode.MERGE && !existingSessionKeys.add(sKey)) continue

          val oldBookId = obj.optLong("bookId", 0L)
          val mappedBookId = oldToNewBookId[oldBookId] ?: 0L
          sessionsToInsert.add(
            ReadingSessionEntity(
              id = 0L,
              bookId = mappedBookId,
              bookTitle = obj.optString("bookTitle", ""),
              startTimeMillis = startMs,
              endTimeMillis = obj.optLong("endTimeMillis", startMs + duration * 1000L),
              durationSeconds = duration,
              charactersRead = obj.optInt("charactersRead", 0)
            )
          )
        }
        if (sessionsToInsert.isNotEmpty()) {
          dao.insertReadingSessions(sessionsToInsert)
          insertedSessionsCount = sessionsToInsert.size
        }
      }

      // 3. Persist restored preferences & profile
      val finalProfile: UserProfile
      val finalSettings: ReaderSettings

      if (mode == RestoreMode.REPLACE_ALL) {
        // Remove orphaned fonts that are not part of the restored snapshot
        fontsDir.listFiles()?.forEach { file ->
          if (file.isFile && file.name !in restoredFontFiles) {
            file.delete()
          }
        }
        if (!restoredWatermark) {
          val wmFile = File(filesDir, "watermark_bg.jpg")
          if (wmFile.exists()) wmFile.delete()
        }
        finalProfile = parsedProfile
        finalSettings = decodeSettings(
          obj = settingsObj,
          restoredFonts = restoredFontEntries,
          restoredWatermarkPath = restoredWatermarkPath,
          fallback = currentSettings
        )
      } else {
        // MERGE mode: keep current preferences & profile, just add any new imported fonts from backup
        val existingIds = currentSettings.customFonts.map { it.id }.toSet()
        val existingPaths = currentSettings.customFonts.map { it.filePath }.toSet()
        val newFonts = restoredFontEntries.filter { it.id !in existingIds && it.filePath !in existingPaths }
        finalProfile = currentProfile
        finalSettings = currentSettings.copy(
          customFonts = currentSettings.customFonts + newFonts,
          customWatermarkPath = currentSettings.customWatermarkPath ?: restoredWatermarkPath
        )
      }

      prefsManager.saveProfile(finalProfile)
      prefsManager.saveSettings(finalSettings)
      CustomFontLoader.clearAll()
      EpubImageCache.clearAll()
      PdfPageBitmapCache.clearAll()
      BookCoverCache.evictAll()

      return BackupRestoreResult(
        mode = mode,
        restoredBooks = insertedBooksCount,
        restoredChapters = insertedChaptersCount,
        restoredBookmarks = insertedBookmarksCount,
        restoredSessions = insertedSessionsCount,
        restoredFonts = restoredFontEntries.size,
        restoredEpubImages = restoredEpubImageMap.size,
        restoredWatermark = restoredWatermark,
        updatedSettings = finalSettings,
        updatedProfile = finalProfile,
        restoredPdfBooks = restoredPdfMap.size,
        restoredHighlights = insertedHighlightsCount
      )
    } finally {
      stageDir.deleteRecursively()
    }
  }

  private suspend fun restoreLegacyJson(
    database: AppDatabase,
    prefsManager: PreferencesManager,
    inputStream: InputStream
  ): BackupRestoreResult {
    val text = readStreamBounded(
      inputStream,
      MAX_LEGACY_JSON_BYTES,
      "旧版 JSON 备份文件体积超出安全限制"
    ).toString(Charsets.UTF_8)
    val root = JSONObject(text)
    if (!APP_SIGNATURE.equals(root.optString("app"), ignoreCase = true)) {
      throw IllegalArgumentException("该 JSON 文件不是 ReaderLife 备份")
    }
    val currentProfile = prefsManager.loadProfile()
    val currentSettings = prefsManager.loadSettings()
    val restoredProfile = decodeProfile(root.optJSONObject("profile"), currentProfile)
    prefsManager.saveProfile(restoredProfile)

    val dao = database.bookDao()
    val existingKeys = dao.getAllReadingSessionsOnce()
      .map { "${it.startTimeMillis}|${it.durationSeconds}" }
      .toMutableSet()

    val sessionsArr = root.optJSONArray("sessions") ?: JSONArray()
    val toInsert = mutableListOf<ReadingSessionEntity>()
    for (i in 0 until sessionsArr.length()) {
      val obj = sessionsArr.optJSONObject(i) ?: continue
      val startMs = obj.optLong("startTimeMillis", 0L)
      val dur = obj.optLong("durationSeconds", 0L)
      if (!existingKeys.add("$startMs|$dur")) continue
      toInsert.add(
        ReadingSessionEntity(
          bookId = 0L,
          bookTitle = obj.optString("bookTitle", ""),
          startTimeMillis = startMs,
          endTimeMillis = obj.optLong("endTimeMillis", startMs + dur * 1000L),
          durationSeconds = dur,
          charactersRead = obj.optInt("charactersRead", 0)
        )
      )
    }
    if (toInsert.isNotEmpty()) {
      dao.insertReadingSessions(toInsert)
    }

    return BackupRestoreResult(
      mode = RestoreMode.MERGE,
      restoredBooks = 0,
      restoredChapters = 0,
      restoredBookmarks = 0,
      restoredSessions = toInsert.size,
      restoredFonts = 0,
      restoredEpubImages = 0,
      restoredWatermark = false,
      updatedSettings = currentSettings,
      updatedProfile = restoredProfile
    )
  }

  private fun decodeProfile(obj: JSONObject?, fallback: UserProfile): UserProfile {
    if (obj == null) return fallback
    return UserProfile(
      nickname = obj.optString("nickname", fallback.nickname).ifBlank { fallback.nickname },
      motto = obj.optString("motto", fallback.motto).ifBlank { fallback.motto },
      avatarSeed = obj.optString("avatarSeed", fallback.avatarSeed),
      dailyGoalMinutes = obj.optInt("dailyGoalMinutes", fallback.dailyGoalMinutes).coerceIn(5, 1440),
      yearlyGoalBooks = obj.optInt("yearlyGoalBooks", fallback.yearlyGoalBooks).coerceIn(1, 9999),
      notificationEnabled = obj.optBoolean("notificationEnabled", fallback.notificationEnabled),
      reminderTime = obj.optString("reminderTime", fallback.reminderTime).ifBlank { "21:00" }
    )
  }

  private fun decodeSettings(
    obj: JSONObject?,
    restoredFonts: List<CustomFontEntry>,
    restoredWatermarkPath: String?,
    fallback: ReaderSettings
  ): ReaderSettings {
    if (obj == null) return fallback.copy(customFonts = restoredFonts, customWatermarkPath = restoredWatermarkPath)

    val appTheme = try {
      AppThemeMode.valueOf(obj.optString("appThemeMode", fallback.appThemeMode.name))
    } catch (_: Exception) {
      fallback.appThemeMode
    }
    val appUiStyle = try {
      AppUiStyle.valueOf(obj.optString("appUiStyle", fallback.appUiStyle.name))
    } catch (_: Exception) {
      fallback.appUiStyle
    }
    val readerTheme = try {
      ReaderTheme.valueOf(obj.optString("theme", fallback.theme.name))
    } catch (_: Exception) {
      fallback.theme
    }
    val pageTurn = try {
      PageTurnMode.valueOf(obj.optString("pageTurnMode", fallback.pageTurnMode.name))
    } catch (_: Exception) {
      fallback.pageTurnMode
    }

    val savedFontId = obj.optString("selectedFontId", SYSTEM_FONT_ID)
    val validFontId = if (savedFontId == SYSTEM_FONT_ID || restoredFonts.any { it.id == savedFontId }) {
      savedFontId
    } else {
      SYSTEM_FONT_ID
    }

    val speakerRules = linkedMapOf<String, String>()
    obj.optJSONObject("speakerColorRules")?.let { rulesJson ->
      val keys = rulesJson.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        speakerRules[k] = rulesJson.optString(k, "#D97706")
      }
    }

    val sliderOverrides = linkedMapOf<String, Float>()
    obj.optJSONObject("sliderMaxOverrides")?.let { ovJson ->
      val keys = ovJson.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = ovJson.optDouble(k, Double.NaN)
        if (!v.isNaN() && v.isFinite()) sliderOverrides[k] = v.toFloat()
      }
    }

    val comicMode = try {
      ComicReadingMode.valueOf(obj.optString("comicReadingMode", fallback.comicReadingMode.name))
    } catch (_: Exception) {
      fallback.comicReadingMode
    }
    val chineseMode = try {
      ChineseConversionMode.valueOf(
        obj.optString("chineseConversionMode", fallback.chineseConversionMode.name)
      )
    } catch (_: Exception) {
      fallback.chineseConversionMode
    }
    val tapZone = try {
      TapZonePreset.valueOf(obj.optString("tapZonePreset", fallback.tapZonePreset.name))
    } catch (_: Exception) {
      fallback.tapZonePreset
    }
    val characterShortcutMode = try {
      CharacterShortcutMode.valueOf(
        obj.optString("characterShortcutMode", fallback.characterShortcutMode.name)
      )
    } catch (_: Exception) {
      fallback.characterShortcutMode
    }
    val groups = mutableListOf<String>()
    obj.optJSONArray("customShelfGroups")?.let { arr ->
      for (i in 0 until arr.length()) {
        val g = arr.optString(i).trim()
        if (g.isNotEmpty() && g !in groups) groups.add(g)
      }
    }

    return ReaderSettings(
      appThemeMode = appTheme,
      appUiStyle = appUiStyle,
      fontSizeSp = obj.optDouble("fontSizeSp", fallback.fontSizeSp.toDouble()).toFloat().coerceIn(10f, 120f),
      fontWeightValue = obj.optInt("fontWeightValue", fallback.fontWeightValue).coerceIn(100, 1000),
      lineHeightFactor = obj.optDouble("lineHeightFactor", fallback.lineHeightFactor.toDouble()).toFloat().coerceIn(1.0f, 6.0f),
      letterSpacingSp = obj.optDouble("letterSpacingSp", fallback.letterSpacingSp.toDouble()).toFloat().coerceIn(0f, 20f),
      marginHorizontalDp = obj.optDouble("marginHorizontalDp", fallback.marginHorizontalDp.toDouble()).toFloat().coerceIn(4f, 120f),
      marginVerticalDp = obj.optDouble("marginVerticalDp", fallback.marginVerticalDp.toDouble()).toFloat().coerceIn(4f, 120f),
      theme = readerTheme,
      customWatermarkPath = restoredWatermarkPath,
      watermarkAlpha = obj.optDouble("watermarkAlpha", fallback.watermarkAlpha.toDouble()).toFloat().coerceIn(0.02f, 1.0f),
      selectedFontId = validFontId,
      customFonts = restoredFonts,
      pageTurnMode = pageTurn,
      dialogueHighlightEnabled = obj.optBoolean("dialogueHighlightEnabled", fallback.dialogueHighlightEnabled),
      dialogueColorHex = obj.optString("dialogueColorHex", fallback.dialogueColorHex),
      cycleSpeakerColors = obj.optBoolean("cycleSpeakerColors", fallback.cycleSpeakerColors),
      speakerColorRules = speakerRules,
      sliderMaxOverrides = sliderOverrides,
      volumeKeyPagingEnabled = obj.optBoolean("volumeKeyPagingEnabled", fallback.volumeKeyPagingEnabled),
      tapToTurnPageEnabled = obj.optBoolean("tapToTurnPageEnabled", fallback.tapToTurnPageEnabled),
      characterShortcutMode = characterShortcutMode,
      paragraphIndentEnabled = obj.optBoolean("paragraphIndentEnabled", fallback.paragraphIndentEnabled),
      paragraphIndentChars = obj.optInt("paragraphIndentChars", fallback.paragraphIndentChars).coerceIn(0, 12),
      paragraphSpacingDp = obj.optDouble("paragraphSpacingDp", fallback.paragraphSpacingDp.toDouble()).toFloat().coerceIn(0f, 48f),
      comicReadingMode = comicMode,
      comicDarkBackground = obj.optBoolean("comicDarkBackground", fallback.comicDarkBackground),
      useSystemBrightness = obj.optBoolean("useSystemBrightness", fallback.useSystemBrightness),
      readerBrightness = obj.optDouble("readerBrightness", fallback.readerBrightness.toDouble()).toFloat().coerceIn(0.02f, 1.0f),
      keepScreenOnMinutes = obj.optInt("keepScreenOnMinutes", fallback.keepScreenOnMinutes),
      fullScreenImmersive = obj.optBoolean("fullScreenImmersive", fallback.fullScreenImmersive),
      showBottomStatusBar = obj.optBoolean("showBottomStatusBar", fallback.showBottomStatusBar),
      showStatusBarTime = obj.optBoolean("showStatusBarTime", fallback.showStatusBarTime),
      showStatusBarBattery = obj.optBoolean("showStatusBarBattery", fallback.showStatusBarBattery),
      showStatusBarPage = obj.optBoolean("showStatusBarPage", fallback.showStatusBarPage),
      showStatusBarProgress = obj.optBoolean("showStatusBarProgress", fallback.showStatusBarProgress),
      chineseConversionMode = chineseMode,
      tapZonePreset = tapZone,
      autoScrollSpeed = obj.optDouble("autoScrollSpeed", fallback.autoScrollSpeed.toDouble()).toFloat().coerceIn(1f, 10f),
      autoPageIntervalSec = obj.optInt("autoPageIntervalSec", fallback.autoPageIntervalSec).coerceIn(2, 30),
      customShelfGroups = groups
    )
  }

  private fun extractZipSafely(inputStream: InputStream, targetDir: File) {
    val canonicalRoot = targetDir.canonicalPath + File.separator
    var entryCount = 0
    var totalBytes = 0L
    val buffer = ByteArray(16 * 1024)

    ZipInputStream(inputStream).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entryCount++
        if (entryCount > MAX_ENTRY_COUNT) {
          throw IllegalArgumentException("备份压缩包文件数量超出安全限制")
        }
        val rawName = entry.name.replace('\\', '/').trim()
        if (rawName.startsWith("/") || rawName.contains('\u0000') || rawName.split('/').any { it == ".." }) {
          throw SecurityException("检测到非法压缩包路径：${entry.name}")
        }
        val safePath = safeRelativeEntryPath(rawName)
        if (safePath != null && !entry.isDirectory) {
          val dest = File(targetDir, safePath)
          if (!dest.canonicalPath.startsWith(canonicalRoot)) {
            throw SecurityException("检测到非法压缩包路径：${entry.name}")
          }
          val entryMaxBytes = maxBytesForArchiveEntry(safePath)
          if (entry.size > entryMaxBytes) {
            throw IllegalArgumentException("备份文件体积超出安全限制：$safePath")
          }
          dest.parentFile?.mkdirs()
          var entryBytes = 0L
          FileOutputStream(dest).use { out ->
            while (true) {
              val len = zis.read(buffer)
              if (len <= 0) break
              entryBytes += len
              if (entryBytes > entryMaxBytes) {
                throw IllegalArgumentException("备份文件体积超出安全限制：$safePath")
              }
              totalBytes += len
              if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                throw IllegalArgumentException("备份包解压体积超出安全限制")
              }
              out.write(buffer, 0, len)
            }
          }
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }
  }

  private fun maxBytesForArchiveEntry(safePath: String): Long = when {
    safePath == "manifest.json" -> MAX_MANIFEST_BYTES.toLong()
    safePath == "preferences.json" -> MAX_PREFERENCES_BYTES.toLong()
    safePath == "library.json" -> MAX_LIBRARY_JSON_BYTES.toLong()
    safePath.startsWith("chapters/") && safePath.endsWith(".json") -> MAX_CHAPTERS_JSON_BYTES.toLong()
    safePath.startsWith("assets/covers/") -> MAX_COVER_IMAGE_BYTES.toLong()
    safePath.startsWith("assets/watermark") -> MAX_WATERMARK_IMAGE_BYTES.toLong()
    safePath.startsWith("assets/fonts/") -> MAX_CUSTOM_FONT_BYTES.toLong()
    else -> MAX_TOTAL_UNCOMPRESSED_BYTES
  }

  /**
   * Validates decoded image bounds for restored covers and watermarks.
   * Rejects extreme decompression bombs (> [MAX_RESTORED_IMAGE_PIXELS]), downsamples oversized
   * decodable images to [maxDimPx], and preserves already-bounded images verbatim.
   */
  internal fun sanitizeRestoredImageBytes(rawBytes: ByteArray, maxDimPx: Int): ByteArray? {
    if (rawBytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    try {
      BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
    } catch (_: OutOfMemoryError) {
      return null
    } catch (_: Throwable) {
      return rawBytes
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      return rawBytes
    }
    val totalPixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
    if (totalPixels > MAX_RESTORED_IMAGE_PIXELS) {
      return null
    }
    if (bounds.outWidth <= maxDimPx && bounds.outHeight <= maxDimPx) {
      return rawBytes
    }

    return try {
      var sampleSize = 1
      while (bounds.outWidth / sampleSize > maxDimPx * 2 ||
        bounds.outHeight / sampleSize > maxDimPx * 2
      ) {
        sampleSize *= 2
      }
      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
      val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
      try {
        val scale = minOf(
          1f,
          maxDimPx.toFloat() / decoded.width.coerceAtLeast(1),
          maxDimPx.toFloat() / decoded.height.coerceAtLeast(1)
        )
        val scaled = if (scale < 1f) {
          Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true
          )
        } else {
          decoded
        }
        try {
          val out = ByteArrayOutputStream()
          scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
          out.toByteArray()
        } finally {
          if (scaled !== decoded) scaled.recycle()
        }
      } finally {
        decoded.recycle()
      }
    } catch (_: Throwable) {
      null
    }
  }

  private fun readFileBytesBounded(file: File, maxBytes: Int, label: String): ByteArray {
    if (file.length() > maxBytes.toLong()) {
      throw IllegalArgumentException("${label}体积超出安全限制")
    }
    return FileInputStream(file).use { input ->
      readStreamBounded(input, maxBytes, "${label}体积超出安全限制")
    }
  }

  private fun readFileTextBounded(file: File, maxBytes: Int, label: String): String {
    return readFileBytesBounded(file, maxBytes, label).toString(Charsets.UTF_8)
  }

  private fun readStreamBounded(
    input: InputStream,
    maxBytes: Int,
    errorMessage: String = "备份文件体积超出安全限制"
  ): ByteArray {
    val chunks = ArrayList<ByteArray>()
    val buf = ByteArray(16 * 1024)
    var total = 0
    while (true) {
      val len = input.read(buf)
      if (len <= 0) break
      total += len
      if (total > maxBytes) throw IllegalArgumentException(errorMessage)
      chunks.add(buf.copyOf(len))
    }
    val result = ByteArray(total)
    var offset = 0
    for (chunk in chunks) {
      System.arraycopy(chunk, 0, result, offset, chunk.size)
      offset += chunk.size
    }
    return result
  }

  private fun safeRelativeEntryPath(raw: String): String? {
    val normalized = raw.replace('\\', '/').trim()
    if (normalized.isEmpty() || normalized.startsWith("/") || normalized.contains('\u0000')) return null
    val segments = normalized.split('/').filter { it.isNotEmpty() && it != "." }
    if (segments.isEmpty() || segments.any { it == ".." }) return null
    return segments.joinToString("/")
  }

  private fun resolveSafeChild(root: File, safeRelativePath: String): File? {
    val canonicalRoot = root.canonicalPath + File.separator
    val target = File(root, safeRelativePath)
    return if (target.canonicalPath.startsWith(canonicalRoot)) target else null
  }

  private fun computeRelativePath(root: File, file: File): String? {
    return try {
      val rootPath = root.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
      val filePath = file.canonicalPath
      if (filePath.startsWith(rootPath)) {
        filePath.removePrefix(rootPath).replace(File.separatorChar, '/')
      } else null
    } catch (_: Exception) {
      null
    }
  }

  private fun sanitizeFileName(raw: String): String {
    return raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "asset.bin" }
  }

  private fun bookKey(title: String, author: String): String {
    return "${title.trim().lowercase()}||${author.trim().lowercase()}"
  }
}
