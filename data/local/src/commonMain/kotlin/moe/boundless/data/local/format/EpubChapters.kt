package moe.boundless.data.local.format

/** A heading element found in a document: where it starts in the document's text, its level (1 for `h1`) and its words. */
internal class EpubHeading(
    val offset: Int,
    val level: Int,
    val title: String,
)

/** One spine document as plain text, and where things inside it start. */
internal class EpubDocText(
    /** Block separated plain text, already trimmed. */
    val text: String,
    /** An element's `id` to the offset in [text] where it starts. Only the ids a contents entry asked for are recorded. */
    val anchors: Map<String, Int> = emptyMap(),
    val headings: List<EpubHeading> = emptyList(),
    /** Where the book itself starts a new page in [text] (a MOBI page break), which is where its chapters begin. */
    val breaks: List<Int> = emptyList(),
) {
    /** The text between the page breaks as documents of their own, so a MOBI is split where its author split it. */
    fun splitAtBreaks(): List<EpubDocText> {
        val cuts = (listOf(0) + breaks.map { it.coerceIn(0, text.length) } + text.length).distinct().sorted()
        return cuts.zipWithNext().map { (from, to) ->
            val part = text.substring(from, to)
            val lead = part.length - part.trimStart().length
            val trimmed = part.trim()
            val inside =
                headings
                    .filter { it.offset in from until to }
                    .map { EpubHeading((it.offset - from - lead).coerceIn(0, trimmed.length), it.level, it.title) }
            EpubDocText(trimmed, emptyMap(), inside)
        }
    }

    companion object {
        val Empty = EpubDocText("")
    }
}

/** One table of contents entry, already pointed at a spine document. */
internal class EpubTocEntry(
    val title: String,
    /** The place of the document in the spine documents handed to [EpubChapterDetector.detect]. */
    val docIndex: Int,
    /** The `#fragment` of the entry's link, when it names a place inside the document. */
    val fragment: String? = null,
)

/**
 * Splits a book into chapters, trusting the author's own structure first:
 *
 * 1. the table of contents (EPUB 3 nav or EPUB 2 NCX), including entries that point into the middle of one big file, unless it has
 *    only two or three entries, one of its chapters is long, and the book's own structure finds twice as many;
 * 2. otherwise one chapter per spine document, small ones folded into their neighbour;
 * 3. otherwise the headings inside a book that is one single document;
 * 4. otherwise lines that read like "Chapter 12" or "Prologue".
 *
 * It falls back to the single chapter (or none, for an empty book) the book really has when none of that finds two or more.
 */
internal object EpubChapterDetector {
    /** A document shorter than this is a title page, a dedication or a divider: it joins the chapter after it. */
    const val TINY_DOC_CHARS = 120

    /** Text before the first contents entry is a chapter of its own only when there is this much of it. */
    const val FRONT_MATTER_CHARS = 200

    /** A contents with this many entries or more is trusted as it stands. */
    private const val COARSE_TOC = 4

    /** The fewest chapters a book's own structure must find to be preferred over a coarse contents. */
    private const val MIN_FINER = 4

    /** A chapter this long (about five thousand words) is too much for a coarse contents to hand over as one. */
    private const val LONG_CHAPTER_CHARS = 30_000

    private const val MAX_TITLE = 120
    private const val LINE_MAX = 90
    private const val SUBTITLE_MAX = 60

    /** Unnamed pages before the first named chapter are the front of the book only while they are short. */
    private const val FRONT_PAGES_CHARS = 6_000
    private const val SENTENCE_END = ".!?:;,\"\u201D"
    private const val HEADING_LEVELS = 3

    fun detect(
        docs: List<EpubDocText>,
        toc: List<EpubTocEntry> = emptyList(),
    ): List<EpubChapter> {
        val joined = JoinedBook(docs)

        val fromToc =
            split(
                joined.text,
                toc.mapIndexedNotNull { order, entry ->
                    if (entry.docIndex !in docs.indices) return@mapIndexedNotNull null
                    val doc = docs[entry.docIndex]
                    val inside = entry.fragment?.let { doc.anchors[it] } ?: 0
                    Start(joined.docOffsets[entry.docIndex] + inside.coerceIn(0, doc.text.length), entry.title, order)
                },
            )
        if (fromToc.size >= COARSE_TOC) return fromToc

        val bySpine by lazy { split(joined.text, spineStarts(docs, joined)) }
        val byHeadings by lazy { split(joined.text, headingStarts(docs, joined)) }
        val byPattern by lazy { split(joined.text, patternStarts(joined.text)) }

        if (fromToc.size >= 2) {
            // A contents of two or three entries (a title page and "start reading") says little about a long book. When one of its
            // chapters is long and the book's own structure finds at least twice as many chapters, that is the better guide. A short
            // book is left as its contents has it.
            if (fromToc.none { it.text.length >= LONG_CHAPTER_CHARS }) return fromToc
            val finer = listOf(bySpine, byHeadings, byPattern).firstOrNull { it.size >= MIN_FINER && it.size >= 2 * fromToc.size }
            return finer ?: fromToc
        }
        if (bySpine.size >= 2) return bySpine
        if (byHeadings.size >= 2) return byHeadings
        if (byPattern.size >= 2) return byPattern
        return bySpine
    }

    /** Every document's text in one string, a blank line between documents. */
    private class JoinedBook(
        docs: List<EpubDocText>,
    ) {
        val docOffsets = ArrayList<Int>()
        val text: String

        init {
            val buffer = StringBuilder()
            for (doc in docs) {
                if (doc.text.isEmpty()) {
                    docOffsets += buffer.length
                    continue
                }
                if (buffer.isNotEmpty()) buffer.append("\n\n")
                docOffsets += buffer.length
                buffer.append(doc.text)
            }
            text = buffer.toString()
        }
    }

    private class Start(
        val offset: Int,
        val title: String,
        /** Tie-break for entries at one position: the later one is the more specific (a chapter under its part), so it names the chapter. */
        val order: Int,
    )

    // Cuts the text at the starts into chapters. Empty segments are dropped; text ahead of the first start joins the first chapter
    // unless there is plenty of it, then it is a chapter of its own.
    private fun split(
        text: String,
        starts: List<Start>,
    ): List<EpubChapter> {
        if (starts.isEmpty() || text.isEmpty()) return emptyList()
        val sorted = starts.sortedWith(compareBy<Start> { it.offset }.thenBy { it.order })
        val distinct = ArrayList<Start>()
        for (start in sorted) {
            if (distinct.isNotEmpty() && distinct.last().offset == start.offset) {
                distinct[distinct.lastIndex] = start
            } else {
                distinct += start
            }
        }

        val chapters = ArrayList<EpubChapter>()
        for (i in distinct.indices) {
            val end = if (i + 1 < distinct.size) distinct[i + 1].offset else text.length
            val body = text.substring(distinct[i].offset.coerceAtMost(end), end).trim()
            if (body.isEmpty()) continue
            chapters += EpubChapter(distinct[i].title, body)
        }
        if (chapters.isEmpty()) return emptyList()

        val leading = text.substring(0, distinct.first().offset).trim()
        if (leading.isNotEmpty()) {
            if (leading.length >= FRONT_MATTER_CHARS) {
                chapters.add(0, EpubChapter("Front Matter", leading))
            } else {
                chapters[0] = EpubChapter(chapters.first().title, "$leading\n\n${chapters.first().text}")
            }
        }
        // Titles are what the reader navigates by: tidy them, and never leave one blank.
        return chapters.mapIndexed { index, chapter -> EpubChapter(tidyTitle(chapter.title, "Chapter ${index + 1}"), chapter.text) }
    }

    private fun tidyTitle(
        raw: String,
        fallback: String,
    ): String {
        val title = raw.replace(WHITE_SPACE, " ").trim()
        if (title.isEmpty()) return fallback
        return if (title.length > MAX_TITLE) title.substring(0, MAX_TITLE - 3) + "..." else title
    }

    // One start per spine document with text, named by its first heading, else by a "Chapter 12" line it opens with, else by its place.
    // A tiny document starts nothing: its text belongs to the chapter after it (or, at the end, the one before). Pages before the
    // first chapter that has a name of its own are the front of the book, and are one chapter.
    private fun spineStarts(
        docs: List<EpubDocText>,
        joined: JoinedBook,
    ): List<Start> {
        val starts = ArrayList<Start>()
        val generic = ArrayList<Boolean>()
        var pendingOffset: Int? = null
        var pendingHeading = ""
        var chapterNumber = 0
        docs.forEachIndexed { index, doc ->
            if (doc.text.isEmpty()) return@forEachIndexed
            if (doc.text.length < TINY_DOC_CHARS) {
                if (pendingOffset == null) {
                    pendingOffset = joined.docOffsets[index]
                    pendingHeading =
                        doc.headings
                            .firstOrNull()
                            ?.title
                            .orEmpty()
                }
                return@forEachIndexed
            }
            chapterNumber++
            val named =
                doc.headings
                    .firstOrNull()
                    ?.title
                    .orEmpty()
                    .ifBlank { leadTitle(doc.text) }
            starts += Start(pendingOffset ?: joined.docOffsets[index], named.ifBlank { "Chapter $chapterNumber" }, starts.size)
            generic += named.isBlank()
            pendingOffset = null
        }
        // Tiny documents after the last chapter are simply its end. A book of nothing but tiny documents is one chapter.
        val pending = pendingOffset
        if (starts.isEmpty() && pending != null) starts += Start(pending, pendingHeading, 0)
        val firstNamed = generic.indexOfFirst { !it }
        if (firstNamed > 0 && starts[firstNamed].offset - starts.first().offset <= FRONT_PAGES_CHARS) {
            // The unnamed pages ahead of the first named chapter are the front of the book: one chapter, not several "Chapter n".
            return listOf(Start(starts.first().offset, "Front Matter", 0)) + starts.drop(firstNamed)
        }
        return starts
    }

    // The name a document opens with when it has no heading element: a line like "CHAPTER I.", with the short line under it, if there
    // is one that reads as a title and not as a sentence ("CHAPTER I. Down the Rabbit-Hole"). Empty when it opens with anything else.
    private fun leadTitle(text: String): String {
        val lines =
            text
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(2)
                .toList()
        val first = lines.firstOrNull() ?: return ""
        if (first.length > LINE_MAX || !CHAPTER_LINE.matches(first)) return ""
        val second = lines.getOrNull(1)
        val subtitle = second?.takeIf { it.length <= SUBTITLE_MAX && it.last() !in SENTENCE_END && !CHAPTER_LINE.matches(it) }
        return if (subtitle != null) "$first $subtitle" else first
    }

    // For a book that is one big document: its headings. The level that appears most often (up to h3) marks the chapters, and any
    // heading above that level (a part) marks one too.
    private fun headingStarts(
        docs: List<EpubDocText>,
        joined: JoinedBook,
    ): List<Start> {
        val all = ArrayList<Pair<Int, EpubHeading>>()
        docs.forEachIndexed { index, doc ->
            for (heading in doc.headings) {
                if (heading.level <= HEADING_LEVELS && heading.title.isNotBlank()) {
                    all += (joined.docOffsets[index] + heading.offset.coerceIn(0, doc.text.length)) to heading
                }
            }
        }
        val counts = HashMap<Int, Int>()
        for ((_, heading) in all) counts[heading.level] = (counts[heading.level] ?: 0) + 1
        var bestLevel: Int? = null
        for (level in 1..HEADING_LEVELS) {
            val count = counts[level] ?: 0
            if (count >= 2 && (bestLevel == null || count > counts.getValue(bestLevel))) bestLevel = level
        }
        val best = bestLevel ?: return emptyList()
        return all.mapIndexedNotNull { index, (offset, heading) ->
            if (heading.level <=
                best
            ) {
                Start(offset, heading.title, index)
            } else {
                null
            }
        }
    }

    private const val NUMBER_WORDS =
        "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|" +
            "thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|first|second|third"

    private val CHAPTER_LINE =
        Regex(
            "^(?:" +
                // "Chapter 12", "Chapter XII: The Road", "Ch. 3 - Arrival"
                """(?:chapter|chap\.?|ch\.?)\s+(?:\d+|[ivxlcdm]+|$NUMBER_WORDS)\b.{0,70}""" +
                "|" +
                // "Part Two", "Book 3", "Volume I"
                """(?:part|book|volume|vol\.?)\s+(?:\d+|[ivxlcdm]+|$NUMBER_WORDS)\b.{0,60}""" +
                "|" +
                // A section that is just its own name
                """(?:prologue|epilogue|interlude|prelude|intermission|afterword|foreword|preface|introduction)[\s.:!]*""" +
                "|" +
                // 第12章, 第三話
                """第\s*[0-9零〇一二三四五六七八九十百千万两]+\s*[章话話回节節卷部].{0,40}""" +
                ")$",
            RegexOption.IGNORE_CASE,
        )

    // Short lines on their own paragraph that read like chapter headings.
    private fun patternStarts(text: String): List<Start> {
        val starts = ArrayList<Start>()
        var offset = 0
        for (paragraph in text.split("\n\n")) {
            val line = paragraph.trim()
            if (line.isNotEmpty() && line.length <= LINE_MAX && '\n' !in line && CHAPTER_LINE.matches(line)) {
                starts += Start(offset, line, starts.size)
            }
            offset += paragraph.length + 2
        }
        return starts
    }

    private val WHITE_SPACE = Regex("""\s+""")
}
