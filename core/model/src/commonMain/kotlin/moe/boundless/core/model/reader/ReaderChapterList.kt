package moe.boundless.core.model.reader

import moe.boundless.core.model.SourceChapter
import kotlin.math.floor

/** The skip rules both readers apply to the chapter list (the comic reader settings and the novel ones share them). */
public data class ReaderChapterOptions(
    val skipChaptersMarkedRead: Boolean = false,
    val skipFilteredChapters: Boolean = false,
    val skipDuplicatedChapters: Boolean = false,
    val skipSubChapters: Boolean = false,
)

/**
 * A source's own chapter list, normalized once into real reading order and filtered by the skip settings (the Flutter
 * `ReaderChapterList`). A source never promises chronological order, so every Next and Previous, prefetch and read mark would
 * run backward on a newest-first source without this.
 *
 * The chapter the reader was asked to open bypasses every skip, because the skips exist to keep Next and Previous from landing
 * on a chapter, never to redirect a reader away from one they chose.
 */
public class ReaderChapterList private constructor(
    /** Sorted by number (ties keep the source's order) and filtered: the list Next, Previous, prefetch and the sheet walk. */
    public val chapters: List<SourceChapter>,
    /** The source's own list, unchanged. */
    public val rawChapters: List<SourceChapter>,
    /** Where the requested chapter landed in [chapters], 0 when it is not in the list. */
    public val startIndex: Int,
) {
    /** The position of [chapterId] in [rawChapters], or -1. For records written against the source's own order. */
    public fun rawIndexOf(chapterId: String): Int = rawChapters.indexOfFirst { it.id == chapterId }

    /** The position of [chapterId] in [chapters], or -1. */
    public fun indexOf(chapterId: String): Int = chapters.indexOfFirst { it.id == chapterId }

    /** Building a list. */
    public companion object {
        /**
         * Builds the list. [requestedChapterId] is the chapter being opened. [isRead] answers the Skip Chapters Marked Read
         * rule, [hidesScanlator] the Skip Filtered Chapters rule (a scanlator the content settings hide).
         */
        public fun of(
            chapters: List<SourceChapter>,
            requestedChapterId: String?,
            options: ReaderChapterOptions = ReaderChapterOptions(),
            isRead: (chapterId: String) -> Boolean = { false },
            hidesScanlator: (scanlator: String) -> Boolean = { false },
        ): ReaderChapterList {
            val sorted = chapters.sortedBy { it.number }

            // The last release of a repeated number is canonical: it is the more recent upload.
            val canonicalByNumber = HashMap<Double, Int>()
            sorted.forEachIndexed { i, chapter -> canonicalByNumber[chapter.number] = i }

            // Sub chapters group by whole number. A plain whole number chapter always wins its group; only a group with no
            // whole number entry falls back to its last .x entry.
            val canonicalByWhole = HashMap<Int, Int>()
            val hasWhole = HashSet<Int>()
            sorted.forEachIndexed { i, chapter ->
                val whole = floor(chapter.number).toInt()
                if (chapter.number == whole.toDouble()) {
                    canonicalByWhole[whole] = i
                    hasWhole.add(whole)
                } else if (whole !in hasWhole) {
                    canonicalByWhole[whole] = i
                }
            }

            fun keep(
                chapter: SourceChapter,
                index: Int,
            ): Boolean {
                if (chapter.id == requestedChapterId) return true
                if (options.skipChaptersMarkedRead && isRead(chapter.id)) return false
                if (options.skipFilteredChapters) {
                    val scanlator = chapter.scanlator
                    if (!scanlator.isNullOrEmpty() && hidesScanlator(scanlator)) return false
                }
                if (options.skipSubChapters) {
                    if (canonicalByWhole[floor(chapter.number).toInt()] != index) return false
                } else if (options.skipDuplicatedChapters && canonicalByNumber[chapter.number] != index) {
                    return false
                }
                return true
            }

            val filtered = sorted.filterIndexed { i, chapter -> keep(chapter, i) }
            val start = requestedChapterId?.let { id -> filtered.indexOfFirst { it.id == id }.takeIf { it >= 0 } } ?: 0
            return ReaderChapterList(filtered, chapters, start)
        }
    }
}

/** How chapter numbers read in the reader's labels and pull hints. */
public object ChapterNumbers {
    /** The server's rule rounded to two decimals; null for a number that is not finite, below 0 or at 100000 and over. */
    public fun normalize(value: Double?): Double? {
        if (value == null || !value.isFinite() || value < 0 || value >= MAX) return null
        return kotlin.math.round(value * 100) / 100
    }

    /** `12` or `12.5`, the way a chapter reads in a label. */
    public fun format(value: Double): String {
        val rounded = kotlin.math.round(value * 100) / 100
        if (rounded == kotlin.math.truncate(rounded)) return rounded.toLong().toString()
        val text = twoDecimals(rounded)
        return if (text.endsWith("0")) text.dropLast(1) else text
    }

    private fun twoDecimals(value: Double): String {
        val cents = kotlin.math.round(kotlin.math.abs(value) * 100).toLong()
        val sign = if (value < 0) "-" else ""
        return "$sign${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
    }

    private const val MAX = 100_000.0
}
