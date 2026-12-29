package com.example.reader.engine

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil

@Immutable
sealed interface PageElement {
  @Immutable
  data class TextSegment(
    val text: AnnotatedString,
    val hasParagraphGapAfter: Boolean = false
  ) : PageElement
  @Immutable
  data class ImageSegment(
    val imagePath: String,
    val altText: String,
    val heightPx: Int
  ) : PageElement
  @Immutable
  data class LinkSegment(
    val targetChapterIndex: Int,
    val label: String,
    val heightPx: Int
  ) : PageElement
}

@Immutable
sealed interface StyledReaderBlock {
  val startOffset: Int
  val endOffset: Int

  @Immutable
  data class Text(
    val content: AnnotatedString,
    override val startOffset: Int,
    override val endOffset: Int
  ) : StyledReaderBlock

  @Immutable
  data class Image(
    val imagePath: String,
    val altText: String,
    override val startOffset: Int,
    override val endOffset: Int
  ) : StyledReaderBlock

  @Immutable
  data class Link(
    val targetChapterIndex: Int,
    val label: String,
    override val startOffset: Int,
    override val endOffset: Int
  ) : StyledReaderBlock
}

@Immutable
data class ReaderPage(
  val pageIndex: Int,
  val isFirstPage: Boolean,
  val startOffset: Int,
  val endOffset: Int,
  val text: AnnotatedString,
  val elements: List<PageElement> = if (text.isNotEmpty()) listOf(PageElement.TextSegment(text)) else emptyList()
)

object PagePaginator {
  /**
   * Splits a chapter's dialogue-styled AnnotatedString into screen-fitted pages
   * using Compose TextMeasurer so lines never clip at the bottom edge and all
   * dialogue highlight spans remain intact across page boundaries.
   */
  fun paginate(
    title: String,
    content: AnnotatedString,
    titleStyle: TextStyle,
    bodyStyle: TextStyle,
    textMeasurer: TextMeasurer,
    maxWidthPx: Int,
    maxHeightPx: Int,
    titleBottomSpacingPx: Int
  ): List<ReaderPage> {
    if (maxWidthPx <= 0 || maxHeightPx <= 0) {
      return listOf(ReaderPage(0, true, 0, content.length, content))
    }

    if (content.isEmpty() || content.text.isBlank()) {
      return listOf(ReaderPage(0, true, 0, content.length, content))
    }

    return try {
      val widthConstraints = Constraints(maxWidth = maxWidthPx)
      val titleBlockHeight = measureTitleBlockHeight(title, titleStyle, textMeasurer, widthConstraints, titleBottomSpacingPx)

      val bodyLayout = textMeasurer.measure(
        text = content,
        style = bodyStyle,
        constraints = widthConstraints
      )

      val lineCount = bodyLayout.lineCount
      if (lineCount == 0) {
        return listOf(ReaderPage(0, true, 0, content.length, content))
      }

      val lineRanges = mutableListOf<Pair<Int, Int>>()
      var lineIdx = 0

      while (lineIdx < lineCount) {
        val isFirst = lineRanges.isEmpty()
        val firstLineHeight = ceil(
          (bodyLayout.getLineBottom(lineIdx) - bodyLayout.getLineTop(lineIdx)).coerceAtLeast(1f)
        ).toInt()
        val availableHeight = if (isFirst) {
          (maxHeightPx - titleBlockHeight).coerceAtLeast(firstLineHeight)
        } else {
          maxHeightPx.coerceAtLeast(firstLineHeight)
        }

        val pageStartLine = lineIdx
        val pageTopY = bodyLayout.getLineTop(pageStartLine)

        // Include at least one line per page
        lineIdx++
        while (lineIdx < lineCount) {
          val candidateBottom = bodyLayout.getLineBottom(lineIdx)
          // Use ceil so sub-pixel line heights never clip the bottom line in Text()
          if (ceil(candidateBottom - pageTopY).toInt() <= availableHeight) {
            lineIdx++
          } else {
            break
          }
        }

        val pageEndLine = lineIdx - 1
        lineRanges.add(pageStartLine to pageEndLine)
      }

      val rawPages = lineRanges.mapIndexed { idx, (startLine, endLine) ->
        val startOffset = bodyLayout.getLineStart(startLine).coerceIn(0, content.length)
        val rawEnd = bodyLayout.getLineEnd(endLine, visibleEnd = false)
        val endOffset = rawEnd.coerceIn(startOffset, content.length)
        val slice = content.subSequence(startOffset, endOffset)
        ReaderPage(
          pageIndex = idx,
          isFirstPage = idx == 0,
          startOffset = startOffset,
          endOffset = endOffset,
          text = slice
        )
      }

      normalizePages(rawPages, content)
    } catch (_: Exception) {
      fallbackPaginate(content)
    }
  }

  /**
   * Paginates mixed rich chapter blocks (text paragraphs + EPUB inline images) into exact
   * screen-fitted pages so illustrations never clip or overlap text in any paged turn mode.
   */
  fun paginateRich(
    title: String,
    blocks: List<StyledReaderBlock>,
    titleStyle: TextStyle,
    bodyStyle: TextStyle,
    textMeasurer: TextMeasurer,
    maxWidthPx: Int,
    maxHeightPx: Int,
    titleBottomSpacingPx: Int,
    imageVerticalPaddingPx: Int = 40,
    captionReservePx: Int = 36,
    linkRowHeightPx: Int = 148,
    paragraphSpacingPx: Int = 0,
    imageAspectRatioProvider: (String) -> Float = { 1.35f }
  ): List<ReaderPage> {
    if (blocks.isEmpty()) {
      return listOf(ReaderPage(0, true, 0, 0, AnnotatedString(""), emptyList()))
    }
    if (blocks.size == 1 && blocks[0] is StyledReaderBlock.Text) {
      val single = blocks[0] as StyledReaderBlock.Text
      return paginate(
        title = title,
        content = single.content,
        titleStyle = titleStyle,
        bodyStyle = bodyStyle,
        textMeasurer = textMeasurer,
        maxWidthPx = maxWidthPx,
        maxHeightPx = maxHeightPx,
        titleBottomSpacingPx = titleBottomSpacingPx
      )
    }

    if (maxWidthPx <= 0 || maxHeightPx <= 0) {
      val elements = blocks.map { b ->
        when (b) {
          is StyledReaderBlock.Text -> PageElement.TextSegment(b.content)
          is StyledReaderBlock.Image -> PageElement.ImageSegment(b.imagePath, b.altText, 240)
          is StyledReaderBlock.Link -> PageElement.LinkSegment(b.targetChapterIndex, b.label, linkRowHeightPx)
        }
      }
      val combinedText = buildAnnotatedString {
        blocks.filterIsInstance<StyledReaderBlock.Text>().forEach { append(it.content) }
      }
      return listOf(ReaderPage(0, true, 0, blocks.last().endOffset, combinedText, elements))
    }

    val widthConstraints = Constraints(maxWidth = maxWidthPx)
    val titleBlockHeight = measureTitleBlockHeight(title, titleStyle, textMeasurer, widthConstraints, titleBottomSpacingPx)

    val pages = mutableListOf<ReaderPage>()
    val currentElements = mutableListOf<PageElement>()
    var currentUsedHeight = 0
    var currentStartOffset = -1
    var currentEndOffset = 0

    fun pageCapacity(isFirst: Boolean): Int {
      return if (isFirst) {
        (maxHeightPx - titleBlockHeight).coerceAtLeast(80)
      } else {
        maxHeightPx.coerceAtLeast(80)
      }
    }

    fun flushCurrentPage() {
      if (currentElements.isEmpty()) return
      val idx = pages.size
      val combinedText = buildAnnotatedString {
        currentElements.filterIsInstance<PageElement.TextSegment>().forEachIndexed { i, seg ->
          if (i > 0) append("\n")
          append(seg.text)
        }
      }
      val start = if (currentStartOffset >= 0) currentStartOffset else 0
      val end = currentEndOffset.coerceAtLeast(start)
      pages.add(
        ReaderPage(
          pageIndex = idx,
          isFirstPage = idx == 0,
          startOffset = start,
          endOffset = end,
          text = combinedText,
          elements = currentElements.toList()
        )
      )
      currentElements.clear()
      currentUsedHeight = 0
      currentStartOffset = -1
    }

    for (block in blocks) {
      when (block) {
        is StyledReaderBlock.Image -> {
          val ratio = imageAspectRatioProvider(block.imagePath).coerceIn(0.35f, 3.2f)
          val hasCaption = block.altText.isNotBlank() &&
            !block.altText.equals("image", ignoreCase = true) &&
            !block.altText.equals("cover", ignoreCase = true) &&
            !block.altText.equals("img", ignoreCase = true)
          val extraReserve = imageVerticalPaddingPx + if (hasCaption) captionReservePx else 0
          val maxImageCap = (maxHeightPx * 0.78f).toInt().coerceAtLeast(120)
          val desiredImageH = ceil(maxWidthPx.toFloat() / ratio).toInt().coerceIn(90, maxImageCap)
          val neededH = desiredImageH + extraReserve

          val remainingBefore = pageCapacity(pages.isEmpty()) - currentUsedHeight
          if (neededH > remainingBefore && currentElements.isNotEmpty()) {
            flushCurrentPage()
          }

          val capNow = pageCapacity(pages.isEmpty())
          val availableForImage = (capNow - currentUsedHeight - extraReserve).coerceAtLeast(80)
          val finalImgH = desiredImageH.coerceAtMost(availableForImage)

          if (currentStartOffset < 0) currentStartOffset = block.startOffset
          currentEndOffset = block.endOffset
          currentElements.add(PageElement.ImageSegment(block.imagePath, block.altText, finalImgH))
          currentUsedHeight += finalImgH + extraReserve
        }

        is StyledReaderBlock.Link -> {
          val neededH = linkRowHeightPx.coerceAtLeast(96)
          val remainingBefore = pageCapacity(pages.isEmpty()) - currentUsedHeight
          if (neededH > remainingBefore && currentElements.isNotEmpty()) {
            flushCurrentPage()
          }
          if (currentStartOffset < 0) currentStartOffset = block.startOffset
          currentEndOffset = block.endOffset
          currentElements.add(PageElement.LinkSegment(block.targetChapterIndex, block.label, neededH))
          currentUsedHeight += neededH
        }

        is StyledReaderBlock.Text -> {
          if (block.content.isEmpty() || block.content.text.isBlank()) continue
          val bodyLayout = try {
            textMeasurer.measure(
              text = block.content,
              style = bodyStyle,
              constraints = widthConstraints
            )
          } catch (_: Exception) {
            if (currentStartOffset < 0) currentStartOffset = block.startOffset
            currentEndOffset = block.endOffset
            currentElements.add(PageElement.TextSegment(block.content))
            flushCurrentPage()
            continue
          }

          val lineCount = bodyLayout.lineCount
          var lineIdx = 0
          while (lineIdx < lineCount) {
            val firstLineH = ceil(
              (bodyLayout.getLineBottom(lineIdx) - bodyLayout.getLineTop(lineIdx)).coerceAtLeast(1f)
            ).toInt()
            var remaining = pageCapacity(pages.isEmpty()) - currentUsedHeight
            if (firstLineH > remaining && currentElements.isNotEmpty()) {
              flushCurrentPage()
              remaining = pageCapacity(pages.isEmpty())
            }

            val availH = remaining.coerceAtLeast(firstLineH)
            val segStartLine = lineIdx
            val segTopY = bodyLayout.getLineTop(segStartLine)

            lineIdx++
            while (lineIdx < lineCount) {
              val candidateBottom = bodyLayout.getLineBottom(lineIdx)
              if (ceil(candidateBottom - segTopY).toInt() <= availH) {
                lineIdx++
              } else {
                break
              }
            }

            val segEndLine = lineIdx - 1
            val localStart = bodyLayout.getLineStart(segStartLine).coerceIn(0, block.content.length)
            val localEnd = bodyLayout.getLineEnd(segEndLine, visibleEnd = false).coerceIn(localStart, block.content.length)
            val slice = block.content.subSequence(localStart, localEnd)
            val segHeight = ceil((bodyLayout.getLineBottom(segEndLine) - segTopY).coerceAtLeast(1f)).toInt()

            if (slice.text.isNotBlank()) {
              if (currentStartOffset < 0) currentStartOffset = block.startOffset + localStart
              currentEndOffset = block.startOffset + localEnd
              val finishedParagraph = lineIdx >= lineCount
              val addGap = finishedParagraph && paragraphSpacingPx > 0
              currentElements.add(PageElement.TextSegment(slice, hasParagraphGapAfter = addGap))
              currentUsedHeight += segHeight + if (addGap) paragraphSpacingPx else 0
            }

            if (lineIdx < lineCount) {
              flushCurrentPage()
            }
          }
        }
      }
    }

    flushCurrentPage()
    return pages.ifEmpty {
      listOf(ReaderPage(0, true, 0, 0, AnnotatedString(""), emptyList()))
    }
  }

  private fun measureTitleBlockHeight(
    title: String,
    titleStyle: TextStyle,
    textMeasurer: TextMeasurer,
    widthConstraints: Constraints,
    titleBottomSpacingPx: Int
  ): Int {
    if (title.isEmpty()) return 0
    return try {
      val titleLayout = textMeasurer.measure(
        text = AnnotatedString(title),
        style = titleStyle,
        constraints = widthConstraints
      )
      ceil(titleLayout.size.height.toFloat()).toInt() + titleBottomSpacingPx.coerceAtLeast(0)
    } catch (_: Exception) {
      0
    }
  }

  /**
   * Trims trailing whitespace-only phantom pages (e.g. a trailing newline at the end
   * of a chapter) and ensures contiguous page indices and non-overlapping ranges.
   */
  internal fun normalizePages(
    rawPages: List<ReaderPage>,
    fullContent: AnnotatedString
  ): List<ReaderPage> {
    if (rawPages.isEmpty()) {
      return listOf(ReaderPage(0, true, 0, fullContent.length, fullContent))
    }

    val trimmed = rawPages.toMutableList()
    while (trimmed.size > 1 &&
      trimmed.last().text.text.isBlank() &&
      trimmed.last().elements.none { it is PageElement.ImageSegment || it is PageElement.LinkSegment }
    ) {
      val removed = trimmed.removeAt(trimmed.lastIndex)
      val prev = trimmed.last()
      trimmed[trimmed.lastIndex] = prev.copy(endOffset = removed.endOffset)
    }

    // Ensure every non-empty page covers strictly forward progress without gaps
    val result = mutableListOf<ReaderPage>()
    for (page in trimmed) {
      val hasVisualContent = page.startOffset < page.endOffset ||
        page.text.isNotEmpty() ||
        page.elements.isNotEmpty()
      if (result.isEmpty()) {
        result.add(page.copy(pageIndex = 0, isFirstPage = true))
      } else if (hasVisualContent) {
        val nextIndex = result.size
        result.add(page.copy(pageIndex = nextIndex, isFirstPage = false))
      }
    }

    return result.ifEmpty { listOf(ReaderPage(0, true, 0, fullContent.length, fullContent)) }
  }

  /**
   * Safe fallback chunking when TextMeasurer throws on exceptionally large/unusual input.
   */
  internal fun fallbackPaginate(
    content: AnnotatedString,
    approxChars: Int = 420
  ): List<ReaderPage> {
    if (content.isEmpty()) {
      return listOf(ReaderPage(0, true, 0, 0, content))
    }
    val chunkSize = approxChars.coerceAtLeast(1)
    val pages = mutableListOf<ReaderPage>()
    var offset = 0
    var idx = 0
    while (offset < content.length) {
      var end = (offset + chunkSize).coerceAtMost(content.length)
      // Prefer breaking on a newline if one sits near the tail of the chunk
      if (end < content.length) {
        val nl = content.text.lastIndexOf('\n', startIndex = end - 1)
        if (nl > offset + chunkSize / 2) {
          end = nl + 1
        }
      }
      pages.add(ReaderPage(idx, idx == 0, offset, end, content.subSequence(offset, end)))
      offset = end
      idx++
    }
    return normalizePages(pages, content)
  }

  /**
   * Maps a character offset to the owning page using HALF-OPEN intervals [startOffset, endOffset)
   * so that boundary offsets (where page[i].endOffset == page[i+1].startOffset) resolve to
   * page[i+1] instead of snapping back to page[i].
   */
  fun findPageForCharOffset(pages: List<ReaderPage>, charOffset: Int): Int {
    if (pages.isEmpty()) return 0
    if (charOffset <= 0) return 0
    val firstStart = pages.first().startOffset
    if (charOffset <= firstStart) return 0
    val lastEnd = pages.last().endOffset
    if (charOffset >= lastEnd) return pages.lastIndex

    val idx = pages.indexOfFirst { page ->
      page.startOffset < page.endOffset && charOffset in page.startOffset until page.endOffset
    }
    if (idx >= 0) return idx

    // If offset lands in a skipped empty gap between pages, pick the first page starting at/after it
    val next = pages.indexOfFirst { it.endOffset > charOffset }
    return if (next >= 0) next else pages.lastIndex
  }
}
