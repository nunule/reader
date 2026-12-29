package com.example.reader.engine

import java.io.File

sealed interface ReaderContentBlock {
  val startOffset: Int
  val endOffset: Int

  data class TextBlock(
    val text: String,
    override val startOffset: Int,
    override val endOffset: Int
  ) : ReaderContentBlock

  data class ImageBlock(
    val imagePath: String,
    val altText: String,
    override val startOffset: Int,
    override val endOffset: Int
  ) : ReaderContentBlock

  data class PdfPageBlock(
    val pdfPath: String,
    val pageIndex: Int,
    override val startOffset: Int,
    override val endOffset: Int
  ) : ReaderContentBlock

  data class LinkBlock(
    val targetChapterIndex: Int,
    val label: String,
    override val startOffset: Int,
    override val endOffset: Int
  ) : ReaderContentBlock
}

/**
 * Handles structured chapter content markers:
 * - EPUB inline images: `[[IMG:<path>]]` or `[[IMG:<path>|<alt>]]`
 * - PDF comic pages:    `[[PDF:<pdfPath>|<pageIndex>]]`
 * - Jumpable links:     `[[LINK:<targetChapterIndex>|<label>]]`
 * as well as configurable paragraph first-line indentation across scroll and paged readers.
 */
object ChapterContentEngine {

  const val IMAGE_TOKEN_PREFIX = "[[IMG:"
  const val PDF_TOKEN_PREFIX = "[[PDF:"
  const val LINK_TOKEN_PREFIX = "[[LINK:"
  const val IMAGE_TOKEN_SUFFIX = "]]"
  private const val NEUTRALIZED_IMAGE_PREFIX = "[\u200B[IMG:"
  private const val NEUTRALIZED_PDF_PREFIX = "[\u200B[PDF:"
  private const val FULL_WIDTH_SPACE = '\u3000'

  private val IMAGE_LINE_REGEX = Regex("^\\[\\[IMG:([^|\\]]+)(?:\\|([^\\]]*))?]]$")
  private val PDF_LINE_REGEX = Regex("^\\[\\[PDF:([^|\\]]+)\\|(\\d+)]]$")
  private val LINK_LINE_REGEX = Regex("^\\[\\[LINK:(\\d+)\\|([^\\]]+)]]$")
  private val ANY_CONTROL_TOKEN_REGEX = Regex("\\[\\[(?:IMG|PDF):[^\\]]+]]")
  private val ANY_LINK_TOKEN_REGEX = Regex("\\[\\[LINK:\\d+\\|([^\\]]+)]]")

  /**
   * Resolves [rawPath] to a canonical [File] strictly contained inside [allowedRoot].
   * Rejects blank paths, NUL bytes, `..` traversal, sibling-prefix directories (e.g. `epub_images_evil`),
   * and symlinks whose canonical target escapes [allowedRoot].
   */
  fun resolveConfinedFile(rawPath: String, allowedRoot: File): File? {
    val trimmed = rawPath.trim()
    if (trimmed.isEmpty() || trimmed.contains('\u0000')) return null
    return try {
      val rootCanonical = allowedRoot.canonicalFile.path.trimEnd(File.separatorChar) + File.separatorChar
      val candidate = File(trimmed).canonicalFile
      if (candidate.path.startsWith(rootCanonical)) candidate else null
    } catch (_: Exception) {
      null
    }
  }

  /**
   * Neutralizes raw `[[IMG:...]]` and `[[PDF:...]]` control markers in untrusted text by inserting a
   * zero-width space between the opening brackets so the literal text displays harmlessly and is never
   * parsed, extracted, or rewritten as a file-backed media block.
   */
  fun neutralizeControlMarkers(rawText: String): String {
    if (!rawText.contains(IMAGE_TOKEN_PREFIX) && !rawText.contains(PDF_TOKEN_PREFIX)) {
      return rawText
    }
    return rawText
      .replace(IMAGE_TOKEN_PREFIX, NEUTRALIZED_IMAGE_PREFIX)
      .replace(PDF_TOKEN_PREFIX, NEUTRALIZED_PDF_PREFIX)
  }

  fun buildImageMarker(path: String, altText: String = ""): String {
    val cleanAlt = altText
      .replace("\r", " ")
      .replace("\n", " ")
      .replace("]", "")
      .replace("|", " ")
      .trim()
      .take(80)
    return if (cleanAlt.isNotEmpty()) {
      "$IMAGE_TOKEN_PREFIX$path|$cleanAlt$IMAGE_TOKEN_SUFFIX"
    } else {
      "$IMAGE_TOKEN_PREFIX$path$IMAGE_TOKEN_SUFFIX"
    }
  }

  fun buildPdfPageMarker(pdfPath: String, pageIndex: Int): String {
    val cleanPath = pdfPath.replace("]", "").replace("|", "").trim()
    return "$PDF_TOKEN_PREFIX$cleanPath|${pageIndex.coerceAtLeast(0)}$IMAGE_TOKEN_SUFFIX"
  }

  fun buildLinkMarker(targetChapterIndex: Int, label: String): String {
    val cleanLabel = label
      .replace("\r", " ")
      .replace("\n", " ")
      .replace("]", "")
      .replace("|", " ")
      .replace(Regex("\\s+"), " ")
      .trim()
      .take(100)
    return "$LINK_TOKEN_PREFIX${targetChapterIndex.coerceAtLeast(0)}|$cleanLabel$IMAGE_TOKEN_SUFFIX"
  }

  fun hasImageBlocks(rawText: String): Boolean {
    return rawText.contains(IMAGE_TOKEN_PREFIX)
  }

  fun hasPdfBlocks(rawText: String): Boolean {
    return rawText.contains(PDF_TOKEN_PREFIX)
  }

  fun hasLinkBlocks(rawText: String): Boolean {
    return rawText.contains(LINK_TOKEN_PREFIX)
  }

  fun hasStructuredBlocks(rawText: String): Boolean {
    return hasImageBlocks(rawText) || hasPdfBlocks(rawText) || hasLinkBlocks(rawText)
  }

  fun extractImagePaths(rawText: String): List<String> {
    if (!hasImageBlocks(rawText)) return emptyList()
    val paths = mutableListOf<String>()
    for (line in rawText.lineSequence()) {
      val match = IMAGE_LINE_REGEX.matchEntire(line.trim()) ?: continue
      val path = match.groupValues[1].trim()
      if (path.isNotEmpty()) paths.add(path)
    }
    return paths
  }

  fun extractPdfPages(rawText: String): List<Pair<String, Int>> {
    if (!hasPdfBlocks(rawText)) return emptyList()
    val pages = mutableListOf<Pair<String, Int>>()
    for (line in rawText.lineSequence()) {
      val match = PDF_LINE_REGEX.matchEntire(line.trim()) ?: continue
      val path = match.groupValues[1].trim()
      val pageIdx = match.groupValues[2].toIntOrNull() ?: continue
      if (path.isNotEmpty()) pages.add(path to pageIdx)
    }
    return pages
  }

  fun extractPdfPaths(rawText: String): List<String> {
    return extractPdfPages(rawText).map { it.first }.distinct()
  }

  /**
   * Rewrites every `[[IMG:<path>]]` / `[[IMG:<path>|<alt>]]` line in [rawText] using [mapper]
   * while preserving alt text and non-image paragraphs byte-for-byte.
   */
  fun rewriteImagePaths(rawText: String, mapper: (String) -> String): String {
    return rewriteImagePathsOrDrop(rawText) { mapper(it) }
  }

  /**
   * Rewrites every `[[IMG:<path>]]` / `[[IMG:<path>|<alt>]]` line in [rawText] using [mapper],
   * dropping any marker line for which [mapper] returns null or blank.
   */
  fun rewriteImagePathsOrDrop(rawText: String, mapper: (String) -> String?): String {
    if (!hasImageBlocks(rawText)) return rawText
    return rawText.lines().mapNotNull { line ->
      val trimmed = line.trim()
      val match = IMAGE_LINE_REGEX.matchEntire(trimmed)
      if (match != null) {
        val originalPath = match.groupValues[1].trim()
        val alt = match.groupValues.getOrElse(2) { "" }.trim()
        val mappedPath = mapper(originalPath)?.trim()
        if (!mappedPath.isNullOrEmpty()) buildImageMarker(mappedPath, alt) else null
      } else {
        line
      }
    }.joinToString("\n")
  }

  /**
   * Rewrites every `[[PDF:<path>|<pageIndex>]]` line in [rawText] using [mapper]
   * for portable cross-device backup and restore.
   */
  fun rewritePdfPaths(rawText: String, mapper: (String) -> String): String {
    return rewritePdfPathsOrDrop(rawText) { mapper(it) }
  }

  /**
   * Rewrites every `[[PDF:<path>|<pageIndex>]]` line in [rawText] using [mapper],
   * dropping any marker line for which [mapper] returns null or blank.
   */
  fun rewritePdfPathsOrDrop(rawText: String, mapper: (String) -> String?): String {
    if (!hasPdfBlocks(rawText)) return rawText
    return rawText.lines().mapNotNull { line ->
      val trimmed = line.trim()
      val match = PDF_LINE_REGEX.matchEntire(trimmed)
      if (match != null) {
        val originalPath = match.groupValues[1].trim()
        val pageIdx = match.groupValues[2].toIntOrNull() ?: 0
        val mappedPath = mapper(originalPath)?.trim()
        if (!mappedPath.isNullOrEmpty()) buildPdfPageMarker(mappedPath, pageIdx) else null
      } else {
        line
      }
    }.joinToString("\n")
  }

  /**
   * Strips binary image/PDF tokens and unwraps `[[LINK:idx|label]]` to plain readable text
   * for accurate character counting, bookmark snippets, and chapter analysis.
   */
  fun stripImageMarkers(rawText: String): String {
    if (!hasStructuredBlocks(rawText)) return rawText
    val withoutBinary = ANY_CONTROL_TOKEN_REGEX.replace(rawText, "")
    val unwrappedLinks = ANY_LINK_TOKEN_REGEX.replace(withoutBinary) { m -> m.groupValues[1] }
    return unwrappedLinks.trim()
  }

  /**
   * Formats each non-empty paragraph with [indentChars] full-width spaces (　),
   * stripping any pre-existing leading spaces/tabs/full-width spaces first so
   * toggling indentation on/off or changing char count never double-indents.
   */
  fun formatParagraphIndentation(rawText: String, indentChars: Int): String {
    if (rawText.isEmpty()) return rawText
    val clamped = indentChars.coerceIn(0, 12)
    val prefix = if (clamped > 0) FULL_WIDTH_SPACE.toString().repeat(clamped) else ""
    val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
    val lines = normalized.split('\n')
    val out = StringBuilder(normalized.length + lines.size * clamped)

    for (i in lines.indices) {
      val line = lines[i]
      val trimmedStart = line.trimStart(' ', '\t', FULL_WIDTH_SPACE)
      if (trimmedStart.isNotEmpty()) {
        val trimmed = trimmedStart.trim()
        if (IMAGE_LINE_REGEX.matches(trimmed) ||
          PDF_LINE_REGEX.matches(trimmed) ||
          LINK_LINE_REGEX.matches(trimmed)
        ) {
          out.append(trimmed)
        } else {
          out.append(prefix).append(trimmedStart)
        }
      }
      if (i < lines.lastIndex) {
        out.append('\n')
      }
    }
    return out.toString()
  }

  /**
   * Splits chapter content into ordered TextBlock, ImageBlock, PdfPageBlock, and LinkBlock segments,
   * applying paragraph first-line indentation to every TextBlock.
   */
  fun parseBlocks(rawText: String, indentChars: Int): List<ReaderContentBlock> {
    if (rawText.isEmpty()) return emptyList()

    if (!hasStructuredBlocks(rawText)) {
      val formatted = formatParagraphIndentation(rawText, indentChars)
      return listOf(ReaderContentBlock.TextBlock(formatted, 0, formatted.length))
    }

    val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
    val lines = normalized.split('\n')
    val blocks = mutableListOf<ReaderContentBlock>()
    val textBuffer = mutableListOf<String>()
    var virtualOffset = 0

    fun flushTextBuffer() {
      // Trim leading/trailing blank lines around structured blocks to keep spacing tidy
      while (textBuffer.isNotEmpty() && textBuffer.first().isBlank()) {
        textBuffer.removeAt(0)
      }
      while (textBuffer.isNotEmpty() && textBuffer.last().isBlank()) {
        textBuffer.removeAt(textBuffer.lastIndex)
      }
      if (textBuffer.isNotEmpty()) {
        val joined = textBuffer.joinToString("\n")
        val formatted = formatParagraphIndentation(joined, indentChars)
        if (formatted.isNotEmpty()) {
          val start = virtualOffset
          val end = start + formatted.length
          blocks.add(ReaderContentBlock.TextBlock(formatted, start, end))
          virtualOffset = end + 1
        }
      }
      textBuffer.clear()
    }

    for (line in lines) {
      val trimmed = line.trim()
      val imgMatch = IMAGE_LINE_REGEX.matchEntire(trimmed)
      if (imgMatch != null) {
        flushTextBuffer()
        val path = imgMatch.groupValues[1].trim()
        val alt = imgMatch.groupValues.getOrElse(2) { "" }.trim()
        if (path.isNotEmpty()) {
          val start = virtualOffset
          val end = start + 1
          blocks.add(ReaderContentBlock.ImageBlock(path, alt, start, end))
          virtualOffset = end + 1
        }
        continue
      }

      val pdfMatch = PDF_LINE_REGEX.matchEntire(trimmed)
      if (pdfMatch != null) {
        flushTextBuffer()
        val path = pdfMatch.groupValues[1].trim()
        val pageIdx = pdfMatch.groupValues[2].toIntOrNull()
        if (path.isNotEmpty() && pageIdx != null) {
          val start = virtualOffset
          val end = start + 1
          blocks.add(ReaderContentBlock.PdfPageBlock(path, pageIdx, start, end))
          virtualOffset = end + 1
        }
        continue
      }

      val linkMatch = LINK_LINE_REGEX.matchEntire(trimmed)
      if (linkMatch != null) {
        flushTextBuffer()
        val targetIdx = linkMatch.groupValues[1].toIntOrNull()
        val label = linkMatch.groupValues[2].trim()
        if (targetIdx != null && label.isNotEmpty()) {
          val start = virtualOffset
          val end = start + label.length.coerceAtLeast(1)
          blocks.add(ReaderContentBlock.LinkBlock(targetIdx, label, start, end))
          virtualOffset = end + 1
        }
        continue
      }

      textBuffer.add(line)
    }
    flushTextBuffer()
    return blocks
  }
}
