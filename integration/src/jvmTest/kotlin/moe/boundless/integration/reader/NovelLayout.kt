package moe.boundless.integration.reader

import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.model.reader.novel.ProseSlice
import moe.boundless.feature.reader.ReaderEvent

/**
 * Stands in for the platform's text engine: every character is [charWidth] wide at 100 percent and every line [lineHeight] high,
 * and a line breaks after as many characters as the width holds. The shared pagination works on these numbers only (ADR 0017), so
 * a larger [percent] gives fewer characters a line and more pages, as a larger font does.
 */
internal class FixedMeasurer(
    private val percent: Double = 100.0,
    private val charWidth: Double = 7.0,
    private val lineHeight: Double = 20.0,
) : ParagraphMeasurer {
    override fun lines(
        text: String,
        width: Double,
    ): List<LineMetric> {
        val perLine = maxOf(1, (width / (charWidth * percent / 100.0)).toInt())
        if (text.isEmpty()) return emptyList()
        return (text.indices step perLine).map { LineMetric(it, minOf(text.length, it + perLine), lineHeight * percent / 100.0) }
    }
}

/** The pages [paragraphs] make in a window of [width] by [height] at [percent] of the base size. */
internal fun paginate(
    paragraphs: List<String>,
    percent: Double = 100.0,
    width: Double = 360.0,
    height: Double = 640.0,
    paragraphSpacing: Double = 14.0,
): List<List<ProseSlice>> = ProsePagination.paginate(paragraphs, FixedMeasurer(percent), width, height, paragraphSpacing)

/** What a paged renderer reports when it shows page [page] of [pages]: the first character on it and the share before that. */
internal fun pagedReport(
    paragraphs: List<String>,
    pages: List<List<ProseSlice>>,
    page: Int,
): ReaderEvent.NovelViewport {
    val anchor = ProsePagination.anchorAt(pages, page)
    val fraction = ProseDocument(paragraphs).fractionOf(anchor)
    return ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, fraction, page, pages.size)
}

/** True when page [page] of [pages] shows the character at [at]. */
internal fun showsPlace(
    pages: List<List<ProseSlice>>,
    page: Int,
    at: ProseAnchor,
): Boolean = pages[page].any { it.paragraph == at.paragraph && at.offset >= it.startOffset && at.offset < it.endOffset }
