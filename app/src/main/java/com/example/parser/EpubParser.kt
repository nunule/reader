package com.example.parser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.reader.engine.ChapterContentEngine
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory

object EpubParser {

  private val IMG_TAG_REGEX = Regex("(?is)<img\\b([^>]*)/?>")
  private val SVG_IMAGE_TAG_REGEX = Regex("(?is)<image\\b([^>]*)/?>")
  private val BLOCK_ANCHOR_REGEX = Regex(
    "(?is)<(?:li|p|div|dd|dt|h[1-6])\\b[^>]*>\\s*(?:<span\\b[^>]*>\\s*)*<a\\b([^>]*)>(.*?)</a>(?:\\s*</span>)*\\s*</(?:li|p|div|dd|dt|h[1-6])>"
  )
  private val STANDALONE_ANCHOR_REGEX = Regex("(?is)<a\\b([^>]*)>(.*?)</a>")
  private val BARE_TOC_ANCHOR_REGEX = Regex("(?is)<a\\b([^>]*)>(.*?)</a>(?=\\s*(?:<br\\s*/?>|\\r?\\n|$))")
  private val TOC_NAV_BLOCK_REGEX = Regex(
    "(?is)<nav\\b[^>]*?(?:epub:type|role)\\s*=\\s*[\"'][^\"']*toc[^\"']*[\"'][^>]*>(.*?)</nav>"
  )
  private val FALLBACK_NAV_BLOCK_REGEX = Regex("(?is)<nav\\b[^>]*>(.*?)</nav>")
  private val HREF_PLACEHOLDER_REGEX = Regex("^\\[\\[HREF:([^|\\]]+)\\|([^\\]]+)]]$")
  private val ANCHOR_ID_REGEX = Regex("(?i)\\b(?:id|name)\\s*=\\s*[\"']([^\"']+)[\"']")
  private val BODY_PATTERN = Pattern.compile("<body[^>]*>(.*?)</body>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
  private val OPENING_TAG_PATTERN = Pattern.compile("<[a-zA-Z0-9:_-]+\\b[^>]*>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
  private val ANCHOR_ATTR_PATTERN = Pattern.compile("\\b(?:id|name)\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE)
  private val WHITESPACE_REGEX = Regex("\\s+")
  private val SCRIPT_TAG_REGEX = Regex("(?is)<script[^>]*>.*?</script>")
  private val STYLE_TAG_REGEX = Regex("(?is)<style[^>]*>.*?</style>")
  private val HTML_COMMENT_REGEX = Regex("(?is)<!--.*?-->")
  private val BR_TAG_REGEX = Regex("(?i)<br\\s*/?>")
  private val CLOSE_P_TAG_REGEX = Regex("(?i)</p>")
  private val CLOSE_DIV_TAG_REGEX = Regex("(?i)</div>")
  private val CLOSE_LI_TAG_REGEX = Regex("(?i)</li>")
  private val CLOSE_FIGURE_TAG_REGEX = Regex("(?i)</figure>")
  private val CLOSE_FIGCAPTION_TAG_REGEX = Regex("(?i)</figcaption>")
  private val CLOSE_HEADING_TAG_REGEX = Regex("(?i)</h[1-6]>")
  private val HEADING_TAG_PATTERN = Pattern.compile("<h[1-6][^>]*>(.*?)</h[1-6]>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
  private val CLASS_HEADING_PATTERN = Pattern.compile(
    "<(?:p|div|span)\\b[^>]*class\\s*=\\s*[\"'][^\"']*(?:title|chapter|heading|chap|biaoti|subtitle|part)[^\"']*[\"'][^>]*>(.*?)</(?:p|div|span)>",
    Pattern.CASE_INSENSITIVE or Pattern.DOTALL
  )
  private val TITLE_TAG_PATTERN = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
  private val SNIPPET_LEADING_PUNCT_REGEX = Regex("^[\\s　“\"‘'「『]+")
  private val EPUB_TYPE_ATTR_REGEX = Regex("(?i)epub:type\\s*=\\s*[\"']([^\"']+)[\"']")
  private val GENERIC_FILENAME_TITLE_REGEX = Regex(
    "^(?:part|text|split|sec|section|xhtml|html|page|file|item|index|calibre)[_-]?\\d+(?:[_-]\\d+)?$"
  )
  private val TITLE_KEY_PUNCT_REGEX = Regex("[\\s·\\-—_:：、.．【】\\[\\]《》()（）]")
  private val CDATA_REGEX = Regex("(?s)<!\\[CDATA\\[(.*?)]]>")
  private val CHARSET_HINT_PATTERN = Pattern.compile(
    "encoding=[\"']([^\"']+)[\"']|charset=[\"']?([a-zA-Z0-9_-]+)",
    Pattern.CASE_INSENSITIVE
  )
  private val STRIP_TAGS_REGEX = Regex("<[^>]*>")
  private val ATTR_PATTERN_CACHE = ConcurrentHashMap<String, Pattern>()
  private val HTML_NAMED_ENTITIES: Map<String, String> = hashMapOf(
    "nbsp" to " ",
    "ensp" to " ",
    "emsp" to "　",
    "thinsp" to " ",
    "quot" to "\"",
    "ldquo" to "“",
    "rdquo" to "”",
    "lsquo" to "‘",
    "rsquo" to "’",
    "apos" to "'",
    "lt" to "<",
    "gt" to ">",
    "hellip" to "…",
    "mdash" to "—",
    "ndash" to "–",
    "middot" to "·",
    "bull" to "•",
    "copy" to "©",
    "deg" to "°",
    "times" to "×",
    "amp" to "&"
  )
  private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
  private val TEXT_DOCUMENT_EXTENSIONS = setOf("xml", "opf", "ncx", "xhtml", "html", "htm", "txt")
  private const val MAX_DISK_IMAGE_ENTRIES = 6_000
  private const val MAX_RAW_COVER_FALLBACK_BYTES = 512 * 1024 // 512 KB cap for SQLite CursorWindow safety

  private class EntryIndex(val paths: Set<String>) {
    val byLower: Map<String, String>
    val byFileNameLower: Map<String, String>

    init {
      val lowerMap = HashMap<String, String>(paths.size * 2)
      val fileNameMap = HashMap<String, String>(paths.size * 2)
      for (p in paths) {
        val low = p.lowercase()
        lowerMap.putIfAbsent(low, p)
        val fn = low.substringAfterLast('/')
        if (fn.isNotEmpty()) {
          fileNameMap.putIfAbsent(fn, p)
        }
      }
      byLower = lowerMap
      byFileNameLower = fileNameMap
    }
  }

  private data class TocEntry(
    val title: String,
    val zipPath: String,
    val fragment: String?
  )

  private data class DraftChapter(
    val title: String,
    val content: String,
    val zipPath: String,
    val fragment: String?,
    val anchorIds: Set<String>,
    val isFromToc: Boolean,
    val hasExplicitHeading: Boolean,
    val isFrontOrBackMatter: Boolean,
    val isImageOnly: Boolean
  )

  fun parse(
    inputStream: InputStream,
    filename: String,
    imageOutputDir: File? = null
  ): ParsedBook {
    // Stream EPUB in a single pass:
    // - When imageOutputDir != null, stream all image files straight to disk (0 MB image RAM!)
    //   so 200 MB+ high-resolution comic EPUBs never trigger OutOfMemoryError.
    // - Only small metadata/XML/XHTML documents stay in memory during parsing.
    val textEntries = linkedMapOf<String, ByteArray>()
    val diskImages = linkedMapOf<String, File>()
    val allPaths = linkedSetOf<String>()
    val createdDiskFiles = mutableListOf<File>()
    var imageCounter = 0
    var totalEntries = 0
    var totalInMemoryBytes = 0L
    var totalExtractedBytes = 0L

    val dirExistedBefore = imageOutputDir?.exists() == true
    val canonicalOutputRoot: String? = if (imageOutputDir != null) {
      if (!dirExistedBefore) imageOutputDir.mkdirs()
      imageOutputDir.canonicalPath + File.separator
    } else null

    val buffer = ByteArray(ParserLimits.DEFAULT_BUFFER_SIZE)

    fun accountExtractedBytes(delta: Int) {
      if (delta <= 0) return
      totalExtractedBytes += delta
      if (totalExtractedBytes > ParserLimits.MAX_TOTAL_EXTRACTED_BYTES) {
        throw IllegalArgumentException("EPUB 解压体积超出安全限制")
      }
    }

    fun accountInMemoryBytes(delta: Int) {
      if (delta <= 0) return
      totalInMemoryBytes += delta
      if (totalInMemoryBytes > ParserLimits.MAX_TOTAL_IN_MEMORY_BYTES) {
        throw IllegalArgumentException("EPUB 文本或内存资源体积超出安全限制")
      }
      accountExtractedBytes(delta)
    }

    fun writeStreamToDiskImage(zipPath: String, extHint: String, prefixBytes: ByteArray?, prefixLen: Int, zis: ZipInputStream) {
      val outDir = imageOutputDir ?: return
      val rootPrefix = canonicalOutputRoot ?: return
      if (diskImages.size >= MAX_DISK_IMAGE_ENTRIES) {
        throw IllegalArgumentException("EPUB 内嵌图片数量超出上限（最多 $MAX_DISK_IMAGE_ENTRIES 张）")
      }
      val safeExt = sanitizeImageExt(extHint, prefixBytes ?: ByteArray(0), prefixLen)
      val outFile = File(outDir, "img_${imageCounter++}.$safeExt")
      if (!outFile.canonicalPath.startsWith(rootPrefix)) {
        throw SecurityException("检测到非法图片输出路径：${outFile.name}")
      }
      createdDiskFiles.add(outFile)
      val written = try {
        FileOutputStream(outFile).use { fos ->
          if (prefixBytes != null && prefixLen > 0) {
            if (prefixLen.toLong() > ParserLimits.MAX_SINGLE_IMAGE_BYTES) {
              throw IllegalArgumentException("EPUB 单张图片体积超出安全限制（最大 ${ParserLimits.MAX_SINGLE_IMAGE_BYTES / (1024L * 1024L)} MB）")
            }
            accountExtractedBytes(prefixLen)
            fos.write(prefixBytes, 0, prefixLen)
          }
          ParserLimits.copyStreamBoundedOrThrow(
            inputStream = zis,
            outputStream = fos,
            maxBytes = ParserLimits.MAX_SINGLE_IMAGE_BYTES,
            limitErrorMessage = "EPUB 单张图片体积超出安全限制（最大 ${ParserLimits.MAX_SINGLE_IMAGE_BYTES / (1024L * 1024L)} MB）",
            buffer = buffer,
            initialBytes = prefixLen.coerceAtLeast(0).toLong(),
            onBytesRead = ::accountExtractedBytes
          )
        }
      } catch (t: Throwable) {
        outFile.delete()
        throw t
      }
      if (written > 0L) {
        diskImages[zipPath] = outFile
        allPaths.add(zipPath)
      } else {
        outFile.delete()
        createdDiskFiles.remove(outFile)
      }
    }

    try {
      ZipInputStream(BufferedInputStream(inputStream, 64 * 1024)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          totalEntries++
          if (totalEntries > ParserLimits.MAX_TOTAL_ZIP_ENTRIES) {
            throw IllegalArgumentException("EPUB 压缩包条目数量超出安全限制（最多 ${ParserLimits.MAX_TOTAL_ZIP_ENTRIES} 个条目）")
          }

          var consumedEntry = false
          if (!entry.isDirectory) {
            val rawName = entry.name.replace("\\", "/").trim()
            val segments = rawName.split('/').filter { it.isNotEmpty() && it != "." }
            val isTraversal = rawName.startsWith("/") || rawName.contains('\u0000') || segments.any { it == ".." }
            if (isTraversal) {
              throw SecurityException("检测到非法 EPUB 压缩包路径：${entry.name}")
            }
            val isHiddenMacMeta = segments.any { it.startsWith("__MACOSX") || it.startsWith("._") }
            val cleanPath = segments.joinToString("/")
            if (!isHiddenMacMeta && cleanPath.isNotEmpty()) {
              val fileName = segments.lastOrNull().orEmpty()
              val ext = fileName.substringAfterLast('.', "").lowercase()
              val isTextDoc = ext in TEXT_DOCUMENT_EXTENSIONS || cleanPath.equals("META-INF/container.xml", ignoreCase = true)

              when {
                imageOutputDir != null && ext in IMAGE_EXTENSIONS -> {
                  writeStreamToDiskImage(cleanPath, ext, null, 0, zis)
                  consumedEntry = true
                }
                isTextDoc -> {
                  val data = ParserLimits.readStreamBoundedOrThrow(
                    inputStream = zis,
                    maxBytes = ParserLimits.MAX_SINGLE_TEXT_ENTRY_BYTES,
                    limitErrorMessage = "EPUB 单个文本条目体积超出安全限制（最大 ${ParserLimits.MAX_SINGLE_TEXT_ENTRY_BYTES / (1024 * 1024)} MB）",
                    buffer = buffer,
                    onBytesRead = ::accountInMemoryBytes
                  )
                  consumedEntry = true
                  textEntries[cleanPath] = data
                  allPaths.add(cleanPath)
                }
                imageOutputDir == null && ext in IMAGE_EXTENSIONS -> {
                  val data = ParserLimits.readStreamBoundedOrThrow(
                    inputStream = zis,
                    maxBytes = ParserLimits.MAX_IN_MEMORY_IMAGE_BYTES,
                    limitErrorMessage = "EPUB 单张内存图片体积超出安全限制（最大 ${ParserLimits.MAX_IN_MEMORY_IMAGE_BYTES / (1024 * 1024)} MB）",
                    buffer = buffer,
                    onBytesRead = ::accountInMemoryBytes
                  )
                  consumedEntry = true
                  textEntries[cleanPath] = data
                  allPaths.add(cleanPath)
                }
                imageOutputDir != null && ext.isEmpty() -> {
                  // Rare EPUBs store image entries without a file extension; sniff magic header
                  val header = ByteArray(16)
                  val headRead = readHeaderBytes(zis, header)
                  val detected = detectImageExtFromMagic(header, headRead)
                  if (detected != null) {
                    writeStreamToDiskImage(cleanPath, detected, header, headRead, zis)
                    consumedEntry = true
                  } else if (headRead > 0) {
                    accountExtractedBytes(headRead)
                  }
                }
                else -> {
                  // Skip non-essential bulky assets (CSS/fonts/audio/video) without loading into RAM
                }
              }
            }
          }
          if (!consumedEntry) {
            ParserLimits.drainStreamBoundedOrThrow(
              inputStream = zis,
              maxBytes = ParserLimits.MAX_TOTAL_EXTRACTED_BYTES,
              limitErrorMessage = "EPUB 解压体积超出安全限制",
              buffer = buffer,
              onBytesRead = ::accountExtractedBytes
            )
          }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }
    } catch (t: Throwable) {
      createdDiskFiles.forEach { it.delete() }
      if (imageOutputDir != null && !dirExistedBefore) {
        imageOutputDir.deleteRecursively()
      }
      throw t
    }

    val entryIndex = EntryIndex(allPaths)

    // 1. Locate OPF file path from META-INF/container.xml
    var opfPath = "OEBPS/content.opf"
    val containerData = textEntries["META-INF/container.xml"]
      ?: textEntries.entries.firstOrNull { it.key.equals("META-INF/container.xml", ignoreCase = true) }?.value
    if (containerData != null) {
      val containerXml = decodeBytes(containerData)
      val opfMatcher = Pattern.compile("full-path=[\"']([^\"']+\\.opf)[\"']", Pattern.CASE_INSENSITIVE).matcher(containerXml)
      if (opfMatcher.find()) {
        opfPath = decodeHref(opfMatcher.group(1) ?: opfPath)
      }
    } else {
      val foundOpf = textEntries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
      if (foundOpf != null) {
        opfPath = foundOpf
      }
    }

    val opfEntry = textEntries[opfPath]?.let { opfPath to it }
      ?: textEntries.entries.firstOrNull { it.key.endsWith(".opf", ignoreCase = true) }?.let { it.key to it.value }
    val resolvedOpfPath = opfEntry?.first ?: opfPath
    val opfData = opfEntry?.second
    val baseDir = if (resolvedOpfPath.contains("/")) resolvedOpfPath.substringBeforeLast("/") + "/" else ""

    var title = filename.substringBeforeLast(".")
    var author = "佚名"
    var coverZipPath: String? = null
    val manifest = mutableMapOf<String, String>() // id -> href
    val manifestMediaTypes = mutableMapOf<String, String>() // id -> media-type
    var epub3CoverId: String? = null
    var epub3NavId: String? = null
    var spineTocAttrId: String? = null
    var isFixedLayoutOpf = false
    val spine = mutableListOf<String>() // list of itemref idref

    if (opfData != null) {
      val opfContent = decodeBytes(opfData)

      // Title
      val titleMatcher = Pattern.compile("<dc:title[^>]*>(.*?)</dc:title>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL).matcher(opfContent)
      if (titleMatcher.find()) {
        val t = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(titleMatcher.group(1) ?: ""))))
        if (t.isNotBlank()) title = t
      }

      // Author
      val authorMatcher = Pattern.compile("<dc:creator[^>]*>(.*?)</dc:creator>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL).matcher(opfContent)
      if (authorMatcher.find()) {
        val a = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(authorMatcher.group(1) ?: ""))))
        if (a.isNotBlank()) author = a
      }

      // Detect EPUB 3 Fixed-Layout / Comic metadata
      isFixedLayoutOpf = Regex("(?is)<meta\\b[^>]*property\\s*=\\s*[\"']rendition:layout[\"'][^>]*>\\s*pre-paginated\\s*</meta>")
        .containsMatchIn(opfContent) ||
        Regex("(?is)<meta\\b[^>]*name\\s*=\\s*[\"']fixed-layout[\"'][^>]*content\\s*=\\s*[\"']true[\"']")
          .containsMatchIn(opfContent) ||
        Regex("(?is)<meta\\b[^>]*name\\s*=\\s*[\"']book-type[\"'][^>]*content\\s*=\\s*[\"']comic[\"']")
          .containsMatchIn(opfContent)

      // Parse all <item ...> tags robustly regardless of attribute order
      val itemTagMatcher = Pattern.compile("<item\\s+([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(opfContent)
      while (itemTagMatcher.find()) {
        val attrs = itemTagMatcher.group(1) ?: continue
        val id = extractAttr(attrs, "id") ?: continue
        val href = extractAttr(attrs, "href") ?: continue
        val mediaType = extractAttr(attrs, "media-type") ?: ""
        val properties = extractAttr(attrs, "properties") ?: ""
        manifest[id] = href
        manifestMediaTypes[id] = mediaType
        val propTokens = properties.split(Regex("\\s+"))
        if (propTokens.any { it.equals("cover-image", ignoreCase = true) }) {
          epub3CoverId = id
        }
        if (propTokens.any { it.equals("nav", ignoreCase = true) }) {
          epub3NavId = id
        }
      }

      // EPUB 2 <meta name="cover" content="cover-id"/>
      var epub2CoverId: String? = null
      val metaTagMatcher = Pattern.compile("<meta\\s+([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(opfContent)
      while (metaTagMatcher.find()) {
        val attrs = metaTagMatcher.group(1) ?: continue
        val name = extractAttr(attrs, "name")
        if (name.equals("cover", ignoreCase = true)) {
          epub2CoverId = extractAttr(attrs, "content")
          break
        }
      }

      // <spine toc="ncx">
      val spineOpenMatcher = Pattern.compile("<spine\\b([^>]*)>", Pattern.CASE_INSENSITIVE).matcher(opfContent)
      if (spineOpenMatcher.find()) {
        spineTocAttrId = extractAttr(spineOpenMatcher.group(1) ?: "", "toc")
      }

      // Spine itemrefs
      val spineMatcher = Pattern.compile("<itemref\\s+[^>]*idref=[\"']([^\"']+)[\"'][^>]*>", Pattern.CASE_INSENSITIVE).matcher(opfContent)
      while (spineMatcher.find()) {
        val idref = spineMatcher.group(1)
        if (idref != null) spine.add(idref)
      }

      // Resolve cover image: prefer EPUB 3 cover-image, then EPUB 2 meta cover, then heuristic id match
      val coverId = epub3CoverId
        ?: epub2CoverId
        ?: manifest.keys.firstOrNull { id ->
          val type = manifestMediaTypes[id] ?: ""
          id.contains("cover", ignoreCase = true) && type.startsWith("image/", ignoreCase = true)
        }
        ?: manifest.keys.firstOrNull {
          it.contains("cover", ignoreCase = true) && !it.endsWith("html", ignoreCase = true) && !it.endsWith("xhtml", ignoreCase = true)
        }

      if (coverId != null) {
        val coverHref = manifest[coverId]
        if (coverHref != null) {
          coverZipPath = resolveEntryPath(entryIndex, baseDir, coverHref)
        }
      }
    }

    if (coverZipPath == null) {
      coverZipPath = allPaths.firstOrNull { path ->
        val ext = path.substringAfterLast('.', "").lowercase()
        (ext in IMAGE_EXTENSIONS || diskImages.containsKey(path)) &&
          path.substringAfterLast('/').contains("cover", ignoreCase = true)
      }
    }

    var coverBytes: ByteArray? = coverZipPath?.let { path ->
      diskImages[path]?.let { buildCoverThumbnailFromFile(it) }
        ?: textEntries[path]?.let { buildCoverThumbnailFromBytes(it) }
    }

    // 2. Parse authoritative Table of Contents from EPUB 3 nav.xhtml AND/OR EPUB 2 toc.ncx
    val navZipPath = epub3NavId?.let { manifest[it] }
      ?.let { resolveEntryPath(entryIndex, baseDir, it) }
      ?: textEntries.keys.firstOrNull {
        val fn = it.substringAfterLast('/').lowercase()
        fn == "nav.xhtml" || fn == "nav.html"
      }
    val epub3Toc = if (navZipPath != null) {
      val navBytes = textEntries[navZipPath]
      if (navBytes != null) {
        val navDir = if (navZipPath.contains("/")) navZipPath.substringBeforeLast("/") + "/" else ""
        parseEpub3NavToc(decodeBytes(navBytes), navDir, entryIndex)
      } else emptyList()
    } else emptyList()

    val ncxHref = spineTocAttrId?.let { manifest[it] }
      ?: manifest.entries.firstOrNull { (id, href) ->
        (manifestMediaTypes[id] ?: "").contains("dtbncx", ignoreCase = true) ||
          href.endsWith(".ncx", ignoreCase = true)
      }?.value
    val ncxZipPath = ncxHref?.let { resolveEntryPath(entryIndex, baseDir, it) }
      ?: textEntries.keys.firstOrNull { it.endsWith(".ncx", ignoreCase = true) }
    val epub2Toc = if (ncxZipPath != null) {
      val ncxBytes = textEntries[ncxZipPath]
      if (ncxBytes != null) {
        val ncxDir = if (ncxZipPath.contains("/")) ncxZipPath.substringBeforeLast("/") + "/" else ""
        parseNcxToc(decodeBytes(ncxBytes), ncxDir, entryIndex)
      } else emptyList()
    } else emptyList()

    val tocEntries = deduplicateTocEntries(chooseBestToc(epub3Toc, epub2Toc))
    val tocByPath = linkedMapOf<String, MutableList<TocEntry>>()
    tocEntries.forEach { entry ->
      tocByPath.getOrPut(entry.zipPath.lowercase()) { mutableListOf() }.add(entry)
    }

    // Deduplicated image reference tracker (zero RAM retention when imageOutputDir != null)
    val savedPathByKey = mutableMapOf<String, String>()
    val extractedImages = linkedMapOf<String, ByteArray>() // Only populated when imageOutputDir == null
    val referencedImagePaths = linkedSetOf<String>()
    val referencedDiskFiles = hashSetOf<File>()
    var firstReferencedDiskFile: File? = null

    fun persistInlineImageBytes(logicalKey: String, bytes: ByteArray, extHint: String): String {
      savedPathByKey[logicalKey]?.let { return it }
      val safeExt = sanitizeImageExt(extHint, bytes, bytes.size)
      val tokenPath = if (imageOutputDir != null) {
        val outFile = File(imageOutputDir, "img_${imageCounter++}.$safeExt")
        if (canonicalOutputRoot == null || !outFile.canonicalPath.startsWith(canonicalOutputRoot)) {
          throw SecurityException("检测到非法图片输出路径：${outFile.name}")
        }
        FileOutputStream(outFile).use { it.write(bytes) }
        referencedDiskFiles.add(outFile)
        if (firstReferencedDiskFile == null) firstReferencedDiskFile = outFile
        outFile.absolutePath
      } else {
        val key = "epub://$logicalKey"
        extractedImages[key] = bytes
        key
      }
      savedPathByKey[logicalKey] = tokenPath
      referencedImagePaths.add(tokenPath)
      return tokenPath
    }

    fun registerDiskImage(zipPath: String, file: File): String {
      savedPathByKey[zipPath]?.let { return it }
      val absPath = file.absolutePath
      savedPathByKey[zipPath] = absPath
      referencedDiskFiles.add(file)
      referencedImagePaths.add(absPath)
      if (firstReferencedDiskFile == null) firstReferencedDiskFile = file
      return absPath
    }

    fun resolveImageToken(rawSrc: String, chapterDir: String, altText: String): String? {
      val cleanedSrc = htmlUnescape(rawSrc).trim()
      if (cleanedSrc.isEmpty()) return null

      // Case 1: Inline base64 data URI (e.g. data:image/png;base64,...)
      if (cleanedSrc.startsWith("data:image/", ignoreCase = true)) {
        val commaIdx = cleanedSrc.indexOf(',')
        if (commaIdx > 0 && commaIdx < cleanedSrc.length - 1) {
          val meta = cleanedSrc.substring(0, commaIdx)
          val extHint = meta.substringAfter("data:image/").substringBefore(';').lowercase()
          val payload = cleanedSrc.substring(commaIdx + 1)
          return try {
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            val key = "data_uri_${bytes.contentHashCode()}"
            val savedPath = persistInlineImageBytes(key, bytes, extHint)
            ChapterContentEngine.buildImageMarker(savedPath, altText)
          } catch (_: Exception) {
            null
          }
        }
        return null
      }

      if (cleanedSrc.startsWith("http://", ignoreCase = true) ||
        cleanedSrc.startsWith("https://", ignoreCase = true)
      ) {
        return null
      }

      val zipPath = resolveEntryPath(entryIndex, chapterDir, cleanedSrc)
        ?: resolveEntryPath(entryIndex, baseDir, cleanedSrc)
        ?: return null

      val extHint = zipPath.substringAfterLast('.', "").lowercase()
      if (extHint == "svg") return null

      // Streaming disk path (0 bytes copied or allocated in RAM!)
      diskImages[zipPath]?.let { diskFile ->
        val savedPath = registerDiskImage(zipPath, diskFile)
        return ChapterContentEngine.buildImageMarker(savedPath, altText)
      }

      // In-memory path (imageOutputDir == null)
      val bytes = textEntries[zipPath] ?: return null
      if (bytes.isEmpty()) return null
      val savedPath = persistInlineImageBytes(zipPath, bytes, extHint)
      return ChapterContentEngine.buildImageMarker(savedPath, altText)
    }

    fun resolveInternalHrefToken(rawHref: String, chapterDir: String, currentZipPath: String, label: String): String? {
      val cleanLabel = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(label))))
      if (cleanLabel.isBlank() || cleanLabel.length > 90) return null
      val unescaped = htmlUnescape(rawHref).trim()
      if (unescaped.isEmpty() ||
        unescaped.startsWith("http://", true) ||
        unescaped.startsWith("https://", true) ||
        unescaped.startsWith("mailto:", true) ||
        unescaped.startsWith("javascript:", true)
      ) {
        return null
      }
      val hashIdx = unescaped.indexOf('#')
      val pathPart = if (hashIdx >= 0) unescaped.substring(0, hashIdx) else unescaped
      val fragment = if (hashIdx >= 0 && hashIdx < unescaped.length - 1) {
        unescaped.substring(hashIdx + 1).trim().ifEmpty { null }
      } else null

      val targetZipPath = if (pathPart.isBlank()) {
        currentZipPath
      } else {
        resolveEntryPath(entryIndex, chapterDir, pathPart)
          ?: resolveEntryPath(entryIndex, baseDir, pathPart)
          ?: return null
      }
      val safeTarget = if (fragment != null) "$targetZipPath#$fragment" else targetZipPath
      val safeLabel = cleanLabel.replace("]", "").replace("|", " ").trim()
      return "[[HREF:$safeTarget|$safeLabel]]"
    }

    // 3. Parse chapters from spine (with TOC matching, anchor splitting, and continuation merging)
    val draftChapters = mutableListOf<DraftChapter>()
    val processedZipPaths = mutableSetOf<String>()
    var untitledImagePageCounter = 0

    fun processDirectImageSpineItem(imageZipPath: String) {
      val extHint = imageZipPath.substringAfterLast('.', "").lowercase()
      if (extHint == "svg") return
      val savedPath = diskImages[imageZipPath]?.let { registerDiskImage(imageZipPath, it) }
        ?: textEntries[imageZipPath]?.takeIf { it.isNotEmpty() }?.let { persistInlineImageBytes(imageZipPath, it, extHint) }
        ?: return
      val marker = ChapterContentEngine.buildImageMarker(savedPath, "")
      val fileToc = tocByPath[imageZipPath.lowercase()].orEmpty()
      val tocTitle = fileToc.firstOrNull { it.title.isNotBlank() }?.title
      untitledImagePageCounter++
      val resolvedTitle = tocTitle ?: when {
        imageZipPath.contains("cover", ignoreCase = true) -> "封面"
        else -> "第 $untitledImagePageCounter 页"
      }
      draftChapters.add(
        DraftChapter(
          title = resolvedTitle,
          content = marker,
          zipPath = imageZipPath,
          fragment = null,
          anchorIds = emptySet(),
          isFromToc = tocTitle != null,
          hasExplicitHeading = tocTitle != null,
          isFrontOrBackMatter = imageZipPath.contains("cover", ignoreCase = true),
          isImageOnly = true
        )
      )
    }

    fun processHtmlDocument(chapterZipPath: String, htmlBytes: ByteArray, allowSkipTocPage: Boolean) {
      val fileToc = tocByPath[chapterZipPath.lowercase()].orEmpty()

      // Skip standalone EPUB 3 nav.xhtml document if it is purely an auxiliary TOC not itself listed in TOC
      if (allowSkipTocPage &&
        navZipPath != null &&
        chapterZipPath.equals(navZipPath, ignoreCase = true) &&
        tocEntries.isNotEmpty() &&
        fileToc.isEmpty()
      ) {
        return
      }
      val chapterDir = if (chapterZipPath.contains("/")) chapterZipPath.substringBeforeLast("/") + "/" else ""
      val html = decodeBytes(htmlBytes)

      // Skip auxiliary EPUB 2 pure-link HTML TOC pages ONLY when they are NOT explicitly listed in toc.ncx
      if (allowSkipTocPage && fileToc.isEmpty() && isLikelyStandaloneTocHtml(chapterZipPath, html)) {
        return
      }

      val extracted = extractChaptersFromDocument(
        html = html,
        chapterZipPath = chapterZipPath,
        bookTitle = title,
        tocEntries = fileToc,
        hasGlobalToc = tocEntries.isNotEmpty(),
        chapterIndexHint = draftChapters.size + 1,
        nextImagePageIndex = { ++untitledImagePageCounter },
        resolveImage = { src, alt -> resolveImageToken(src, chapterDir, alt) },
        resolveHref = { href, label -> resolveInternalHrefToken(href, chapterDir, chapterZipPath, label) }
      )

      for (draft in extracted) {
        // Merge unlabeled Calibre / split continuation XHTML fragments into previous chapter instead of
        // spawning bogus "第 N 章" entries in the TOC!
        if (shouldMergeContinuationIntoPrevious(draft, draftChapters, hasGlobalToc = tocEntries.isNotEmpty())) {
          val prev = draftChapters.removeAt(draftChapters.lastIndex)
          draftChapters.add(
            prev.copy(
              content = prev.content + "\n\n" + draft.content,
              anchorIds = prev.anchorIds + draft.anchorIds
            )
          )
        } else {
          draftChapters.add(draft)
        }
      }
    }

    val allowSkipTocInSpine = spine.size > 1
    for (idref in spine) {
      val href = manifest[idref] ?: continue
      val mediaType = manifestMediaTypes[idref] ?: ""
      val chapterZipPath = resolveEntryPath(entryIndex, baseDir, href) ?: continue
      if (!processedZipPaths.add(chapterZipPath.lowercase())) continue
      val ext = chapterZipPath.substringAfterLast('.', "").lowercase()
      if (mediaType.startsWith("image/", ignoreCase = true) || ext in IMAGE_EXTENSIONS || diskImages.containsKey(chapterZipPath)) {
        processDirectImageSpineItem(chapterZipPath)
      } else {
        val htmlBytes = textEntries[chapterZipPath] ?: continue
        processHtmlDocument(chapterZipPath, htmlBytes, allowSkipTocPage = allowSkipTocInSpine)
      }
    }

    // Fallback: If spine was empty, iterate TOC-referenced HTML files first, then remaining HTML files
    if (draftChapters.isEmpty()) {
      val orderedPaths = linkedSetOf<String>()
      tocEntries.forEach { orderedPaths.add(it.zipPath) }
      textEntries.keys.filter {
        it.endsWith(".html", true) || it.endsWith(".xhtml", true) || it.endsWith(".htm", true)
      }.sorted().forEach { orderedPaths.add(it) }

      val allowSkipFallback = orderedPaths.size > 1
      for (key in orderedPaths) {
        if (!processedZipPaths.add(key.lowercase())) continue
        val htmlBytes = textEntries[key] ?: continue
        processHtmlDocument(key, htmlBytes, allowSkipTocPage = allowSkipFallback)
      }
    }

    // Fallback for image-only comic EPUBs whose images aren't wrapped in HTML
    if (draftChapters.isEmpty()) {
      val imageKeys = (diskImages.keys + textEntries.keys.filter { key ->
        key.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
      }).distinct().sorted()
      imageKeys.forEach { key ->
        processDirectImageSpineItem(key)
      }
    }

    // Smart fallback: If an EPUB stuffed the entire novel into 1 giant XHTML file with no TOC entries,
    // use TxtParser's chapter recognizer to split it cleanly (when no inline images/links would be disturbed).
    val finalChapters: List<ParsedChapter> = if (draftChapters.size == 1 && tocEntries.isEmpty()) {
      val sole = draftChapters.first()
      if (sole.content.length > 3000 &&
        !ChapterContentEngine.hasImageBlocks(sole.content) &&
        !sole.content.contains("[[HREF:")
      ) {
        val split = TxtParser.splitTextIntoChapters(sole.content)
        if (split.size >= 2) split else listOf(ParsedChapter(sole.title, sole.content))
      } else {
        resolveInternalLinksInDrafts(draftChapters)
      }
    } else {
      resolveInternalLinksInDrafts(draftChapters)
    }

    val safeChapters = finalChapters.ifEmpty {
      listOf(ParsedChapter("正文", "（未能从 EPUB 提取到可读文本）"))
    }

    val totalImageCount = referencedImagePaths.size

    // 4. Detect Comic EPUBs (fixed-layout / image-dominant)
    val isComicEpub = detectComicEpub(
      isFixedLayoutOpf = isFixedLayoutOpf,
      chapters = safeChapters,
      extractedImageCount = totalImageCount
    )

    // Normalize untitled image-only page names to crisp "第 N 页" for comic EPUBs
    val normalizedChapters = if (isComicEpub) {
      var pageCounter = 0
      safeChapters.map { ch ->
        val plainText = ChapterContentEngine.stripImageMarkers(ch.content)
        val isGenericTitle = ch.title == "插图" || ch.title.startsWith("未命名")
        if (isGenericTitle && ChapterContentEngine.hasImageBlocks(ch.content) && plainText.isBlank()) {
          pageCounter++
          ch.copy(title = "第 $pageCounter 页")
        } else {
          if (ChapterContentEngine.hasImageBlocks(ch.content)) pageCounter++
          ch
        }
      }
    } else {
      safeChapters
    }

    // If comic EPUB lacked explicit cover metadata, generate thumbnail from its first comic page image
    if (coverBytes == null && isComicEpub) {
      coverBytes = firstReferencedDiskFile?.let { buildCoverThumbnailFromFile(it) }
        ?: extractedImages.values.firstOrNull()?.let { buildCoverThumbnailFromBytes(it) }
    }

    // Clean up any unreferenced extracted disk images (e.g. unused cover/icon duplicates)
    if (imageOutputDir != null && diskImages.isNotEmpty()) {
      for (file in diskImages.values) {
        if (file !in referencedDiskFiles) {
          file.delete()
        }
      }
    }

    return ParsedBook(
      title = title,
      author = author,
      format = if (isComicEpub) "EPUB_COMIC" else "EPUB",
      coverImageData = coverBytes,
      chapters = normalizedChapters,
      extractedImages = extractedImages,
      category = if (isComicEpub) "漫画" else "已导入",
      extractedImageCount = totalImageCount
    )
  }

  private fun detectComicEpub(
    isFixedLayoutOpf: Boolean,
    chapters: List<ParsedChapter>,
    extractedImageCount: Int
  ): Boolean {
    if (extractedImageCount == 0) return false
    if (isFixedLayoutOpf && extractedImageCount >= 2) return true
    if (extractedImageCount < 3 || chapters.isEmpty()) return false

    var imageDominantChapters = 0
    var totalPlainChars = 0
    for (ch in chapters) {
      val imgCount = ChapterContentEngine.extractImagePaths(ch.content).size
      val plainLen = ChapterContentEngine.stripImageMarkers(ch.content).replace(Regex("\\s+"), "").length
      totalPlainChars += plainLen
      if (imgCount > 0 && plainLen <= imgCount * 60) {
        imageDominantChapters++
      }
    }
    val dominantRatio = imageDominantChapters.toFloat() / chapters.size.toFloat()
    val avgCharsPerImage = totalPlainChars.toFloat() / extractedImageCount.coerceAtLeast(1).toFloat()
    return dominantRatio >= 0.60f && avgCharsPerImage < 80f
  }

  /**
   * Pass 2: Converts `[[HREF:zipPath#fragment|label]]` placeholders emitted during HTML cleaning
   * into final `[[LINK:<chapterIndex>|<label>]]` tokens so in-book TOC pages and internal links
   * jump directly to the target chapter inside the reader.
   */
  private fun resolveInternalLinksInDrafts(drafts: List<DraftChapter>): List<ParsedChapter> {
    if (drafts.isEmpty()) return emptyList()

    val byPathAndFrag = mutableMapOf<Pair<String, String>, Int>()
    val byPath = mutableMapOf<String, Int>()
    val byNormalizedTitle = mutableMapOf<String, Int>()

    drafts.forEachIndexed { idx, draft ->
      val pathKey = draft.zipPath.lowercase()
      byPath.putIfAbsent(pathKey, idx)
      if (!draft.fragment.isNullOrBlank()) {
        byPathAndFrag.putIfAbsent(pathKey to draft.fragment.lowercase(), idx)
      }
      draft.anchorIds.forEach { id ->
        byPathAndFrag.putIfAbsent(pathKey to id.lowercase(), idx)
      }
      val normTitle = normalizeTitleKey(draft.title)
      if (normTitle.isNotEmpty()) {
        byNormalizedTitle.putIfAbsent(normTitle, idx)
      }
    }

    return drafts.mapIndexed { selfIdx, draft ->
      if (!draft.content.contains("[[HREF:")) {
        ParsedChapter(draft.title, draft.content)
      } else {
        val resolvedContent = draft.content.lines().joinToString("\n") { line ->
          val m = HREF_PLACEHOLDER_REGEX.matchEntire(line.trim())
          if (m != null) {
            val targetRaw = m.groupValues[1]
            val label = m.groupValues[2].trim()
            val hashIdx = targetRaw.indexOf('#')
            val targetPath = (if (hashIdx >= 0) targetRaw.substring(0, hashIdx) else targetRaw).lowercase()
            val targetFrag = if (hashIdx >= 0 && hashIdx < targetRaw.length - 1) {
              targetRaw.substring(hashIdx + 1).lowercase()
            } else null

            val resolvedIndex = (if (targetFrag != null) byPathAndFrag[targetPath to targetFrag] else null)
              ?: byPath[targetPath]
              ?: byNormalizedTitle[normalizeTitleKey(label)]

            if (resolvedIndex != null && resolvedIndex != selfIdx) {
              ChapterContentEngine.buildLinkMarker(resolvedIndex, label)
            } else {
              label
            }
          } else {
            line
          }
        }
        ParsedChapter(draft.title, resolvedContent)
      }
    }
  }

  private fun shouldMergeContinuationIntoPrevious(
    draft: DraftChapter,
    existing: List<DraftChapter>,
    hasGlobalToc: Boolean
  ): Boolean {
    if (!hasGlobalToc || existing.isEmpty()) return false
    if (draft.isFromToc || draft.hasExplicitHeading || draft.isFrontOrBackMatter || draft.isImageOnly) return false
    if (draft.content.contains("[[HREF:")) return false
    val prev = existing.last()
    if (prev.isFrontOrBackMatter || prev.isImageOnly) return false

    val fileName = draft.zipPath.substringAfterLast('/').lowercase()
    val looksLikeSplitFile = Regex("(?:split[_-]?\\d+|part[_-]?\\d+[_-]\\d+|_\\d{2,3}\\.x?html?)$").containsMatchIn(fileName)
    val firstLine = draft.content.lineSequence()
      .map { it.trim() }
      .firstOrNull { it.isNotEmpty() && !it.startsWith("[[IMG:") }
      .orEmpty()
    if (firstLine.isEmpty()) return false
    if (TxtParser.isLikelyChapterTitle(firstLine)) return false

    val startsMidProse = firstLine.length > 34 ||
      firstLine.endsWith('。') ||
      firstLine.endsWith('！') ||
      firstLine.endsWith('？') ||
      firstLine.endsWith('”') ||
      firstLine.startsWith('“') ||
      firstLine.startsWith('「')
    return looksLikeSplitFile || startsMidProse
  }

  private fun chooseBestToc(epub3: List<TocEntry>, epub2: List<TocEntry>): List<TocEntry> {
    if (epub3.isEmpty()) return epub2
    if (epub2.isEmpty()) return epub3
    return if (epub2.size > epub3.size) epub2 else epub3
  }

  private fun deduplicateTocEntries(entries: List<TocEntry>): List<TocEntry> {
    if (entries.size <= 1) return entries
    val merged = linkedMapOf<Pair<String, String?>, TocEntry>()
    for (entry in entries) {
      val key = entry.zipPath.lowercase() to entry.fragment?.lowercase()
      val existing = merged[key]
      if (existing == null) {
        merged[key] = entry
      } else if (!existing.title.equals(entry.title, ignoreCase = true) &&
        !existing.title.contains(entry.title) &&
        !entry.title.contains(existing.title) &&
        entry.fragment == null &&
        existing.title.length <= 24 &&
        entry.title.length <= 40
      ) {
        merged[key] = existing.copy(title = "${existing.title} · ${entry.title}")
      }
    }
    return merged.values.toList()
  }

  private fun isLikelyStandaloneTocHtml(chapterZipPath: String, html: String): Boolean {
    val fileName = chapterZipPath.substringAfterLast('/').substringBeforeLast('.').lowercase()
    val nameLooksLikeToc = Regex("^(?:toc|nav|contents|catalog|catalogue|mulu|menu|index_toc|book_toc|table[_-]?of[_-]?contents)(?:[_-]?\\d+)?$")
      .matches(fileName)

    val bodyMatcher = Pattern.compile("<body[^>]*>(.*?)</body>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL).matcher(html)
    val bodyRaw = if (bodyMatcher.find()) bodyMatcher.group(1) ?: html else html

    if (IMG_TAG_REGEX.containsMatchIn(bodyRaw) || SVG_IMAGE_TAG_REGEX.containsMatchIn(bodyRaw)) {
      return false
    }

    val anchorRegex = Regex("(?is)<a\\b[^>]*href\\s*=\\s*[\"'][^\"']+[\"'][^>]*>.*?</a>")
    val anchorCount = anchorRegex.findAll(bodyRaw).count()
    if (anchorCount < 3) return false

    val cleanedBody = bodyRaw
      .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
      .replace(Regex("(?is)<style[^>]*>.*?</style>"), "")
    val totalPlainLen = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(cleanedBody)))).length
    if (totalPlainLen == 0) return true

    val withoutLinksAndHeadings = cleanedBody
      .replace(anchorRegex, "")
      .replace(Regex("(?is)<h[1-6][^>]*>.*?</h[1-6]>"), "")
    val nonLinkPlainLen = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(withoutLinksAndHeadings)))).length

    val headingText = Regex("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>").find(bodyRaw)
      ?.groupValues?.get(1)
      ?.let { normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(it)))) }
      .orEmpty()
    val headingLooksLikeToc = Regex("^(?:目\\s*录|目\\s*錄|Contents|Table\\s+of\\s+Contents|目录页)$", RegexOption.IGNORE_CASE)
      .matches(headingText)

    val linkDominated = nonLinkPlainLen < 120 && nonLinkPlainLen.toFloat() / totalPlainLen.coerceAtLeast(1) < 0.28f
    return linkDominated && (nameLooksLikeToc || headingLooksLikeToc)
  }

  /**
   * Parses EPUB 3 Navigation Document (`nav.xhtml`): extracts all `<a href="...">title</a>`
   * entries inside `<nav epub:type="toc">` (or `<nav role="doc-toc">`).
   */
  private fun parseEpub3NavToc(
    navHtml: String,
    navDir: String,
    entryIndex: EntryIndex
  ): List<TocEntry> {
    val tocNavBlock = TOC_NAV_BLOCK_REGEX.find(navHtml)?.groupValues?.get(1)
      ?: FALLBACK_NAV_BLOCK_REGEX.find(navHtml)?.groupValues?.get(1)
      ?: return emptyList()

    val result = mutableListOf<TocEntry>()
    for (match in STANDALONE_ANCHOR_REGEX.findAll(tocNavBlock)) {
      val attrs = match.groupValues[1]
      val rawHref = extractAttr(attrs, "href") ?: continue
      val label = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(match.groupValues[2]))))
      if (label.isBlank()) continue
      val resolved = resolveTocHref(rawHref, navDir, entryIndex) ?: continue
      result.add(TocEntry(title = label, zipPath = resolved.first, fragment = resolved.second))
    }
    return result
  }

  /**
   * Parses EPUB 2 `toc.ncx` `<navPoint>` hierarchy in reading order using a linear-time streaming
   * [XmlPullParser], supporting nested `<navPoint>` elements, XML namespace prefixes (e.g.
   * `ncx:navLabel`), and `<![CDATA[...]]>`, while disabling DTD/DOCDECL processing.
   */
  private fun parseNcxToc(
    ncxXml: String,
    ncxDir: String,
    entryIndex: EntryIndex
  ): List<TocEntry> {
    val result = mutableListOf<TocEntry>()
    if (ncxXml.isBlank()) return result

    val factory = XmlPullParserFactory.newInstance().apply {
      isNamespaceAware = true
      setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    }
    val parser = factory.newPullParser()
    val cleanXml = if (ncxXml.startsWith('\uFEFF')) ncxXml.substring(1) else ncxXml
    parser.setInput(StringReader(cleanXml))

    var inNavMap = false
    val navPointLabels = ArrayDeque<String?>()
    var loosePendingLabel: String? = null
    var inNavLabelDepth = 0
    var inTextDepth = 0
    val textBuilder = StringBuilder()

    try {
      var eventType = parser.eventType
      while (eventType != XmlPullParser.END_DOCUMENT) {
        when (eventType) {
          XmlPullParser.START_TAG -> {
            val localName = parser.name?.substringAfter(':')?.lowercase().orEmpty()
            if (!inNavMap) {
              if (localName == "navmap") {
                inNavMap = true
              }
            } else {
              when (localName) {
                "navpoint" -> navPointLabels.addLast(null)
                "navlabel" -> inNavLabelDepth++
                "text" -> {
                  if (inNavLabelDepth > 0) {
                    inTextDepth++
                    if (inTextDepth == 1) {
                      textBuilder.setLength(0)
                    }
                  }
                }
                "content" -> {
                  var rawSrc: String? = null
                  for (i in 0 until parser.attributeCount) {
                    val attrName = parser.getAttributeName(i)?.substringAfter(':')
                    if (attrName.equals("src", ignoreCase = true)) {
                      rawSrc = parser.getAttributeValue(i)
                      break
                    }
                  }
                  val label = if (navPointLabels.isNotEmpty()) {
                    val current = navPointLabels.removeLast()
                    navPointLabels.addLast(null)
                    current
                  } else {
                    val current = loosePendingLabel
                    loosePendingLabel = null
                    current
                  }
                  if (!rawSrc.isNullOrBlank() && !label.isNullOrBlank()) {
                    val resolved = resolveTocHref(rawSrc, ncxDir, entryIndex)
                    if (resolved != null) {
                      result.add(TocEntry(title = label, zipPath = resolved.first, fragment = resolved.second))
                    }
                  }
                }
              }
            }
          }
          XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
            if (inNavMap && inNavLabelDepth > 0 && inTextDepth > 0) {
              parser.text?.let { textBuilder.append(it) }
            }
          }
          XmlPullParser.END_TAG -> {
            val localName = parser.name?.substringAfter(':')?.lowercase().orEmpty()
            if (inNavMap) {
              when (localName) {
                "text" -> {
                  if (inTextDepth > 0) {
                    inTextDepth--
                    if (inTextDepth == 0 && inNavLabelDepth > 0) {
                      val label = normalizeWhitespace(htmlUnescape(textBuilder.toString()))
                      if (label.isNotBlank()) {
                        if (navPointLabels.isNotEmpty()) {
                          navPointLabels.removeLast()
                          navPointLabels.addLast(label)
                        } else {
                          loosePendingLabel = label
                        }
                      }
                    }
                  }
                }
                "navlabel" -> {
                  if (inNavLabelDepth > 0) inNavLabelDepth--
                }
                "navpoint" -> {
                  if (navPointLabels.isNotEmpty()) navPointLabels.removeLast()
                }
                "navmap" -> {
                  inNavMap = false
                  navPointLabels.clear()
                  loosePendingLabel = null
                  inNavLabelDepth = 0
                  inTextDepth = 0
                }
              }
            }
          }
        }
        eventType = parser.next()
      }
    } catch (_: XmlPullParserException) {
      // Malformed XML: return all valid entries collected before the syntax error without regex fallback
    } catch (_: Exception) {
      // Defensive catch for unexpected I/O issues during pull parsing
    }
    return result
  }

  private fun resolveTocHref(
    rawHref: String,
    tocDir: String,
    entryIndex: EntryIndex
  ): Pair<String, String?>? {
    val unescaped = htmlUnescape(rawHref).trim()
    if (unescaped.isEmpty() || unescaped.startsWith("http://", true) || unescaped.startsWith("https://", true)) {
      return null
    }
    val hashIdx = unescaped.indexOf('#')
    val pathPart = if (hashIdx >= 0) unescaped.substring(0, hashIdx) else unescaped
    val fragment = if (hashIdx >= 0 && hashIdx < unescaped.length - 1) {
      unescaped.substring(hashIdx + 1).trim().ifEmpty { null }
    } else null

    val resolvedPath = resolveEntryPath(entryIndex, tocDir, pathPart) ?: return null
    return resolvedPath to fragment
  }

  private fun extractChaptersFromDocument(
    html: String,
    chapterZipPath: String,
    bookTitle: String,
    tocEntries: List<TocEntry>,
    hasGlobalToc: Boolean,
    chapterIndexHint: Int,
    nextImagePageIndex: () -> Int,
    resolveImage: (src: String, alt: String) -> String?,
    resolveHref: (href: String, label: String) -> String?
  ): List<DraftChapter> {
    val bodyMatcher = BODY_PATTERN.matcher(html)
    val bodyRaw = if (bodyMatcher.find()) bodyMatcher.group(1) ?: html else html

    // Case 1: Multiple TOC entries targeting distinct fragment anchors inside this single XHTML file
    val fragmentEntries = tocEntries.filter { !it.fragment.isNullOrBlank() }
    val distinctFragments = fragmentEntries.distinctBy { it.fragment?.lowercase() }
    if (distinctFragments.size >= 2) {
      val anchorOffsets = indexAnchorTagStarts(bodyRaw)
      val located = distinctFragments.mapNotNull { entry ->
        val pos = anchorOffsets[entry.fragment!!.lowercase()]
        if (pos != null && pos >= 0) pos to entry else null
      }.sortedBy { it.first }

      val uniqueLocated = mutableListOf<Pair<Int, TocEntry>>()
      for (pair in located) {
        if (uniqueLocated.isEmpty() || uniqueLocated.last().first != pair.first) {
          uniqueLocated.add(pair)
        }
      }

      if (uniqueLocated.size >= 2) {
        val splitChapters = mutableListOf<DraftChapter>()
        val firstAnchorPos = uniqueLocated.first().first
        val firstAnchorTitle = uniqueLocated.first().second.title
        if (firstAnchorPos > 0) {
          val preRaw = bodyRaw.substring(0, firstAnchorPos)
          val preClean = cleanHtmlBodyFragment(preRaw, resolveImage, resolveHref)
          val preCompact = preClean.replace(WHITESPACE_REGEX, "")
          val fileLevelTitle = tocEntries.firstOrNull { it.fragment.isNullOrBlank() }?.title
          val isJustRepeatedHeader = preCompact.equals(bookTitle.replace(WHITESPACE_REGEX, ""), ignoreCase = true) ||
            preCompact.equals(firstAnchorTitle.replace(WHITESPACE_REGEX, ""), ignoreCase = true) ||
            (fileLevelTitle != null && preCompact.equals(fileLevelTitle.replace(WHITESPACE_REGEX, ""), ignoreCase = true))

          if (preClean.isNotBlank() &&
            !isJustRepeatedHeader &&
            (preCompact.length >= 25 || ChapterContentEngine.hasImageBlocks(preClean))
          ) {
            val resolved = fileLevelTitle?.let { TitleResolution(it, isFromToc = true, hasExplicitHeading = true, isFrontOrBackMatter = false) }
              ?: extractBestHeadingTitle(preRaw, html, bookTitle, preClean, chapterZipPath, chapterIndexHint, hasGlobalToc, nextImagePageIndex)
            splitChapters.add(
              DraftChapter(
                title = resolved.title,
                content = preClean,
                zipPath = chapterZipPath,
                fragment = null,
                anchorIds = extractAnchorIds(preRaw),
                isFromToc = resolved.isFromToc,
                hasExplicitHeading = resolved.hasExplicitHeading,
                isFrontOrBackMatter = resolved.isFrontOrBackMatter,
                isImageOnly = ChapterContentEngine.hasImageBlocks(preClean) && ChapterContentEngine.stripImageMarkers(preClean).isBlank()
              )
            )
          }
        }

        for (i in uniqueLocated.indices) {
          val startPos = uniqueLocated[i].first
          val endPos = if (i + 1 < uniqueLocated.size) uniqueLocated[i + 1].first else bodyRaw.length
          val sliceRaw = bodyRaw.substring(startPos, endPos)
          val sliceClean = cleanHtmlBodyFragment(sliceRaw, resolveImage, resolveHref)
          if (sliceClean.isNotBlank()) {
            splitChapters.add(
              DraftChapter(
                title = uniqueLocated[i].second.title,
                content = sliceClean,
                zipPath = chapterZipPath,
                fragment = uniqueLocated[i].second.fragment,
                anchorIds = extractAnchorIds(sliceRaw),
                isFromToc = true,
                hasExplicitHeading = true,
                isFrontOrBackMatter = false,
                isImageOnly = ChapterContentEngine.hasImageBlocks(sliceClean) && ChapterContentEngine.stripImageMarkers(sliceClean).isBlank()
              )
            )
          }
        }
        if (splitChapters.isNotEmpty()) return splitChapters
      }
    }

    // Case 2: Standard single-chapter XHTML file
    val cleanText = cleanHtmlBodyFragment(bodyRaw, resolveImage, resolveHref)
    if (cleanText.isBlank()) return emptyList()

    val authoritativeTocTitle = tocEntries.firstOrNull { it.title.isNotBlank() }?.title
    val titleRes = if (authoritativeTocTitle != null) {
      TitleResolution(
        title = authoritativeTocTitle,
        isFromToc = true,
        hasExplicitHeading = true,
        isFrontOrBackMatter = isFrontOrBackMatterTitle(authoritativeTocTitle)
      )
    } else {
      extractBestHeadingTitle(bodyRaw, html, bookTitle, cleanText, chapterZipPath, chapterIndexHint, hasGlobalToc, nextImagePageIndex)
    }

    val isImageOnly = ChapterContentEngine.hasImageBlocks(cleanText) &&
      ChapterContentEngine.stripImageMarkers(cleanText).isBlank()

    return listOf(
      DraftChapter(
        title = titleRes.title,
        content = cleanText,
        zipPath = chapterZipPath,
        fragment = tocEntries.firstOrNull()?.fragment,
        anchorIds = extractAnchorIds(bodyRaw),
        isFromToc = titleRes.isFromToc,
        hasExplicitHeading = titleRes.hasExplicitHeading,
        isFrontOrBackMatter = titleRes.isFrontOrBackMatter,
        isImageOnly = isImageOnly
      )
    )
  }

  private fun extractAnchorIds(htmlFragment: String): Set<String> {
    val ids = mutableSetOf<String>()
    for (m in ANCHOR_ID_REGEX.findAll(htmlFragment)) {
      val id = m.groupValues[1].trim()
      if (id.isNotEmpty()) ids.add(id)
    }
    return ids
  }

  internal fun indexAnchorTagStarts(bodyHtml: String): Map<String, Int> {
    val offsets = HashMap<String, Int>()
    val tagMatcher = OPENING_TAG_PATTERN.matcher(bodyHtml)
    while (tagMatcher.find()) {
      val tagStart = tagMatcher.start()
      val tagText = tagMatcher.group()
      if (tagText.indexOf("id", ignoreCase = true) < 0 &&
        tagText.indexOf("name", ignoreCase = true) < 0
      ) {
        continue
      }
      val attrMatcher = ANCHOR_ATTR_PATTERN.matcher(tagText)
      while (attrMatcher.find()) {
        val id = attrMatcher.group(1)?.lowercase() ?: continue
        if (id.isNotEmpty()) {
          offsets.putIfAbsent(id, tagStart)
        }
      }
    }
    return offsets
  }

  private fun cleanHtmlBodyFragment(
    fragmentRaw: String,
    resolveImage: (src: String, alt: String) -> String?,
    resolveHref: (href: String, label: String) -> String?
  ): String {
    var bodyRaw = unwrapCdata(fragmentRaw)
      .replace(SCRIPT_TAG_REGEX, "")
      .replace(STYLE_TAG_REGEX, "")
      .replace(HTML_COMMENT_REGEX, "")

    val placeholderPrefix = "\uE000RLM_${UUID.randomUUID().toString().replace("-", "")}_"
    val trustedMarkers = mutableListOf<String>()
    fun registerTrustedMarker(marker: String): String {
      val idx = trustedMarkers.size
      trustedMarkers.add(marker)
      return "$placeholderPrefix$idx\uE001"
    }

    // Convert <img ...> tags to standalone placeholders BEFORE stripping HTML tags!
    bodyRaw = IMG_TAG_REGEX.replace(bodyRaw) { match ->
      val attrs = match.groupValues[1]
      val src = extractAttr(attrs, "src") ?: extractAttr(attrs, "data-src") ?: ""
      val alt = htmlUnescape(extractAttr(attrs, "alt") ?: "").trim()
      val marker = if (src.isNotBlank()) resolveImage(src, alt) else null
      if (marker != null) "\n\n${registerTrustedMarker(marker)}\n\n" else ""
    }

    // Convert SVG <image xlink:href="..." /> or <image href="..." /> tags to placeholders!
    bodyRaw = SVG_IMAGE_TAG_REGEX.replace(bodyRaw) { match ->
      val attrs = match.groupValues[1]
      val href = extractAttr(attrs, "xlink:href") ?: extractAttr(attrs, "href") ?: ""
      val marker = if (href.isNotBlank()) resolveImage(href, "") else null
      if (marker != null) "\n\n${registerTrustedMarker(marker)}\n\n" else ""
    }

    // Convert block-level internal <a href="...">label</a> items (e.g. in-book TOC pages)
    // into jumpable [[HREF:...]] placeholders BEFORE stripping HTML tags!
    bodyRaw = BLOCK_ANCHOR_REGEX.replace(bodyRaw) { match ->
      val attrs = match.groupValues[1]
      val inner = match.groupValues[2]
      val href = extractAttr(attrs, "href")
      val marker = if (!href.isNullOrBlank() && !inner.contains("[[IMG:") && !inner.contains(placeholderPrefix)) {
        resolveHref(href, inner)
      } else null
      if (marker != null) "\n\n$marker\n\n" else match.value
    }

    // Also handle bare <a href="...">label</a><br/> sequences used by older EPUB 2 TOC pages
    val anchorCount = STANDALONE_ANCHOR_REGEX.findAll(bodyRaw).count()
    if (anchorCount >= 3) {
      bodyRaw = BARE_TOC_ANCHOR_REGEX.replace(bodyRaw) { match ->
        val attrs = match.groupValues[1]
        val inner = match.groupValues[2]
        val href = extractAttr(attrs, "href")
        val marker = if (!href.isNullOrBlank() && !inner.contains("[[IMG:") && !inner.contains(placeholderPrefix)) {
          resolveHref(href, inner)
        } else null
        if (marker != null) "\n\n$marker\n\n" else match.value
      }
    }

    val formatted = bodyRaw
      .replace(BR_TAG_REGEX, "\n")
      .replace(CLOSE_P_TAG_REGEX, "\n\n")
      .replace(CLOSE_DIV_TAG_REGEX, "\n")
      .replace(CLOSE_LI_TAG_REGEX, "\n")
      .replace(CLOSE_FIGURE_TAG_REGEX, "\n\n")
      .replace(CLOSE_FIGCAPTION_TAG_REGEX, "\n\n")
      .replace(CLOSE_HEADING_TAG_REGEX, "\n\n")

    val unescaped = htmlUnescape(stripTags(formatted))
    var safeText = ChapterContentEngine.neutralizeControlMarkers(unescaped)
    for (i in trustedMarkers.indices) {
      safeText = safeText.replace("$placeholderPrefix$i\uE001", trustedMarkers[i])
    }
    return safeText.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n\n")
  }

  private data class TitleResolution(
    val title: String,
    val isFromToc: Boolean,
    val hasExplicitHeading: Boolean,
    val isFrontOrBackMatter: Boolean
  )

  /**
   * Resolves a chapter's genuine human-readable title WITHOUT ever fabricating false "第 N 章"
   * headings for front-matter, back-matter, copyright pages, illustrations, or unlabeled splits.
   */
  private fun extractBestHeadingTitle(
    bodyRaw: String,
    fullHtml: String,
    bookTitle: String,
    cleanText: String,
    chapterZipPath: String,
    chapterIndexHint: Int,
    hasGlobalToc: Boolean,
    nextImagePageIndex: () -> Int
  ): TitleResolution {
    // 1. <h1> .. <h6> heading inside body
    val headingMatcher = HEADING_TAG_PATTERN.matcher(bodyRaw)
    if (headingMatcher.find()) {
      val h = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(headingMatcher.group(1) ?: ""))))
      if (h.isNotBlank() && h.length <= 70 && !isGenericPlaceholderTitle(h)) {
        return TitleResolution(h, isFromToc = false, hasExplicitHeading = true, isFrontOrBackMatter = isFrontOrBackMatterTitle(h))
      }
    }

    // 2. Semantic title/chapter CSS class on <p>/<div>/<span>
    val classHeadingMatcher = CLASS_HEADING_PATTERN.matcher(bodyRaw)
    if (classHeadingMatcher.find()) {
      val ch = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(classHeadingMatcher.group(1) ?: ""))))
      if (ch.isNotBlank() && ch.length <= 65 && !isGenericPlaceholderTitle(ch)) {
        return TitleResolution(ch, isFromToc = false, hasExplicitHeading = true, isFrontOrBackMatter = isFrontOrBackMatterTitle(ch))
      }
    }

    // 3. Semantic front-matter / back-matter detection from filename or epub:type
    val semanticLabel = detectFrontBackMatterLabel(chapterZipPath, bodyRaw, cleanText)
    if (semanticLabel != null) {
      return TitleResolution(semanticLabel, isFromToc = false, hasExplicitHeading = false, isFrontOrBackMatter = true)
    }

    // 4. First meaningful non-marker line of cleanText
    val firstLine = cleanText.lineSequence()
      .map { it.trim() }
      .firstOrNull { it.isNotEmpty() && !it.startsWith("[[IMG:") && !it.startsWith("[[HREF:") && !it.startsWith("[[LINK:") }
      ?.trim()

    if (!firstLine.isNullOrBlank()) {
      if (firstLine.length <= 65 && TxtParser.isLikelyChapterTitle(firstLine)) {
        return TitleResolution(firstLine, isFromToc = false, hasExplicitHeading = true, isFrontOrBackMatter = isFrontOrBackMatterTitle(firstLine))
      }
      // Short standalone heading-like opening line (e.g. "内容提要", "出版说明", "致读者")
      val looksLikeShortLabel = firstLine.length in 2..28 &&
        !firstLine.contains('。') &&
        !firstLine.contains('；') &&
        !firstLine.startsWith('“') &&
        !firstLine.startsWith('「') &&
        !firstLine.startsWith('"') &&
        !firstLine.endsWith('，')
      if (looksLikeShortLabel && !isGenericPlaceholderTitle(firstLine)) {
        return TitleResolution(
          title = firstLine,
          isFromToc = false,
          hasExplicitHeading = false,
          isFrontOrBackMatter = isFrontOrBackMatterTitle(firstLine)
        )
      }
    }

    // 5. HTML <title> tag (skipping generic placeholders & filename-like stubs such as "part0001")
    val titleMatcher = TITLE_TAG_PATTERN.matcher(fullHtml)
    if (titleMatcher.find()) {
      val t = normalizeWhitespace(htmlUnescape(stripTags(unwrapCdata(titleMatcher.group(1) ?: ""))))
      if (t.isNotBlank() &&
        !isGenericPlaceholderTitle(t) &&
        (!t.equals(bookTitle, ignoreCase = true) || chapterIndexHint == 1)
      ) {
        return TitleResolution(t, isFromToc = false, hasExplicitHeading = false, isFrontOrBackMatter = isFrontOrBackMatterTitle(t))
      }
    }

    // 6. Image-only page (comic page or standalone illustration) -> NEVER "第 N 章"
    val isImageOnly = ChapterContentEngine.hasImageBlocks(cleanText) &&
      ChapterContentEngine.stripImageMarkers(cleanText).isBlank()
    if (isImageOnly) {
      val pageNum = nextImagePageIndex()
      val label = if (chapterZipPath.contains("cover", ignoreCase = true)) "封面"
      else if (hasGlobalToc) "插图"
      else "第 $pageNum 页"
      return TitleResolution(label, isFromToc = false, hasExplicitHeading = false, isFrontOrBackMatter = false)
    }

    // 7. Honest fallback: compact snippet of opening text (or "正文 · N") — NEVER fabricate "第 N 章"!
    val snippet = firstLine
      ?.replace(SNIPPET_LEADING_PUNCT_REGEX, "")
      ?.take(16)
      ?.trim()
      ?.takeIf { it.length >= 2 }
    val fallbackTitle = if (snippet != null) {
      if ((firstLine?.length ?: 0) > 16) "$snippet…" else snippet
    } else {
      "正文 · $chapterIndexHint"
    }
    return TitleResolution(fallbackTitle, isFromToc = false, hasExplicitHeading = false, isFrontOrBackMatter = false)
  }

  private fun detectFrontBackMatterLabel(
    chapterZipPath: String,
    bodyRaw: String,
    cleanText: String
  ): String? {
    val fileName = chapterZipPath.substringAfterLast('/').substringBeforeLast('.').lowercase()
    val epubType = EPUB_TYPE_ATTR_REGEX.find(bodyRaw)?.groupValues?.get(1)?.lowercase().orEmpty()
    val plain = ChapterContentEngine.stripImageMarkers(cleanText).trim()

    return when {
      fileName == "cover" || fileName.startsWith("cover_") || fileName.endsWith("_cover") || epubType.contains("cover") -> "封面"
      fileName.contains("backcover") || fileName.contains("back_cover") || plain.startsWith("封底") -> "封底"
      fileName.contains("copyright") || fileName.contains("imprint") || fileName.contains("colophon") ||
        epubType.contains("copyright") || epubType.contains("colophon") ||
        (plain.length < 1200 && (plain.contains("图书在版编目") || plain.contains("版权信息") || plain.contains("ISBN"))) -> "版权信息"
      fileName.contains("titlepage") || fileName.contains("halftitle") || epubType.contains("titlepage") || plain == "扉页" -> "扉页"
      fileName == "toc" || fileName == "contents" || fileName == "catalog" || fileName == "mulu" ||
        epubType.contains("toc") || plain.startsWith("目录\n") || plain == "目录" -> "目录"
      fileName.contains("dedication") || epubType.contains("dedication") -> "献词"
      fileName.contains("epigraph") || epubType.contains("epigraph") -> "题词"
      fileName.contains("preface") || fileName.contains("foreword") || epubType.contains("preface") || epubType.contains("foreword") -> "前言"
      fileName.contains("prologue") || epubType.contains("prologue") -> "序章"
      fileName.contains("epilogue") || fileName.contains("afterword") || epubType.contains("epilogue") || epubType.contains("afterword") -> "后记"
      fileName.contains("appendix") || epubType.contains("appendix") -> "附录"
      fileName.contains("author") || fileName.contains("about") -> "作者简介"
      fileName.contains("acknowledg") -> "致谢"
      else -> null
    }
  }

  private fun isFrontOrBackMatterTitle(title: String): Boolean {
    val clean = title.trim().lowercase()
    return clean in setOf(
      "封面", "封底", "扉页", "版权信息", "版权页", "目录", "目錄", "contents", "table of contents",
      "献词", "题词", "作者简介", "内容简介", "致谢", "copyright", "cover", "title page"
    )
  }

  private fun isGenericPlaceholderTitle(raw: String): Boolean {
    val lower = raw.trim().lowercase()
    val genericSet = setOf(
      "unknown", "untitled", "index", "chapter", "book", "document", "section", "page", "body", "text",
      "未知", "无标题", "無標題", "新建文档"
    )
    if (lower in genericSet) return true
    // Reject auto-generated file identifiers like "part0001", "text00012", "split_003", "ch01", "x001"
    if (GENERIC_FILENAME_TITLE_REGEX.matches(lower)) {
      return true
    }
    return false
  }

  private fun normalizeTitleKey(raw: String): String {
    return raw.replace(TITLE_KEY_PUNCT_REGEX, "").lowercase()
  }

  private fun unwrapCdata(input: String): String {
    if (!input.contains("<![CDATA[")) return input
    return CDATA_REGEX.replace(input) { it.groupValues[1] }
  }

  private fun normalizeWhitespace(input: String): String {
    return input.replace(WHITESPACE_REGEX, " ").trim()
  }

  private fun readHeaderBytes(zis: ZipInputStream, dest: ByteArray): Int {
    var total = 0
    while (total < dest.size) {
      val n = zis.read(dest, total, dest.size - total)
      if (n <= 0) break
      total += n
    }
    return total
  }

  private fun detectImageExtFromMagic(bytes: ByteArray, length: Int): String? {
    if (length < 4) return null
    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    val b2 = bytes[2].toInt() and 0xFF
    val b3 = bytes[3].toInt() and 0xFF
    return when {
      b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47 -> "png"
      b0 == 0xFF && b1 == 0xD8 -> "jpg"
      b0 == 0x47 && b1 == 0x49 && b2 == 0x46 -> "gif"
      b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 -> "webp"
      b0 == 0x42 && b1 == 0x4D -> "bmp"
      else -> null
    }
  }

  private fun sanitizeImageExt(extHint: String, bytes: ByteArray, length: Int = bytes.size): String {
    val clean = extHint.lowercase()
    if (clean in IMAGE_EXTENSIONS) return clean
    return detectImageExtFromMagic(bytes, length) ?: "jpg"
  }

  /**
   * Downscales a cover image file from disk to a compact <=640x960 JPEG thumbnail so
   * BookEntity.coverImageData never exceeds SQLite's 2 MB CursorWindow limit or triggers OOM.
   */
  private fun buildCoverThumbnailFromFile(imageFile: File): ByteArray? {
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(imageFile.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return if (imageFile.length() in 1..MAX_RAW_COVER_FALLBACK_BYTES) imageFile.readBytes() else null
      }
      var sample = 1
      while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 960) {
        sample *= 2
      }
      val raw = BitmapFactory.decodeFile(
        imageFile.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample }
      ) ?: return if (imageFile.length() in 1..MAX_RAW_COVER_FALLBACK_BYTES) imageFile.readBytes() else null
      compressCoverBitmap(raw)
    } catch (_: Throwable) {
      null
    }
  }

  private fun buildCoverThumbnailFromBytes(bytes: ByteArray): ByteArray? {
    if (bytes.isEmpty()) return null
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return if (bytes.size <= MAX_RAW_COVER_FALLBACK_BYTES) bytes else null
      }
      var sample = 1
      while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 960) {
        sample *= 2
      }
      val raw = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
      ) ?: return if (bytes.size <= MAX_RAW_COVER_FALLBACK_BYTES) bytes else null
      compressCoverBitmap(raw)
    } catch (_: Throwable) {
      if (bytes.size <= MAX_RAW_COVER_FALLBACK_BYTES) bytes else null
    }
  }

  private fun compressCoverBitmap(raw: Bitmap): ByteArray? {
    val maxW = 480
    val maxH = 720
    val scale = minOf(maxW.toFloat() / raw.width.coerceAtLeast(1), maxH.toFloat() / raw.height.coerceAtLeast(1), 1f)
    val scaled = if (scale < 0.99f) {
      Bitmap.createScaledBitmap(
        raw,
        (raw.width * scale).toInt().coerceAtLeast(1),
        (raw.height * scale).toInt().coerceAtLeast(1),
        true
      ).also { if (it !== raw) raw.recycle() }
    } else {
      raw
    }
    return try {
      val out = ByteArrayOutputStream()
      scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
      out.toByteArray()
    } finally {
      scaled.recycle()
    }
  }

  internal fun extractAttr(attrs: String, name: String): String? {
    val key = name.lowercase()
    val pattern = ATTR_PATTERN_CACHE.computeIfAbsent(key) {
      val escapedName = Pattern.quote(name)
      Pattern.compile("(?:^|[\\s])$escapedName\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE)
    }
    val matcher = pattern.matcher(attrs)
    return if (matcher.find()) matcher.group(1) else null
  }

  private fun decodeHref(raw: String): String {
    val noFragment = raw.substringBefore("#").substringBefore("?")
    return try {
      // Preserve literal '+' characters in filenames when decoding percent-encoded sequences
      URLDecoder.decode(noFragment.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
      noFragment
    }
  }

  private fun resolveEntryPath(
    index: EntryIndex,
    baseDir: String,
    href: String
  ): String? {
    val cleanHref = decodeHref(href).replace("\\", "/").trimStart('/')
    if (cleanHref.isEmpty()) return null

    val normalized = normalizePath(baseDir + cleanHref)
    if (normalized in index.paths) return normalized

    val rawFull = (baseDir + cleanHref).replace("//", "/").trimStart('/')
    if (rawFull in index.paths) return rawFull

    if (cleanHref in index.paths) return cleanHref

    index.byLower[normalized.lowercase()]?.let { return it }

    val normalizedHrefOnly = normalizePath(cleanHref)
    index.byLower[normalizedHrefOnly.lowercase()]?.let { return it }

    val suffix = "/$normalizedHrefOnly"
    index.paths.firstOrNull { it.endsWith(suffix, ignoreCase = true) }?.let { return it }

    val fileName = normalizedHrefOnly.substringAfterLast('/').lowercase()
    if (fileName.isNotEmpty()) {
      index.byFileNameLower[fileName]?.let { return it }
    }
    return null
  }

  private fun normalizePath(path: String): String {
    val parts = path.split("/")
    val stack = mutableListOf<String>()
    for (part in parts) {
      when (part) {
        "", "." -> continue
        ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        else -> stack.add(part)
      }
    }
    return stack.joinToString("/")
  }

  private fun decodeBytes(bytes: ByteArray): String {
    val utf8 = String(bytes, Charsets.UTF_8)
    val charsetHint = CHARSET_HINT_PATTERN.matcher(utf8.take(512))
    if (charsetHint.find()) {
      val name = charsetHint.group(1) ?: charsetHint.group(2)
      if (!name.isNullOrBlank() && !name.equals("utf-8", ignoreCase = true)) {
        try {
          return String(bytes, Charset.forName(name))
        } catch (_: Exception) {
          // Fallback to UTF-8
        }
      }
    }
    return utf8
  }

  private fun stripTags(input: String): String {
    if (input.indexOf('<') < 0) return input
    return STRIP_TAGS_REGEX.replace(input, "")
  }

  private fun parseNumericEntity(input: String, start: Int, end: Int): Int {
    if (start >= end) return -1
    var idx = start
    val radix = if (input[idx] == 'x' || input[idx] == 'X') {
      idx++
      16
    } else {
      10
    }
    if (idx >= end) return -1
    var value = 0
    while (idx < end) {
      val digit = Character.digit(input[idx], radix)
      if (digit < 0) return -1
      value = value * radix + digit
      if (value > 0x10FFFF) return -1
      idx++
    }
    return value
  }

  internal fun htmlUnescape(input: String): String {
    val firstAmp = input.indexOf('&')
    if (firstAmp < 0) return input

    val len = input.length
    val sb = StringBuilder(len)
    var i = 0
    while (i < len) {
      val amp = input.indexOf('&', i)
      if (amp < 0) {
        sb.append(input, i, len)
        break
      }
      if (amp > i) {
        sb.append(input, i, amp)
      }
      val semi = input.indexOf(';', amp + 1)
      if (semi > amp + 1 && semi - amp <= 16) {
        val bodyStart = amp + 1
        if (input[bodyStart] == '#') {
          val codePoint = parseNumericEntity(input, bodyStart + 1, semi)
          if (codePoint in 1..0x10FFFF) {
            sb.appendCodePoint(codePoint)
            i = semi + 1
            continue
          }
        } else {
          val replacement = HTML_NAMED_ENTITIES[input.substring(bodyStart, semi)]
          if (replacement != null) {
            sb.append(replacement)
            i = semi + 1
            continue
          }
        }
      }
      sb.append('&')
      i = amp + 1
    }
    return sb.toString()
  }
}
