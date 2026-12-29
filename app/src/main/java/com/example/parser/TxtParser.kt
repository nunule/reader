package com.example.parser

import com.example.reader.engine.ChapterContentEngine
import java.io.InputStream
import java.nio.charset.Charset
import java.util.regex.Pattern

data class ParsedChapter(
  val title: String,
  val content: String
)

data class ParsedBook(
  val title: String,
  val author: String,
  val format: String,
  val coverImageData: ByteArray? = null,
  val chapters: List<ParsedChapter>,
  val extractedImages: Map<String, ByteArray> = emptyMap(),
  val category: String = "已导入",
  val extractedImageCount: Int = extractedImages.size
)

object TxtParser {

  // Comprehensive Chinese numerals (Simplified, Traditional, Financial, Full-width Arabic)
  private const val CN_NUM =
    "[0-9０-９零〇○一二两兩三四五六七八九十百千万萬亿億壹贰貳叁參肆伍陆陸柒捌玖拾佰仟]+"

  // Core unambiguous chapter/volume units
  private const val CN_CORE_UNIT = "[章节節回卷话話]"

  // Volume-capable units that require an explicit delimiter or EOL (never compact no-space)
  private const val CN_VOLUME_EXTRA_UNIT = "[部篇册冊辑輯]"

  // Secondary/prose-prone units (only trusted when no dominant core chapter style owns the book, and never compact)
  private const val CN_SECONDARY_UNIT = "[集幕折讲講课課品则則首编編场場题題关關]"

  // Optional volume prefix on the same line (e.g. "第一卷 第一章 风起", "上卷 第一回")
  private const val OPTIONAL_VOLUME_PREFIX =
    "(?:(?:第\\s*$CN_NUM\\s*[卷部篇册冊辑輯]|(?:卷|部|篇|册|冊)\\s*$CN_NUM|[上中下前后後外内內正续續别別总總][卷部篇册冊编編集])\\s*[·\\-—_:：、.\\s]\\s*)?"

  // Tier 1: High-confidence structural chapter headings
  private val TIER1_CHINESE_DI_CORE = Pattern.compile(
    "^${OPTIONAL_VOLUME_PREFIX}第\\s*$CN_NUM\\s*$CN_CORE_UNIT(?:$|[\\s:：、.．·\\-—_(（【\\[《].*)$"
  )

  // Compact form without delimiter (e.g. "第一章初遇"): restricted strictly to CN_CORE_UNIT and checked against prose particles
  private val TIER1_CHINESE_DI_COMPACT = Pattern.compile(
    "^${OPTIONAL_VOLUME_PREFIX}第\\s*$CN_NUM\\s*($CN_CORE_UNIT)([^\\s。，；！？“”\".,;!?…]{1,26})$"
  )

  private val TIER1_CHINESE_DI_VOLUME_EXTRA = Pattern.compile(
    "^第\\s*$CN_NUM\\s*$CN_VOLUME_EXTRA_UNIT(?:$|[\\s:：、.．·\\-—_(（【\\[《].*)$"
  )

  private val TIER1_CHINESE_DI_SECONDARY = Pattern.compile(
    "^${OPTIONAL_VOLUME_PREFIX}第\\s*$CN_NUM\\s*$CN_SECONDARY_UNIT(?:$|[\\s:：、.．·\\-—_(（【\\[《].*)$"
  )

  private val TIER1_CHINESE_UNIT_FIRST_VOLUME = Pattern.compile(
    "^(?:卷|部|篇|辑|輯|册|冊)\\s*$CN_NUM(?:$|[\\s:：、.．·\\-—_(（【\\[《].*)$"
  )

  private val TIER1_CHINESE_UNIT_FIRST_SECONDARY = Pattern.compile(
    "^(?:集|幕|折|回|章|节|節|话|話|讲|講)\\s*$CN_NUM(?:$|[\\s:：、.．·\\-—_(（【\\[《].*)$"
  )

  private val TIER1_CHINESE_DIRECTIONAL_VOLUME = Pattern.compile(
    "^(?:上|中|下|前|后|後|外|内|內|正|续|續|别|別|总|總)[卷部篇册冊编編集回](?:$|[\\s:：、.．·\\-—_(（【\\[《].*)$"
  )

  private val TIER1_CHINESE_SPECIAL = Pattern.compile(
    "^(楔子|引子|引言|序言|序章|序幕|自序|代序|译序|譯序|再版序|前言|开篇|開篇|导言|導言|导论|導論|导读|導讀|绪论|緒論|" +
      "内容简介|內容簡介|简介|簡介|作品相关|作品相關|背景设定|背景設定|人物表|人物介绍|人物介紹|" +
      "尾声|尾聲|终章|終章|终幕|終幕|结局|結局|大结局|大結局|后记|後記|" +
      "番外篇|番外|外传|外傳|别传|別傳|附录|附錄|附记|附記|完本感言|完结感言|完結感言|致谢|致謝|鸣谢|鳴謝|参考文献|參考文獻)" +
      "(?:\\s*[0-9０-９一二三四五六七八九十]+)?(?:$|([\\s:：、.．·\\-—_(（【\\[《])(.*))$"
  )

  // 1-char special headings ("序", "跋") require strict delimiter or exact match so words like "序曲中..." don't match
  private val TIER1_CHINESE_SINGLE_SPECIAL = Pattern.compile(
    "^(?:序|跋)(?:$|[\\s:：、.．·\\-—_][^\n。，；！？“”\"]{0,18})$"
  )

  private const val ENGLISH_WORDS_NUM =
    "(?:One|Two|Three|Four|Five|Six|Seven|Eight|Nine|Ten|Eleven|Twelve|Thirteen|Fourteen|Fifteen|Sixteen|Seventeen|Eighteen|Nineteen|Twenty(?:[-\\s](?:One|Two|Three|Four|Five|Six|Seven|Eight|Nine))?)"

  private val TIER1_ENGLISH_CORE = Pattern.compile(
    "^(?:Chapter|Chap\\.?|Ch\\.?|Part|Book|Volume|Vol\\.?|Section|Sec\\.?|Episode|Ep\\.?)\\s*" +
      "(?:[0-9]+|[IVXLCDM]+|$ENGLISH_WORDS_NUM)(?:$|[\\s:：.\\-—_].*)$",
    Pattern.CASE_INSENSITIVE
  )

  private val TIER1_ENGLISH_SECONDARY = Pattern.compile(
    "^(?:Act|Scene|Lesson|Unit|Stage|Canto|Letter|Entry|Day|No\\.?|#)\\s*" +
      "(?:[0-9]+|[IVXLCDM]+|$ENGLISH_WORDS_NUM)(?:$|[\\s:：.\\-—_].*)$",
    Pattern.CASE_INSENSITIVE
  )

  private val TIER1_ENGLISH_SPECIAL = Pattern.compile(
    "^(?:Prologue|Epilogue|Preface|Foreword|Introduction|Afterword|Postscript|Interlude|Appendix|Acknowledgments?|Acknowledgements?|Glossary|Dedication)" +
      "(?:\\s+(?:[0-9]+|[IVXLCDM]+))?(?:$|[\\s:：.\\-—_].*)$",
    Pattern.CASE_INSENSITIVE
  )

  private val TIER1_MARKDOWN = Pattern.compile("^#{1,4}\\s+\\S.*$")

  // Tier 2: Numbered / bracketed headings (used with extra prose-rejection heuristics)
  private val TIER2_ARABIC_PUNCT = Pattern.compile(
    "^(?:0*\\d{1,4})\\s*[.．、:：\\-—]\\s*\\S.*$"
  )

  private val TIER2_ARABIC_SPACE = Pattern.compile(
    "^(?:0\\d{1,3}|\\d{1,4})\\s+[\\u4E00-\\u9FFF\\u3400-\\u4DBFA-Za-z《「【(\\[].*$"
  )

  private val TIER2_ARABIC_BARE = Pattern.compile(
    "^(?:0*\\d{1,4})$"
  )

  private val TIER2_CHINESE_NUM_LIST = Pattern.compile(
    "^[零〇一二三四五六七八九十百千]{1,6}(?:[、.．:：\\-—]\\s*\\S.*|\\s+\\S.*)$"
  )

  private val TIER2_CHINESE_NUM_BARE = Pattern.compile(
    "^[一二三四五六七八九十百千]{1,5}$"
  )

  private val TIER2_BRACKETED_NUM = Pattern.compile(
    "^[（(【\\[]\\s*(?:0*\\d{1,4}|[零〇一二三四五六七八九十百千]{1,6}|[IVXLCDM]{1,7})\\s*[）)】\\]](?:$|\\s*\\S.*)$"
  )

  private val TIER2_ROMAN = Pattern.compile(
    "^(?=[IVXLCDM]{1,7}(?:$|[.\\s:：、\\-—]))M{0,3}(?:CM|CD|D?C{0,3})(?:XC|XL|L?X{0,3})(?:IX|IV|V?I{0,3})(?:$|[.:：、\\-—]\\s*\\S.*|\\s+\\S.*)$"
  )

  private val VOLUME_ONLY_REGEX = Regex(
    "^(?:第\\s*$CN_NUM\\s*[卷部篇册冊辑輯]|(?:卷|部|篇|册|冊|辑|輯)\\s*$CN_NUM|[上中下前后後外内內正续續别別总總][卷部篇册冊编編集]|(?:Volume|Vol\\.?|Book|Part)\\s*(?:[0-9]+|[IVXLCDM]+))(?:$|[\\s:：、.．·\\-—_].*)$",
    RegexOption.IGNORE_CASE
  )

  private val DECORATIVE_LEADING_REGEX = Regex("^[☆★●◆◇■□▲△※·•\\-=*＝—~\\s]+")
  private val DECORATIVE_TRAILING_REGEX = Regex("[☆★●◆◇■□▲△※·•\\-=*＝—~\\s]+$")
  private val OUTER_WRAPPER_REGEX = Regex("^(?:【(.+)】|\\[(.+)]|《(.+)》|「(.+)」|『(.+)』)$")
  private val TOC_HEADER_REGEX = Regex("^(?:目\\s*录|目\\s*錄|Contents|Table\\s+of\\s+Contents)$", RegexOption.IGNORE_CASE)
  private val MARKDOWN_PREFIX_REGEX = Regex("^#{1,4}\\s+")
  private val CHINESE_CORE_CHAPTER_REGEX = Regex("第\\s*$CN_NUM\\s*[章节節回话話]")
  private val YEAR_PREFIX_REGEX = Regex("^\\d{4}年")
  private val VOLUME_EXCLUSION_CHAPTER_REGEX = Regex("第\\s*$CN_NUM\\s*[章节節回集幕折话話讲講课課]")
  private val TITLE_COMPARE_PUNCT_REGEX = Regex("[\\s·\\-—_:：、.．【】\\[\\]《》()（）]")
  private val FILENAME_BRACKET_AUTHOR_REGEX = Regex("^《?([^》]+?)》?\\s*[（(]([^）)]+)[）)]$")
  private val FILENAME_AUTHOR_TAG_REGEX = Regex("^《?([^》]+?)》?\\s*作者[:：]\\s*(.+)$")

  // Characters immediately after "第X章/回/节/卷/话" (with NO space) that indicate a normal sentence/compound word
  private const val COMPACT_PROSE_PARTICLES =
    "的了里裡中内內是就也都还還很太真在把被给給让讓从從对對向与與和却卻但才又再会會能要将將已正刚剛只并並没沒不可说說写寫讲講提记記开開完结結后後前末尾头頭间間上下之"
  private const val COMPACT_JIE_COMPOUND = "课課车車电電目奏拍骨操气氣日庆慶假"
  private const val COMPACT_HUI_COMPOUND = "合家来來去到头頭忆憶答复復应應避首眸望身转轉"
  private const val COMPACT_JUAN_COMPOUND = "子发髮烟煙饼餅轴軸土起入走"
  private const val COMPACT_HUA_COMPOUND = "题題筒音语語剧劇本锋鋒柄茬痨"
  private const val SPECIAL_PROSE_STARTERS = "是就也都还還很太真谁誰的了一不没沒在我他她它你这這那"

  private const val MAX_HEADING_LENGTH = 65

  internal enum class HeadingTier {
    NONE,
    TIER1_EXPLICIT,
    TIER2_STRUCTURED,
    TIER2_BARE_NUM
  }

  private enum class HeadingFamily {
    NONE,
    CHINESE_CORE,
    CHINESE_VOLUME,
    CHINESE_SECONDARY,
    ENGLISH_CORE,
    ENGLISH_SECONDARY,
    SPECIAL,
    MARKDOWN,
    TIER2
  }

  private data class Classification(
    val tier: HeadingTier,
    val family: HeadingFamily
  )

  private data class LineInfo(
    val startOffset: Int,
    val endOffset: Int,
    val trimmed: String
  )

  private data class CandidateMatch(
    val lineIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val displayTitle: String,
    val tier: HeadingTier,
    val family: HeadingFamily,
    val isVolumeOnly: Boolean
  )

  fun parse(inputStream: InputStream, filename: String): ParsedBook {
    val bytes = ParserLimits.readStreamBoundedOrThrow(
      inputStream = inputStream,
      maxBytes = ParserLimits.MAX_TXT_BYTES,
      limitErrorMessage = "TXT 文件体积超出安全限制（最大 ${ParserLimits.MAX_TXT_BYTES / (1024 * 1024)} MB）"
    )
    val decoded = decodeBytesSmart(bytes)
    val text = ChapterContentEngine.neutralizeControlMarkers(normalizeNewlines(decoded))

    val (title, author) = parseFilenameMetadata(filename)
    val chapters = splitTextIntoChapters(text)

    return ParsedBook(
      title = title,
      author = author,
      format = "TXT",
      coverImageData = null,
      chapters = chapters.ifEmpty { listOf(ParsedChapter("正文", text.ifBlank { "空文件" })) }
    )
  }

  /**
   * Public helper reusable by EpubParser to check if a short text line looks like a real chapter heading.
   */
  fun isLikelyChapterTitle(line: String): Boolean {
    val tier = classifyHeadingLine(line)
    return tier == HeadingTier.TIER1_EXPLICIT || tier == HeadingTier.TIER2_STRUCTURED
  }

  /**
   * Splits normalized text into chapters using multi-tier heading recognition,
   * dominant-pattern consistency filtering, embedded TOC index block filtering,
   * duplicate heading deduplication, empty volume-header folding, and preface preservation.
   */
  fun splitTextIntoChapters(rawText: String): List<ParsedChapter> {
    val text = ChapterContentEngine.neutralizeControlMarkers(rawText)
    if (text.isBlank()) {
      return listOf(ParsedChapter("正文", "空文件"))
    }

    val lines = indexLines(text)
    val candidates = collectChapterCandidates(lines)

    val chapters = mutableListOf<ParsedChapter>()
    if (candidates.isNotEmpty()) {
      val consistent = filterInconsistentOutliers(candidates)
      val withoutFakeToc = filterFakeTocClusters(consistent, text)
      val filtered = deduplicateRepeatedHeadings(withoutFakeToc, text)

      if (filtered.isNotEmpty()) {
        // Preserve substantial pre-chapter content (preface / synopsis) before any fake TOC or first chapter
        val prefaceEnd = minOf(consistent.first().startOffset, filtered.first().startOffset)
        if (prefaceEnd > 0) {
          val prefaceClean = cleanPrefaceText(text.substring(0, prefaceEnd))
          if (shouldKeepPreface(prefaceClean)) {
            chapters.add(ParsedChapter("前言", prefaceClean))
          }
        }

        val hasAnyRealBody = filtered.indices.any { idx ->
          val bStart = filtered[idx].endOffset
          val bEnd = if (idx + 1 < filtered.size) filtered[idx + 1].startOffset else text.length
          trimmedLength(text, bStart, bEnd) > 0
        }

        var pendingVolumePrefix: String? = null
        for (i in filtered.indices) {
          val cur = filtered[i]
          val bodyStart = cur.endOffset
          val bodyEnd = if (i + 1 < filtered.size) filtered[i + 1].startOffset else text.length
          val body = trimmedSubstring(text, bodyStart, bodyEnd)

          // If a volume header has no body text and is immediately followed by another chapter,
          // fold its title onto the next chapter so users never land on an empty placeholder page.
          if (body.isBlank() && cur.isVolumeOnly && i + 1 < filtered.size && !filtered[i + 1].isVolumeOnly) {
            pendingVolumePrefix = cur.displayTitle
            continue
          }

          // Skip stray zero-body non-volume stubs when the book already has real chapter content
          if (body.isBlank() && hasAnyRealBody) {
            continue
          }

          val finalTitle = if (pendingVolumePrefix != null && !cur.displayTitle.startsWith(pendingVolumePrefix)) {
            val combined = "$pendingVolumePrefix · ${cur.displayTitle}"
            pendingVolumePrefix = null
            combined
          } else {
            pendingVolumePrefix = null
            cur.displayTitle
          }

          if (body.isNotBlank() || finalTitle.isNotBlank()) {
            chapters.add(ParsedChapter(finalTitle, body.ifBlank { "（正文无文字）" }))
          }
        }
      }
    }

    // Fallback: If no chapter headings detected, chunk cleanly at paragraph boundaries
    if (chapters.isEmpty()) {
      val chunkSize = 3500
      var idx = 0
      var chapterNumber = 1
      while (idx < text.length) {
        val end = (idx + chunkSize).coerceAtMost(text.length)
        val breakPoint = if (end < text.length) {
          val lastNewline = text.lastIndexOf('\n', end)
          if (lastNewline > idx + 1000) lastNewline + 1 else end
        } else {
          end
        }
        val chunk = text.substring(idx, breakPoint).trim()
        if (chunk.isNotBlank()) {
          chapters.add(ParsedChapter("第 $chapterNumber 节", chunk))
          chapterNumber++
        }
        idx = breakPoint
      }
    }

    return chapters.ifEmpty { listOf(ParsedChapter("正文", text.trim())) }
  }

  private fun decodeBytesSmart(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    // Detect BOMs first (UTF-8, UTF-16LE, UTF-16BE)
    if (bytes.size >= 3 &&
      (bytes[0].toInt() and 0xFF) == 0xEF &&
      (bytes[1].toInt() and 0xFF) == 0xBB &&
      (bytes[2].toInt() and 0xFF) == 0xBF
    ) {
      return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    }
    if (bytes.size >= 2 &&
      (bytes[0].toInt() and 0xFF) == 0xFF &&
      (bytes[1].toInt() and 0xFF) == 0xFE
    ) {
      return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    }
    if (bytes.size >= 2 &&
      (bytes[0].toInt() and 0xFF) == 0xFE &&
      (bytes[1].toInt() and 0xFF) == 0xFF
    ) {
      return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    }

    return try {
      val utf8 = String(bytes, Charsets.UTF_8)
      val replacementCount = utf8.count { it == '\uFFFD' }
      // Even a single replacement character in short files or >0.2% in large files strongly implies GB18030/GBK
      if (replacementCount > 0 && (replacementCount > 3 || replacementCount.toFloat() / utf8.length.coerceAtLeast(1) > 0.002f)) {
        String(bytes, Charset.forName("GB18030"))
      } else {
        utf8
      }
    } catch (_: Exception) {
      String(bytes, Charset.defaultCharset())
    }
  }

  private fun normalizeNewlines(raw: String): String {
    val withoutBom = if (raw.startsWith('\uFEFF')) raw.substring(1) else raw
    return withoutBom.replace("\r\n", "\n").replace("\r", "\n")
  }

  private fun parseFilenameMetadata(filename: String): Pair<String, String> {
    val cleanName = filename.substringBeforeLast(".").trim().ifBlank { "未命名书籍" }
    // Handle "《书名》作者：xxx" or "书名（作者）"
    val bracketAuthor = FILENAME_BRACKET_AUTHOR_REGEX.find(cleanName)
    if (bracketAuthor != null) {
      val t = bracketAuthor.groupValues[1].trim()
      val a = bracketAuthor.groupValues[2].trim().removePrefix("作者").removePrefix("：").removePrefix(":").trim()
      if (t.isNotBlank() && a.isNotBlank()) return t to a
    }
    val authorTag = FILENAME_AUTHOR_TAG_REGEX.find(cleanName)
    if (authorTag != null) {
      val t = authorTag.groupValues[1].trim()
      val a = authorTag.groupValues[2].trim()
      if (t.isNotBlank() && a.isNotBlank()) return t to a
    }
    if (cleanName.contains("-")) {
      val parts = cleanName.split("-", limit = 2)
      if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
        return parts[0].trim() to parts[1].trim()
      }
    }
    if (cleanName.contains("_")) {
      val parts = cleanName.split("_", limit = 2)
      if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
        return parts[0].trim() to parts[1].trim()
      }
    }
    return cleanName.removeSurrounding("《", "》").ifBlank { cleanName } to "佚名"
  }

  private fun trimmedLength(text: String, start: Int, end: Int): Int {
    var s = start
    var e = end
    if (e <= s) return 0
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    return e - s
  }

  private fun trimmedSubstring(text: String, start: Int, end: Int): String {
    var s = start
    var e = end
    if (e <= s) return ""
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    return if (s < e) text.substring(s, e) else ""
  }

  private fun indexLines(text: String): List<LineInfo> {
    val list = ArrayList<LineInfo>()
    var pos = 0
    val len = text.length
    while (pos <= len) {
      val nextNl = text.indexOf('\n', pos)
      val end = if (nextNl == -1) len else nextNl
      list.add(LineInfo(pos, end, trimmedSubstring(text, pos, end)))
      if (nextNl == -1) break
      pos = nextNl + 1
    }
    return list
  }

  private fun cleanForMatching(trimmedLine: String): String {
    if (trimmedLine.isEmpty()) return ""
    // Keep Markdown headings recognizable directly
    if (TIER1_MARKDOWN.matcher(trimmedLine).matches()) {
      return trimmedLine
    }
    var s = trimmedLine
      .replace(DECORATIVE_LEADING_REGEX, "")
      .replace(DECORATIVE_TRAILING_REGEX, "")
      .trim()
    // Unwrap outer decorative brackets like "【第一章 启程】" or "《序章》"
    val wrapped = OUTER_WRAPPER_REGEX.matchEntire(s)
    if (wrapped != null) {
      val inner = wrapped.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.trim()
      if (!inner.isNullOrEmpty() && !TIER2_BRACKETED_NUM.matcher(s).matches()) {
        s = inner
      }
    }
    return s
  }

  private fun formatDisplayTitle(trimmedLine: String): String {
    if (TIER1_MARKDOWN.matcher(trimmedLine).matches()) {
      return trimmedLine.replace(MARKDOWN_PREFIX_REGEX, "").trim()
    }
    var s = trimmedLine
      .replace(DECORATIVE_LEADING_REGEX, "")
      .replace(DECORATIVE_TRAILING_REGEX, "")
      .trim()
    val wrapped = OUTER_WRAPPER_REGEX.matchEntire(s)
    if (wrapped != null && !TIER2_BRACKETED_NUM.matcher(s).matches()) {
      val inner = wrapped.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.trim()
      if (!inner.isNullOrEmpty()) s = inner
    }
    return s.ifBlank { trimmedLine }
  }

  internal fun classifyHeadingLine(rawLine: String): HeadingTier {
    return classifyHeadingDetail(rawLine).tier
  }

  private fun classifyHeadingDetail(rawLine: String): Classification {
    val trimmed = rawLine.trim()
    if (trimmed.isEmpty() || trimmed.length > MAX_HEADING_LENGTH) {
      return Classification(HeadingTier.NONE, HeadingFamily.NONE)
    }
    if (TOC_HEADER_REGEX.matches(trimmed)) {
      return Classification(HeadingTier.NONE, HeadingFamily.NONE)
    }
    // Dialogue lines starting with opening quotation marks are never chapter headings
    if (trimmed.startsWith('“') || trimmed.startsWith('”') || trimmed.startsWith('"') || trimmed.startsWith('‘')) {
      return Classification(HeadingTier.NONE, HeadingFamily.NONE)
    }

    if (TIER1_MARKDOWN.matcher(trimmed).matches()) {
      val content = trimmed.replace(MARKDOWN_PREFIX_REGEX, "").trim()
      if (content.isNotEmpty() && content.length <= 58) {
        return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.MARKDOWN)
      }
    }

    val cleaned = cleanForMatching(trimmed)
    if (cleaned.isEmpty() || cleaned.length > MAX_HEADING_LENGTH) {
      return Classification(HeadingTier.NONE, HeadingFamily.NONE)
    }

    // Reject obvious long prose sentences even if they happen to start with a heading-like prefix
    val hasSentencePunctuation = cleaned.contains('。') || cleaned.contains('；') ||
      (cleaned.contains('，') && cleaned.length > 24) ||
      (cleaned.length > 36 && (cleaned.contains('“') || cleaned.contains('”')))

    // 1. Core Chinese "第X章/节/回/卷/话" with explicit delimiter or EOL
    if (TIER1_CHINESE_DI_CORE.matcher(cleaned).matches()) {
      if (hasSentencePunctuation) return Classification(HeadingTier.NONE, HeadingFamily.NONE)
      val isVol = VOLUME_ONLY_REGEX.matches(cleaned) &&
        !CHINESE_CORE_CHAPTER_REGEX.containsMatchIn(cleaned)
      return Classification(
        HeadingTier.TIER1_EXPLICIT,
        if (isVol) HeadingFamily.CHINESE_VOLUME else HeadingFamily.CHINESE_CORE
      )
    }

    // 2. Compact Chinese "第一章初遇" (no space) with strict prose-particle & compound-word rejection
    val compactMatcher = TIER1_CHINESE_DI_COMPACT.matcher(cleaned)
    if (compactMatcher.matches()) {
      val unitChar = compactMatcher.group(1)?.firstOrNull()
      val rest = compactMatcher.group(2).orEmpty()
      if (unitChar != null && !isLikelyCompactProseContinuation(unitChar, rest)) {
        return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.CHINESE_CORE)
      }
    }

    // 3. Explicit Chinese Volume headers ("第一部 序", "卷一 风起", "上卷")
    if (TIER1_CHINESE_DI_VOLUME_EXTRA.matcher(cleaned).matches() ||
      TIER1_CHINESE_UNIT_FIRST_VOLUME.matcher(cleaned).matches() ||
      TIER1_CHINESE_DIRECTIONAL_VOLUME.matcher(cleaned).matches()
    ) {
      if (hasSentencePunctuation) return Classification(HeadingTier.NONE, HeadingFamily.NONE)
      return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.CHINESE_VOLUME)
    }

    // 4. Secondary Chinese units ("第一场 戏", "第一课 绪论", "章一 启程")
    if (TIER1_CHINESE_DI_SECONDARY.matcher(cleaned).matches() ||
      TIER1_CHINESE_UNIT_FIRST_SECONDARY.matcher(cleaned).matches()
    ) {
      if (hasSentencePunctuation || cleaned.length > 34) {
        return Classification(HeadingTier.NONE, HeadingFamily.NONE)
      }
      return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.CHINESE_SECONDARY)
    }

    // 5. Chinese special sections ("楔子", "序言", "番外", "后记", "尾声", etc.)
    val specialMatcher = TIER1_CHINESE_SPECIAL.matcher(cleaned)
    if (specialMatcher.matches()) {
      if (isValidChineseSpecialHeading(cleaned, specialMatcher.group(1).orEmpty(), specialMatcher.group(2), specialMatcher.group(3))) {
        return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.SPECIAL)
      }
      return Classification(HeadingTier.NONE, HeadingFamily.NONE)
    }
    if (TIER1_CHINESE_SINGLE_SPECIAL.matcher(cleaned).matches()) {
      if (!hasSentencePunctuation) {
        return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.SPECIAL)
      }
      return Classification(HeadingTier.NONE, HeadingFamily.NONE)
    }

    // 6. English core & special structural headings
    if (TIER1_ENGLISH_CORE.matcher(cleaned).matches()) {
      if (hasSentencePunctuation) return Classification(HeadingTier.NONE, HeadingFamily.NONE)
      return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.ENGLISH_CORE)
    }
    if (TIER1_ENGLISH_SPECIAL.matcher(cleaned).matches()) {
      if (hasSentencePunctuation || cleaned.length > 42) {
        return Classification(HeadingTier.NONE, HeadingFamily.NONE)
      }
      return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.SPECIAL)
    }
    if (TIER1_ENGLISH_SECONDARY.matcher(cleaned).matches()) {
      if (hasSentencePunctuation || cleaned.length > 36) {
        return Classification(HeadingTier.NONE, HeadingFamily.NONE)
      }
      return Classification(HeadingTier.TIER1_EXPLICIT, HeadingFamily.ENGLISH_SECONDARY)
    }

    // Tier 2: Bare numbers or bare Chinese numerals
    if (TIER2_ARABIC_BARE.matcher(cleaned).matches() || TIER2_CHINESE_NUM_BARE.matcher(cleaned).matches()) {
      return Classification(HeadingTier.TIER2_BARE_NUM, HeadingFamily.TIER2)
    }

    // Tier 2: Structured numbered/bracketed/Roman headings (strict prose rejection)
    if (cleaned.length <= 48 && !looksLikeProseSentence(cleaned)) {
      if (TIER2_BRACKETED_NUM.matcher(cleaned).matches() ||
        TIER2_CHINESE_NUM_LIST.matcher(cleaned).matches() ||
        TIER2_ARABIC_PUNCT.matcher(cleaned).matches() ||
        TIER2_ARABIC_SPACE.matcher(cleaned).matches() ||
        TIER2_ROMAN.matcher(cleaned).matches()
      ) {
        return Classification(HeadingTier.TIER2_STRUCTURED, HeadingFamily.TIER2)
      }
    }

    return Classification(HeadingTier.NONE, HeadingFamily.NONE)
  }

  private fun isLikelyCompactProseContinuation(unitChar: Char, rest: String): Boolean {
    if (rest.isEmpty()) return false
    val first = rest[0]
    if (first in COMPACT_PROSE_PARTICLES) return true
    when (unitChar) {
      '节', '節' -> if (first in COMPACT_JIE_COMPOUND) return true
      '回' -> if (first in COMPACT_HUI_COMPOUND) return true
      '卷' -> if (first in COMPACT_JUAN_COMPOUND) return true
      '话', '話' -> if (first in COMPACT_HUA_COMPOUND) return true
    }
    // Reject overly long sentence-like suffixes without any delimiter
    if (rest.length > 18) return true
    return false
  }

  private fun isValidChineseSpecialHeading(
    cleaned: String,
    keyword: String,
    delimiter: String?,
    subtitle: String?
  ): Boolean {
    if (cleaned.contains('。') || cleaned.contains('，') || cleaned.contains('；') ||
      cleaned.contains('！') || cleaned.contains('？') ||
      cleaned.contains('“') || cleaned.contains('”') || cleaned.contains('"')
    ) {
      return false
    }
    val sub = subtitle?.trim().orEmpty()
    if (sub.length > 24) return false
    // Guard against prose like "结局 谁也没想到" or "简介 了一下" when separated only by whitespace
    if (sub.isNotEmpty() && delimiter != null && delimiter.isBlank()) {
      val proseProne = keyword in setOf(
        "简介", "簡介", "结局", "結局", "前言", "尾声", "尾聲", "序幕", "开篇", "開篇", "引子"
      )
      if (proseProne && sub[0] in SPECIAL_PROSE_STARTERS) {
        return false
      }
    }
    return true
  }

  private fun looksLikeProseSentence(line: String): Boolean {
    // Reject obvious sentences / dialogue / dates / measurements
    if (line.contains('“') || line.contains('”') || line.contains('"') || line.contains('，') || line.contains('；')) {
      return true
    }
    if (line.length > 26 && (line.endsWith('。') || line.endsWith('！') || line.endsWith('？') || line.endsWith('!'))) {
      return true
    }
    // Reject year/date lines like "2024年3月1日..."
    if (YEAR_PREFIX_REGEX.containsMatchIn(line)) return true
    return false
  }

  private fun collectChapterCandidates(lines: List<LineInfo>): List<CandidateMatch> {
    val tier1 = mutableListOf<CandidateMatch>()
    val tier2Structured = mutableListOf<CandidateMatch>()
    val tier2Bare = mutableListOf<CandidateMatch>()

    for (i in lines.indices) {
      val info = lines[i]
      if (info.trimmed.isEmpty()) continue
      val classification = classifyHeadingDetail(info.trimmed)
      val tier = classification.tier
      if (tier == HeadingTier.NONE) continue

      val display = formatDisplayTitle(info.trimmed)
      val isVolOnly = VOLUME_ONLY_REGEX.matches(display) &&
        !VOLUME_EXCLUSION_CHAPTER_REGEX.containsMatchIn(display)

      val match = CandidateMatch(
        lineIndex = i,
        startOffset = info.startOffset,
        endOffset = info.endOffset,
        displayTitle = display,
        tier = tier,
        family = classification.family,
        isVolumeOnly = isVolOnly
      )
      when (tier) {
        HeadingTier.TIER1_EXPLICIT -> tier1.add(match)
        HeadingTier.TIER2_STRUCTURED -> tier2Structured.add(match)
        HeadingTier.TIER2_BARE_NUM -> {
          // Bare numeric lines ("1", "001", "一") must be isolated by blank lines or start/end of text
          val prevBlank = i == 0 || lines[i - 1].trimmed.isEmpty()
          val nextBlank = i == lines.lastIndex || lines[i + 1].trimmed.isEmpty()
          if (prevBlank || nextBlank) {
            tier2Bare.add(match)
          }
        }
        HeadingTier.NONE -> Unit
      }
    }

    // Prefer Tier 1 when it finds >= 2 chapters (or 1 explicit chapter with substantial text)
    if (tier1.size >= 2) return tier1
    // If Tier 1 only found 0 or 1 match (e.g. a lone "序言" in a book whose chapters are "1. xxx", "2. xxx"),
    // combine Tier 1 with Tier 2 structured matches if Tier 2 found >= 2 headings!
    if (tier2Structured.size >= 2) {
      return (tier1 + tier2Structured).sortedBy { it.startOffset }
    }
    if (tier1.size == 1) return tier1
    // Bare numbers ("001", "002", "003") require at least 2 matches to be trusted as chapters
    if (tier2Bare.size >= 2) return tier2Bare
    return emptyList()
  }

  /**
   * Filters out stray one-off outlier matches from secondary patterns (e.g. "第一场 戏", "Day 3",
   * "No. 1") when the book clearly follows a dominant core chapter style ("第X章" or "Chapter X").
   */
  private fun filterInconsistentOutliers(candidates: List<CandidateMatch>): List<CandidateMatch> {
    if (candidates.size < 3) return candidates

    val chineseCoreCount = candidates.count { it.family == HeadingFamily.CHINESE_CORE }
    val englishCoreCount = candidates.count { it.family == HeadingFamily.ENGLISH_CORE }
    val chineseSecondaryCount = candidates.count { it.family == HeadingFamily.CHINESE_SECONDARY }
    val englishSecondaryCount = candidates.count { it.family == HeadingFamily.ENGLISH_SECONDARY }

    val kept = when {
      chineseCoreCount >= 2 -> candidates.filter { match ->
        when (match.family) {
          HeadingFamily.CHINESE_SECONDARY -> chineseSecondaryCount >= 4
          HeadingFamily.ENGLISH_SECONDARY -> englishSecondaryCount >= 4
          HeadingFamily.ENGLISH_CORE -> englishCoreCount >= 2
          else -> true
        }
      }
      englishCoreCount >= 2 -> candidates.filter { match ->
        when (match.family) {
          HeadingFamily.ENGLISH_SECONDARY -> englishSecondaryCount >= 4
          HeadingFamily.CHINESE_SECONDARY -> chineseSecondaryCount >= 4
          HeadingFamily.CHINESE_CORE -> chineseCoreCount >= 2
          else -> true
        }
      }
      else -> candidates
    }
    return kept.ifEmpty { candidates }
  }

  private fun normalizeTitleForCompare(title: String): String {
    return title.replace(TITLE_COMPARE_PUNCT_REGEX, "").lowercase()
  }

  /**
   * Filters out embedded "目录" index blocks at the start of TXT files where chapter titles
   * are listed back-to-back with almost no body text before the real body begins.
   */
  private fun filterFakeTocClusters(
    candidates: List<CandidateMatch>,
    text: String
  ): List<CandidateMatch> {
    if (candidates.size < 3) return candidates

    val bodyLengths = IntArray(candidates.size) { i ->
      val start = candidates[i].endOffset
      val end = if (i + 1 < candidates.size) candidates[i + 1].startOffset else text.length
      trimmedLength(text, start, end)
    }

    // Check if there are real chapters with readable body text (>= 12 chars) in the book
    val realChaptersCount = bodyLengths.count { it >= 12 }
    if (realChaptersCount == 0) return candidates

    val realTitlesSet = candidates.indices
      .filter { bodyLengths[it] >= 12 }
      .map { normalizeTitleForCompare(candidates[it].displayTitle) }
      .toSet()

    val dropIndices = BooleanArray(candidates.size)
    var i = 0
    while (i < candidates.size) {
      if (bodyLengths[i] <= 4 && !candidates[i].isVolumeOnly) {
        var j = i
        while (j < candidates.size && bodyLengths[j] <= 4) {
          j++
        }
        val runLength = j - i
        val matchesLaterRealTitles = (i until j).count { idx ->
          normalizeTitleForCompare(candidates[idx].displayTitle) in realTitlesSet
        }
        // Drop consecutive runs of >= 3 empty headings, OR >= 2 empty headings that repeat real chapter titles later
        if (runLength >= 3 || (runLength >= 2 && matchesLaterRealTitles >= 2)) {
          for (k in i until j) {
            dropIndices[k] = true
          }
        }
        i = j
      } else {
        i++
      }
    }

    val kept = candidates.filterIndexed { idx, _ -> !dropIndices[idx] }
    return kept.ifEmpty { candidates }
  }

  /**
   * Deduplicates consecutive identical chapter headings (e.g. "第一章 初遇\n\n第一章 初遇\n正文...")
   * that are common in downloaded web-novel TXTs and would otherwise create phantom empty chapters.
   */
  private fun deduplicateRepeatedHeadings(
    candidates: List<CandidateMatch>,
    text: String
  ): List<CandidateMatch> {
    if (candidates.size < 2) return candidates
    val result = mutableListOf<CandidateMatch>()
    for (i in candidates.indices) {
      val cur = candidates[i]
      if (i + 1 < candidates.size) {
        val next = candidates[i + 1]
        if (trimmedLength(text, cur.endOffset, next.startOffset) <= 2 &&
          normalizeTitleForCompare(cur.displayTitle) == normalizeTitleForCompare(next.displayTitle)
        ) {
          // Drop the empty duplicate preceding the real heading
          continue
        }
      }
      result.add(cur)
    }
    return result.ifEmpty { candidates }
  }

  private fun cleanPrefaceText(raw: String): String {
    val keptLines = raw.lines().toMutableList()
    while (keptLines.isNotEmpty()) {
      val tail = keptLines.last().trim()
      if (tail.isEmpty() || TOC_HEADER_REGEX.matches(tail)) {
        keptLines.removeAt(keptLines.lastIndex)
      } else {
        break
      }
    }
    return keptLines.joinToString("\n").trim()
  }

  private fun shouldKeepPreface(preface: String): Boolean {
    if (preface.length < 25) return false
    // Skip if it is ONLY an embedded "目录" listing
    val nonBlankLines = preface.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (nonBlankLines.isEmpty()) return false
    val headingLikeCount = nonBlankLines.count {
      TOC_HEADER_REGEX.matches(it) || classifyHeadingLine(it) != HeadingTier.NONE
    }
    if (nonBlankLines.size >= 3 && headingLikeCount.toFloat() / nonBlankLines.size >= 0.6f) {
      return false
    }
    return true
  }
}
