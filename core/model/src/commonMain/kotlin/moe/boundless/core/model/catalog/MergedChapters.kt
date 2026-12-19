package moe.boundless.core.model.catalog

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.migration.MigrationMatching

/** One source's chapter list of a title. */
public data class SourceChapters(
    val series: SeriesRef,
    val chapters: List<SourceChapter>,
)

/** A chapter as one source holds it. */
public data class ChapterCopy(
    val series: SeriesRef,
    val chapter: SourceChapter,
)

/** One row of the All Sources chapter list. */
public data class MergedChapter(
    /** The copy that opens: this page's source when it has the chapter, else the first source in order that does. */
    val main: ChapterCopy,
    /** The other sources holding the same chapter, in source order. */
    val others: List<ChapterCopy>,
    /** The chapter number in thousandths, or null for a chapter without one. */
    val numberKey: Int?,
) {
    public val id: String get() = "${main.series.sourceId}:${main.series.mangaId}:${main.chapter.id}"

    public val all: List<ChapterCopy> get() = listOf(main) + others
}

/**
 * Merges the chapter lists of the copies of one title by chapter number: one row per number, highest first. A source listing a
 * number twice (two groups) keeps both, each a row. Chapters without a number stay per source, after the numbered ones, in their
 * source's order. Pure.
 */
public object ChapterMerging {
    public fun merge(
        lists: List<SourceChapters>,
        primary: SeriesRef,
        sourceOrder: List<String>,
    ): List<MergedChapter> {
        val rank = HashMap<String, Int>(sourceOrder.size)
        sourceOrder.forEachIndexed { index, id -> if (id !in rank) rank[id] = index }
        val ordered =
            lists.distinctBy { it.series }.sortedWith(
                compareBy<SourceChapters> { if (it.series == primary) 0 else 1 }
                    .thenBy { rank[it.series.sourceId] ?: Int.MAX_VALUE }
                    .thenBy { it.series.sourceId }
                    .thenBy { it.series.mangaId },
            )
        val byNumber = LinkedHashMap<Int, MutableList<ChapterCopy>>()
        val unnumbered = ArrayList<MergedChapter>()
        val repeats = HashMap<Int, MutableList<MergedChapter>>()
        for (list in ordered) {
            val seen = HashSet<Int>()
            for (chapter in list.chapters) {
                val key = MigrationMatching.chapterNumberKey(chapter.number)
                if (key == null) {
                    unnumbered += MergedChapter(ChapterCopy(list.series, chapter), emptyList(), null)
                } else if (seen.add(key)) {
                    byNumber.getOrPut(key) { ArrayList(ordered.size) } += ChapterCopy(list.series, chapter)
                } else {
                    // The same number twice in one source (two groups, a part two): each stays a row of its own.
                    repeats.getOrPut(key) { ArrayList(1) } += MergedChapter(ChapterCopy(list.series, chapter), emptyList(), key)
                }
            }
        }
        val numbered =
            byNumber.entries
                .sortedByDescending { it.key }
                .flatMap { (key, copies) -> listOf(MergedChapter(copies.first(), copies.drop(1), key)) + repeats[key].orEmpty() }
        return numbered + unnumbered
    }

    /** Whether a row counts as read: any copy of its number was read on any source. [read] holds `sourceId:mangaId:chapterId`. */
    public fun isRead(
        row: MergedChapter,
        read: Set<String>,
    ): Boolean = row.all.any { "${it.series.sourceId}:${it.series.mangaId}:${it.chapter.id}" in read }
}
