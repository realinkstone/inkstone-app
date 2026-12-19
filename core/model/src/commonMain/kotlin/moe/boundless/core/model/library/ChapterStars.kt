package moe.boundless.core.model.library

import moe.boundless.core.model.SeriesRef

/**
 * The chapters a reader starred, per title (the Flutter `ChapterBookmarksStore` without its storage). Every edit returns a new
 * value and takes the time it happened at. The merge of a restore or an iCloud pull goes by chapter, with a timestamp per star and
 * a record of unstars, so it never replaces stars made since the other side was written. A star with no timestamp (written before
 * stamps existed) is never removed by a merge.
 */
public data class ChapterStars(
    /** The starred chapter ids by title key, in the order they were starred. A title with none has no entry. */
    val starred: Map<String, Set<String>> = emptyMap(),
    /** When each starred chapter was starred, by title key. */
    val stamps: Map<String, Map<String, Long>> = emptyMap(),
    /** When each chapter was unstarred, by title key. */
    val removed: Map<String, Map<String, Long>> = emptyMap(),
) {
    /** Whether [chapterId] of [series] is starred. */
    public fun isStarred(
        series: SeriesRef,
        chapterId: String,
    ): Boolean = starred[titleKey(series)]?.contains(chapterId) == true

    /** Whether [series] has a starred chapter. */
    public fun hasStarred(series: SeriesRef): Boolean = starred[titleKey(series)]?.isNotEmpty() == true

    /** The starred chapter ids of [series]. */
    public fun starredIn(series: SeriesRef): Set<String> = starred[titleKey(series)].orEmpty()

    /** The titles with at least one starred chapter. */
    public fun titles(): Set<SeriesRef> = starred.keys.mapNotNullTo(LinkedHashSet()) { seriesOf(it) }

    /** Stars or unstars one chapter. */
    public fun toggle(
        series: SeriesRef,
        chapterId: String,
        now: Long,
    ): ChapterStars = setStarred(series, listOf(chapterId), !isStarred(series, chapterId), now)

    /** Stars ([starred] true) or unstars each of [chapterIds]; the same value when nothing changes. */
    public fun setStarred(
        series: SeriesRef,
        chapterIds: Collection<String>,
        starred: Boolean,
        now: Long,
    ): ChapterStars {
        val key = titleKey(series)
        val set = LinkedHashSet(this.starred[key].orEmpty())
        val stars = LinkedHashMap(stamps[key].orEmpty())
        val gone = LinkedHashMap(removed[key].orEmpty())
        var changed = false
        for (id in chapterIds) {
            if ((id in set) == starred) continue
            changed = true
            if (starred) {
                set += id
                stars[id] = now
                gone.remove(id)
            } else {
                set -= id
                stars.remove(id)
                gone[id] = now
            }
        }
        if (!changed) return this
        return ChapterStars(
            starred = with(this.starred, key, set),
            stamps = with(stamps, key, stars),
            removed = with(removed, key, gone),
        ).trimmed()
    }

    /**
     * This value with [incoming] merged in. A star on either side stays unless an unstar newer than it says otherwise, and an
     * unstar goes by its time; the same value comes back when nothing changed.
     */
    public fun merge(incoming: ChapterStars): ChapterStars {
        val set = starred.mapValuesTo(LinkedHashMap()) { LinkedHashSet(it.value) }
        val stars = stamps.mapValuesTo(LinkedHashMap()) { LinkedHashMap(it.value) }
        val gone = removed.mapValuesTo(LinkedHashMap()) { LinkedHashMap(it.value) }
        var changed = false

        for ((title, ids) in incoming.starred) {
            for (id in ids) {
                if (set[title]?.contains(id) == true) {
                    val inStamp = incoming.stamps[title]?.get(id)
                    val local = stars[title]?.get(id)
                    if (inStamp != null && local != null && inStamp > local) {
                        stars.getValue(title)[id] = inStamp
                        changed = true
                    }
                    continue
                }
                val inStamp = incoming.stamps[title]?.get(id) ?: 0L
                val removedAt = gone[title]?.get(id)
                if (removedAt != null && removedAt >= inStamp) continue
                set.getOrPut(title) { LinkedHashSet() } += id
                if (inStamp > 0) stars.getOrPut(title) { LinkedHashMap() }[id] = inStamp
                gone[title]?.remove(id)
                changed = true
            }
        }

        for ((title, removals) in incoming.removed) {
            for ((id, removedAt) in removals) {
                if (set[title]?.contains(id) == true) {
                    val local = stars[title]?.get(id)
                    if (local == null || removedAt <= local) continue
                    set.getValue(title) -= id
                    stars[title]?.remove(id)
                    gone.getOrPut(title) { LinkedHashMap() }[id] = removedAt
                    changed = true
                } else if ((gone[title]?.get(id) ?: -1L) < removedAt) {
                    gone.getOrPut(title) { LinkedHashMap() }[id] = removedAt
                    changed = true
                }
            }
        }

        return if (changed) ChapterStars(set, stars, gone).trimmed() else this
    }

    // The maps without an empty title, and the record of unstars cut to its newest MAX_REMOVALS.
    private fun trimmed(): ChapterStars {
        val kept = removed.filterValues { it.isNotEmpty() }
        val total = kept.values.sumOf { it.size }
        val cut =
            if (total <= MAX_REMOVALS) {
                kept
            } else {
                val oldest = kept.flatMap { (title, chapters) -> chapters.map { Triple(title, it.key, it.value) } }.sortedBy { it.third }
                val drop = oldest.take(total - MAX_REMOVALS).groupBy({ it.first }, { it.second })
                kept.mapValues { (title, chapters) -> chapters - drop[title].orEmpty().toSet() }.filterValues { it.isNotEmpty() }
            }
        return ChapterStars(
            starred = starred.filterValues { it.isNotEmpty() },
            stamps = stamps.filterValues { it.isNotEmpty() },
            removed = cut,
        )
    }

    private fun <V> with(
        map: Map<String, V>,
        key: String,
        value: V,
    ): Map<String, V> = LinkedHashMap(map).also { it[key] = value }

    /** The key a title's stars are stored under, and the limit of the record of unstars. */
    public companion object {
        /** The most unstars remembered, the oldest going first. */
        public const val MAX_REMOVALS: Int = 2000

        /** The key of [series], the Flutter `extensionId|mangaId`. */
        public fun titleKey(series: SeriesRef): String = "${series.sourceId}|${series.mangaId}"

        /** The title a key names, or null when it has no separator. The source id ends at the first bar. */
        public fun seriesOf(key: String): SeriesRef? {
            val bar = key.indexOf('|')
            return if (bar < 0) null else SeriesRef(key.substring(0, bar), key.substring(bar + 1))
        }
    }
}
