package moe.boundless.core.model.reader.novel

/**
 * One laid out line of a paragraph as the platform's text engine broke it (TextKit 2 on Apple, `StaticLayout` on Android).
 * The shared code never measures text: it works on these character offsets and heights, so a page break, a resume position and
 * a mark are the same arithmetic on both platforms (ADR 0017).
 */
public data class LineMetric(
    /** Offset of the first character of the line in the paragraph. */
    val start: Int,
    /** Offset after the last character of the line. */
    val end: Int,
    /** The line's height in points or dp, line spacing included. */
    val height: Double,
    /** How far glyphs of this line reach above its box (tall accents), 0 when they do not. */
    val bleedAbove: Double = 0.0,
    /** How far glyphs of this line reach below its box (descenders), 0 when they do not. */
    val bleedBelow: Double = 0.0,
)

/** The text measuring the platform supplies. It is called once per paragraph and width, and the answer is cached by the caller. */
public fun interface ParagraphMeasurer {
    /** The lines of [text] set at [width]; empty only for empty text. */
    public fun lines(
        text: String,
        width: Double,
    ): List<LineMetric>
}

/** A run of whole lines of one paragraph placed on a page. */
public data class ProseSlice(
    val paragraph: Int,
    /** Offset of the first character shown, in the paragraph. */
    val startOffset: Int,
    /** Offset after the last character shown. */
    val endOffset: Int,
    /** Where the slice starts in the paragraph's own layout, in points. */
    val top: Double,
    val height: Double,
    val startsParagraph: Boolean,
    val endsParagraph: Boolean,
    /** How far the clip window reaches into the slice above (positive) or past the slice's start (negative) so no glyph is cut. */
    val clipTop: Double = 0.0,
    /** How far the clip window reaches past the slice's bottom. */
    val clipBottom: Double = 0.0,
)

/** A place in a chapter that survives a change of font, size or window: a paragraph and a character offset in it. */
public data class ProseAnchor(
    val paragraph: Int,
    val offset: Int,
)

/** Paginating a chapter and finding the page of a place (ported from `prose_pagination.dart`, in character offsets). */
public object ProsePagination {
    /** A lone first line at the foot of a page moves over, and a lone last line on the next page takes one more line along. */
    private const val KEEP_TOGETHER = 2

    /** Layout error allowed when deciding whether a line fits. */
    private const val EPSILON = 0.5

    /** Glyph bleed is capped at this share of the shortest line. */
    private const val MAX_BLEED_SHARE = 0.3

    /**
     * Breaks [paragraphs] into pages of [maxHeight], lines never split: a page ends on a line boundary. The spacing between
     * paragraphs is [paragraphSpacing], dropped at the top of a page. At least one page comes back, empty for no text.
     */
    public fun paginate(
        paragraphs: List<String>,
        measurer: ParagraphMeasurer,
        maxWidth: Double,
        maxHeight: Double,
        paragraphSpacing: Double,
    ): List<List<ProseSlice>> {
        val pages = ArrayList<List<ProseSlice>>()
        var page = ArrayList<ProseSlice>()
        var used = 0.0

        fun closePage() {
            if (page.isEmpty()) return
            pages.add(page)
            page = ArrayList()
            used = 0.0
        }

        val width = if (maxWidth > 0) maxWidth else 1.0
        for (p in paragraphs.indices) {
            val lines = measurer.lines(paragraphs[p], width).ifEmpty { listOf(LineMetric(0, 0, 0.0)) }
            val tops = DoubleArray(lines.size)
            for (i in 1 until lines.size) tops[i] = tops[i - 1] + lines[i - 1].height
            val bleedAbove = lines.maxOf { it.bleedAbove }
            val bleedBelow = lines.maxOf { it.bleedBelow }
            val cap = lines.minOf { it.height } * MAX_BLEED_SHARE
            val above = minOf(bleedAbove, cap)
            val below = minOf(bleedBelow, cap)

            var line = 0
            while (line < lines.size) {
                val spacing = if (line == 0 && page.isNotEmpty()) paragraphSpacing else 0.0
                val room = maxHeight - used - spacing + EPSILON
                var fit = 0
                var height = 0.0
                while (line + fit < lines.size && height + lines[line + fit].height <= room) {
                    height += lines[line + fit].height
                    fit++
                }
                val left = lines.size - line - fit
                if (line == 0 && fit < KEEP_TOGETHER && left > 0 && page.isNotEmpty()) fit = 0
                if (left > 0 && left < KEEP_TOGETHER && fit > KEEP_TOGETHER) fit -= KEEP_TOGETHER - left
                if (fit == 0) {
                    if (page.isEmpty()) {
                        fit = 1
                    } else {
                        closePage()
                        continue
                    }
                }
                height = 0.0
                for (i in line until line + fit) height += lines[i].height
                page.add(
                    ProseSlice(
                        paragraph = p,
                        startOffset = lines[line].start,
                        endOffset = lines[line + fit - 1].end,
                        top = tops[line],
                        height = height,
                        startsParagraph = line == 0,
                        endsParagraph = line + fit == lines.size,
                        clipTop = if (line == 0) -above else below,
                        clipBottom = below,
                    ),
                )
                used += spacing + height
                line += fit
                if (line < lines.size) closePage()
            }
        }
        closePage()
        return pages.ifEmpty { listOf(emptyList()) }
    }

    /** The place at the top of page [index]: the first character it shows. Past the end it is the end of the last paragraph. */
    public fun anchorAt(
        pages: List<List<ProseSlice>>,
        index: Int,
    ): ProseAnchor {
        if (index <= 0 || pages.isEmpty()) return ProseAnchor(0, 0)
        if (index >= pages.size || pages[index].isEmpty()) {
            val last = pages.last().lastOrNull() ?: return ProseAnchor(0, 0)
            return ProseAnchor(last.paragraph, last.endOffset)
        }
        val first = pages[index].first()
        return ProseAnchor(first.paragraph, first.startOffset)
    }

    /** The page that shows [anchor]: the first page with a slice that ends after it. The last page for a place past the end. */
    public fun pageOf(
        pages: List<List<ProseSlice>>,
        anchor: ProseAnchor,
    ): Int {
        if (pages.isEmpty()) return 0
        for (i in pages.indices) {
            for (slice in pages[i]) {
                if (slice.paragraph > anchor.paragraph || (slice.paragraph == anchor.paragraph && slice.endOffset > anchor.offset)) return i
            }
        }
        return pages.size - 1
    }

    /** The page index after a re layout that keeps the reader at the same place in the text. */
    public fun reflowedPageIndex(
        old: List<List<ProseSlice>>,
        index: Int,
        fresh: List<List<ProseSlice>>,
    ): Int = pageOf(fresh, anchorAt(old, index))

    /**
     * The page a paged resume opens on for a chapter of [pageCount] pages given a recorded progress [fraction]. The paged
     * writers of the Flutter app recorded the page's trailing edge, `(page + 1) / pageCount`, so page `p` recovers as
     * `round(fraction * pageCount) - 1`. This also snaps a scroll mode fraction to the nearest page. Stored history rows from
     * the Flutter app go through it; rows this app writes are character fractions ([ProseDocument.fractionOf]).
     */
    public fun resumePage(
        fraction: Double,
        pageCount: Int,
    ): Int {
        val last = maxOf(0, pageCount - 1)
        if (pageCount <= 1 || fraction <= 0) return 0
        if (fraction >= 1) return last
        return (kotlin.math.round(fraction * pageCount).toInt() - 1).coerceIn(0, last)
    }
}

/**
 * A chapter's paragraphs with the arithmetic that turns a place into a progress fraction and back. The fraction is the share
 * of the chapter's characters before the place, so it does not move when the font, the size or the window changes, unlike a
 * page count. This is what the reader writes into the reading history for a novel.
 */
public class ProseDocument(
    public val paragraphs: List<String>,
) {
    private val before = IntArray(paragraphs.size + 1)

    init {
        for (i in paragraphs.indices) before[i + 1] = before[i] + paragraphs[i].length
    }

    /** The number of characters in the chapter. */
    public val length: Int get() = before[paragraphs.size]

    /** The share of the chapter before [anchor], 0 to 1. */
    public fun fractionOf(anchor: ProseAnchor): Double {
        if (length == 0 || paragraphs.isEmpty()) return 0.0
        val p = anchor.paragraph.coerceIn(0, paragraphs.size - 1)
        val offset = anchor.offset.coerceIn(0, paragraphs[p].length)
        return (before[p] + offset).toDouble() / length
    }

    /** The place [fraction] of the way through the chapter. */
    public fun anchorAt(fraction: Double): ProseAnchor {
        if (length == 0 || paragraphs.isEmpty()) return ProseAnchor(0, 0)
        val target = (fraction.coerceIn(0.0, 1.0) * length).toInt().coerceAtMost(length)
        var p = 0
        while (p < paragraphs.size - 1 && before[p + 1] <= target) p++
        return ProseAnchor(p, (target - before[p]).coerceIn(0, paragraphs[p].length))
    }
}
