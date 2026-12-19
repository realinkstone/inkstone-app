package moe.boundless.core.model

/**
 * "Mark up to here": the chapter and every chapter before it in reading order, whatever order the source listed them in. A source
 * never promises an order, and many list the newest chapter first, so the order is read from the chapters themselves: their
 * numbers, else the number in their names, else their release times, and only when none of those tell it, the source's own order.
 * Pure, so a test pins each step.
 */
public object ChapterRange {
    /** The ids of [chapterId] and every chapter before it in reading order, or null when [chapters] does not hold it. */
    public fun idsThrough(
        chapters: List<SourceChapter>,
        chapterId: String,
    ): List<String>? {
        val at = chapters.indexOfFirst { it.id == chapterId }
        if (at < 0) return null
        val order = readingOrder(chapters)
        return order.subList(0, order.indexOf(at) + 1).map { chapters[it].id }
    }

    /** The indices of [chapters] from the first to read to the last. Ties keep the source's order. */
    public fun readingOrder(chapters: List<SourceChapter>): List<Int> {
        val indices = chapters.indices
        if (varies(chapters.map { it.number })) return indices.sortedWith(compareBy<Int> { chapters[it].number }.thenBy { it })
        val named = chapters.map { nameNumber(it.name) }
        if (named.all { it != null } && varies(named.filterNotNull())) {
            return indices.sortedWith(compareBy<Int> { named[it] }.thenBy { it })
        }
        val times = chapters.map { it.timeEpochMillis }
        if (times.all { it != null } && varies(times.filterNotNull())) {
            return indices.sortedWith(compareBy<Int> { times[it] }.thenBy { it })
        }
        return indices.toList()
    }

    // Numbers tell the order only when they differ: a source with no chapter numbers reports 0 for all of them.
    private fun <T> varies(values: List<T>): Boolean = values.distinct().size > 1

    private val numberInName = Regex("""\d+(?:\.\d+)?""")

    /** The first number written in a chapter's name, such as 369 in "Chapter 369 - The Gate", or null when it has none. */
    internal fun nameNumber(name: String): Double? = numberInName.find(name)?.value?.toDoubleOrNull()
}
