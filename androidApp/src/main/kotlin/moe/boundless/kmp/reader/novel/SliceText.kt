package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.novel.ProseDecoration
import moe.boundless.core.model.reader.novel.ProseSlice

/** The part of a page's text that one slice supplies: [textStart] to [textEnd] in the page text are [start] to [end] of [paragraph]. */
internal class PageSegment(
    val paragraph: Int,
    val start: Int,
    val end: Int,
    val textStart: Int,
    val textEnd: Int,
    /** The gap to the next paragraph follows this segment (every segment but the last of a page). */
    val spacingAfter: Boolean,
)

/**
 * The text of one page: its slices' text, one paragraph after the other with a line break between, and the map from a place in it
 * back to a paragraph and an offset (ADR 0017). A scrolling paragraph is the same thing with one segment. Pure.
 */
internal class PageText(
    val text: String,
    val segments: List<PageSegment>,
) {
    /** The segment that holds [textOffset], the one before a line break counted with it. Null for no text. */
    fun segmentAt(textOffset: Int): PageSegment? {
        if (segments.isEmpty()) return null
        val at = textOffset.coerceIn(0, text.length)
        for (segment in segments) {
            if (at <= segment.textEnd) return segment
        }
        return segments.last()
    }

    /** The offset in the paragraph of [segment] that [textOffset] of the page stands for. */
    fun paragraphOffset(
        segment: PageSegment,
        textOffset: Int,
    ): Int = (segment.start + (textOffset - segment.textStart)).coerceIn(segment.start, segment.end)

    /** The offset in the page text of [offset] in [paragraph], or null when the page does not show that place. */
    fun textOffset(
        paragraph: Int,
        offset: Int,
    ): Int? {
        val segment = segments.firstOrNull { it.paragraph == paragraph && offset in it.start..it.end } ?: return null
        return segment.textStart + (offset - segment.start)
    }
}

/** Slice to text and decoration mapping of the novel pages. */
internal object SliceText {
    /** The separator between two paragraphs of a page. */
    const val BREAK: Char = '\n'

    /** The text of the page made of [slices] of [paragraphs]. */
    fun of(
        slices: List<ProseSlice>,
        paragraphs: List<String>,
    ): PageText {
        val text = StringBuilder()
        val segments = ArrayList<PageSegment>(slices.size)
        for ((i, slice) in slices.withIndex()) {
            val paragraph = paragraphs.getOrNull(slice.paragraph).orEmpty()
            val start = slice.startOffset.coerceIn(0, paragraph.length)
            val end = slice.endOffset.coerceIn(start, paragraph.length)
            if (i > 0) text.append(BREAK)
            val textStart = text.length
            text.append(paragraph, start, end)
            segments.add(PageSegment(slice.paragraph, start, end, textStart, text.length, spacingAfter = i < slices.lastIndex))
        }
        return PageText(text.toString(), segments)
    }

    /** One paragraph shown whole, as a scrolling list holds it. */
    fun whole(
        paragraphs: List<String>,
        index: Int,
    ): PageText {
        val paragraph = paragraphs.getOrNull(index).orEmpty()
        return PageText(paragraph, listOf(PageSegment(index, 0, paragraph.length, 0, paragraph.length, spacingAfter = false)))
    }

    /**
     * The decorations of [page] in its own coordinates, from the decorations of each paragraph. A decoration is cut to the stretch
     * of the paragraph the page shows, and one that falls outside it is dropped.
     */
    fun decorations(
        page: PageText,
        byParagraph: Map<Int, List<ProseDecoration>>,
    ): List<ProseDecoration> {
        if (byParagraph.isEmpty()) return emptyList()
        val out = ArrayList<ProseDecoration>()
        for (segment in page.segments) {
            val list = byParagraph[segment.paragraph] ?: continue
            for (d in list) {
                val from = maxOf(d.start, segment.start)
                val to = minOf(d.end, segment.end)
                if (to <= from) continue
                out.add(ProseDecoration(segment.textStart + (from - segment.start), segment.textStart + (to - segment.start), d.tag))
            }
        }
        return out
    }
}
