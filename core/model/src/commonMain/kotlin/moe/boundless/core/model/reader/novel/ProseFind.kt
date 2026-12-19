package moe.boundless.core.model.reader.novel

/** One hit of Find in Chapter: the paragraph and the character range in the original paragraph text. */
public data class ProseMatch(
    val paragraph: Int,
    val start: Int,
    val end: Int,
)

/** Find in chapter (ported from `prose_find.dart`), case insensitive over the paragraphs, in character offsets. */
public object ProseFind {
    /** Hits past this many are not collected. */
    public const val MAX_MATCHES: Int = 2000

    /** The query with whitespace runs collapsed to one space and trimmed. */
    public fun normalizeQuery(query: String): String = ProseText.normalizeQuote(query)

    private class Folded(
        val text: String,
        val starts: IntArray?,
        val ends: IntArray?,
    )

    // Lower casing can change a text's length (a capital with a combining dot), so offsets are mapped back when it does.
    private fun fold(source: String): Folded {
        val folded = source.lowercase()
        if (folded.length == source.length) return Folded(folded, null, null)
        val sb = StringBuilder()
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()
        for (i in source.indices) {
            val lowered = source[i].lowercase()
            sb.append(lowered)
            repeat(lowered.length) {
                starts.add(i)
                ends.add(i + 1)
            }
        }
        return Folded(sb.toString(), starts.toIntArray(), ends.toIntArray())
    }

    /** Every hit of [query] in [paragraphs], at most [MAX_MATCHES], in reading order. A blank query finds nothing. */
    public fun find(
        paragraphs: List<String>,
        query: String,
    ): List<ProseMatch> {
        val needle = normalizeQuery(query).lowercase()
        if (needle.isEmpty()) return emptyList()
        val matches = ArrayList<ProseMatch>()
        for (p in paragraphs.indices) {
            val folded = fold(paragraphs[p])
            var at = folded.text.indexOf(needle)
            while (at >= 0) {
                val end = at + needle.length
                val starts = folded.starts
                val ends = folded.ends
                matches.add(if (starts == null || ends == null) ProseMatch(p, at, end) else ProseMatch(p, starts[at], ends[end - 1]))
                if (matches.size >= MAX_MATCHES) return matches
                at = folded.text.indexOf(needle, at + 1)
            }
        }
        return matches
    }

    /** The index of the first hit in [paragraph] or after it, or 0 when none is. */
    public fun firstMatchFrom(
        matches: List<ProseMatch>,
        paragraph: Int,
    ): Int = matches.indexOfFirst { it.paragraph >= paragraph }.let { if (it < 0) 0 else it }

    /** The index after stepping [delta] from [current] among [count] hits, wrapping around. */
    public fun step(
        current: Int,
        delta: Int,
        count: Int,
    ): Int = if (count <= 0) 0 else ((current + delta) % count + count) % count

    /** The page that shows [match] in a paginated chapter, found through the slices' character ranges. */
    public fun pageOf(
        pages: List<List<ProseSlice>>,
        match: ProseMatch,
    ): Int = ProsePagination.pageOf(pages, ProseAnchor(match.paragraph, match.start))
}

/** A coloured run in a paragraph: a highlight, a note or a find hit, drawn by the platform. */
public data class ProseDecoration(
    val start: Int,
    val end: Int,
    /** Whatever the platform needs to style the run: a mark id, or the find hit marker. */
    val tag: String,
)

/** A piece of a paragraph between two decoration edges, with the tags of every decoration covering it. */
public data class DecoratedRun(
    val start: Int,
    val end: Int,
    val tags: List<String>,
)

/** Splits a paragraph at every edge of its decorations so each run can be styled once (ported from `decorateParagraph`). */
public object ProseDecorations {
    /** The runs of a paragraph of [length] characters. A decoration outside the text is ignored; one partly outside is clipped. */
    public fun runs(
        length: Int,
        decorations: List<ProseDecoration>,
    ): List<DecoratedRun> {
        val usable = decorations.filter { minOf(it.end, length) > maxOf(it.start, 0) }
        if (usable.isEmpty()) return listOf(DecoratedRun(0, length, emptyList()))
        val edges = HashSet<Int>()
        edges.add(0)
        edges.add(length)
        for (d in usable) {
            edges.add(maxOf(d.start, 0))
            edges.add(minOf(d.end, length))
        }
        val cuts = edges.sorted()
        return (0 until cuts.size - 1).map { i ->
            val from = cuts[i]
            val to = cuts[i + 1]
            DecoratedRun(from, to, usable.filter { it.start <= from && it.end >= to }.map { it.tag })
        }
    }
}
