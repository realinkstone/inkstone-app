package moe.boundless.core.model.reader.novel

/** Whitespace collapsed to single spaces and trimmed, with the original offset of every kept character. */
public class NormalizedText(
    public val text: String,
    /** For each character of [text], its offset in the source. */
    public val map: IntArray,
)

/** Where a mark sits in the current paragraphs: the paragraph and the character range in it. */
public data class MarkSpan(
    val paragraph: Int,
    val start: Int,
    val end: Int,
)

/** The anchor of a new mark, built from a selection. */
public data class MarkAnchor(
    val quote: String,
    val prefix: String,
    val occurrence: Int,
    val paragraph: Int,
)

/** A mark and where it was found, or null when its text is no longer in the chapter. */
public data class MarkPlacement(
    val mark: NovelMark,
    val span: MarkSpan?,
) {
    /** Whether the mark was found. */
    public val isLocated: Boolean get() = span != null
}

/** Building and finding mark anchors (ported from `novel_marks_anchor.dart`, `prose_find.dart` and the bookmark helpers). */
public object MarkAnchors {
    /** How many characters before the quote are kept to tell repeated quotes apart. */
    public const val PREFIX_LENGTH: Int = 24

    /** The longest excerpt a bookmark stores. */
    public const val BOOKMARK_EXCERPT_LENGTH: Int = 120

    /** [source] with every whitespace run made one space and the ends trimmed, remembering where each kept character came from. */
    public fun normalizeWithMap(source: String): NormalizedText {
        val text = StringBuilder(source.length)
        val map = ArrayList<Int>(source.length)
        var pendingSpace = -1
        for (i in source.indices) {
            if (ProseText.isSpace(source[i])) {
                if (pendingSpace < 0) pendingSpace = i
            } else {
                if (pendingSpace >= 0 && text.isNotEmpty()) {
                    text.append(' ')
                    map.add(pendingSpace)
                }
                pendingSpace = -1
                text.append(source[i])
                map.add(i)
            }
        }
        return NormalizedText(text.toString(), map.toIntArray())
    }

    /**
     * The anchor of the selection [start] to [end] in [paragraph], or null for an empty or whitespace only selection or a
     * paragraph that does not exist. The selection is trimmed to its first and last non space character.
     */
    public fun build(
        paragraphs: List<String>,
        paragraph: Int,
        start: Int,
        end: Int,
    ): MarkAnchor? {
        if (paragraph < 0 || paragraph >= paragraphs.size) return null
        val source = paragraphs[paragraph]
        var from = start.coerceIn(0, source.length)
        var to = end.coerceIn(0, source.length)
        while (from < to && ProseText.isSpace(source[from])) from++
        while (to > from && ProseText.isSpace(source[to - 1])) to--
        if (from >= to) return null
        val normalized = normalizeWithMap(source)
        val first = normalized.map.indexOf(from)
        val last = normalized.map.indexOf(to - 1)
        if (first < 0 || last < first) return null
        val text = normalized.text
        val quote = text.substring(first, last + 1)
        var occurrence = 0
        var at = text.indexOf(quote)
        while (at in 0 until first) {
            occurrence++
            at = text.indexOf(quote, at + 1)
        }
        return MarkAnchor(quote, text.substring(maxOf(0, first - PREFIX_LENGTH), first), occurrence, paragraph)
    }

    /**
     * Finds each mark's text in the current paragraphs. A bookmark is skipped (see [locateBookmark]). The best candidate is
     * the one whose text before it matches the stored prefix (4), is in the stored paragraph (2) and is the stored occurrence (1).
     */
    public fun place(
        paragraphs: List<String>,
        marks: Iterable<NovelMark>,
    ): List<MarkPlacement> {
        var normalized: List<NormalizedText>? = null
        val placements = ArrayList<MarkPlacement>()
        for (mark in marks) {
            if (mark.kind == MarkKind.Bookmark) continue
            val quote = ProseText.normalizeQuote(mark.quote)
            if (quote.isEmpty()) {
                placements.add(MarkPlacement(mark, null))
                continue
            }
            val all = normalized ?: paragraphs.map(::normalizeWithMap).also { normalized = it }
            placements.add(MarkPlacement(mark, locate(all, quote, mark)))
        }
        return placements
    }

    /** Where one mark sits, or null. */
    public fun locate(
        paragraphs: List<String>,
        mark: NovelMark,
    ): MarkSpan? = place(paragraphs, listOf(mark)).firstOrNull()?.span

    private fun locate(
        paragraphs: List<NormalizedText>,
        quote: String,
        mark: NovelMark,
    ): MarkSpan? {
        var best: MarkSpan? = null
        var bestScore = -1
        for (p in paragraphs.indices) {
            val text = paragraphs[p].text
            var occurrence = 0
            var at = text.indexOf(quote)
            while (at >= 0) {
                val prefixMatches = if (mark.prefix.isEmpty()) at == 0 else text.substring(0, at).endsWith(mark.prefix)
                val score =
                    (if (prefixMatches) 4 else 0) + (if (p == mark.paragraph) 2 else 0) + (if (occurrence == mark.occurrence) 1 else 0)
                if (score > bestScore) {
                    bestScore = score
                    val map = paragraphs[p].map
                    best = MarkSpan(p, map[at], map[at + quote.length - 1] + 1)
                }
                at = text.indexOf(quote, at + 1)
                occurrence++
            }
        }
        return best
    }

    /** The excerpt a bookmark at [offset] of [paragraph] stores: the text from the offset on, collapsed, cut at a word. */
    public fun bookmarkExcerpt(
        paragraph: String,
        offset: Int,
    ): String {
        var text = ProseText.normalizeQuote(paragraph.substring(offset.coerceIn(0, paragraph.length)))
        if (text.isEmpty()) text = ProseText.normalizeQuote(paragraph)
        if (text.length <= BOOKMARK_EXCERPT_LENGTH) return text
        val cut = text.lastIndexOf(' ', BOOKMARK_EXCERPT_LENGTH)
        return text.substring(0, if (cut > BOOKMARK_EXCERPT_LENGTH / 2) cut else BOOKMARK_EXCERPT_LENGTH)
    }

    /** Where a bookmark's excerpt is now: its own paragraph if it still holds it, else the first paragraph that does. */
    public fun locateBookmark(
        paragraphs: List<String>,
        mark: NovelMark,
    ): MarkSpan? {
        val quote = ProseText.normalizeQuote(mark.quote)
        if (quote.isEmpty()) return null
        var found: MarkSpan? = null
        for (p in paragraphs.indices) {
            val normalized = normalizeWithMap(paragraphs[p])
            val at = normalized.text.indexOf(quote)
            if (at < 0) continue
            val span = MarkSpan(p, normalized.map[at], normalized.map[at + quote.length - 1] + 1)
            if (p == mark.paragraph) return span
            if (found == null) found = span
        }
        return found
    }
}
