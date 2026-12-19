package moe.boundless.core.model.library.duplicates

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey

/** What the library knows about one saved title, for ranking it against its copies. */
public data class TitleWeight(
    /** Chapters read. */
    val reads: Int = 0,
    /** History rows. */
    val history: Int = 0,
    val tracked: Boolean = false,
    /** Whether the title's source is installed (or is the local source), so the title opens. */
    val installed: Boolean = false,
)

/** One saved title as the finder reads it. */
public data class DuplicateCandidate(
    val series: SeriesRef,
    val sourceLabel: String,
    val title: String,
    /** True for a novel, false for a comic, null when the title does not say. */
    val novel: Boolean?,
    /** A file on this device rather than a source. */
    val local: Boolean,
    val addedAtEpochMillis: Long,
    val pinned: Boolean,
    val weight: TitleWeight = TitleWeight(),
) {
    public val key: String get() = libraryKey(series)
}

/** One book held more than once: the title to keep, and the titles that go into it. */
public data class DuplicateGroup(
    val keeper: DuplicateCandidate,
    val others: List<DuplicateCandidate>,
) {
    public val all: List<DuplicateCandidate> get() = listOf(keeper) + others

    /** The same group with fewer titles, or null when none would be left to merge. */
    public fun keeping(kept: Set<String>): DuplicateGroup? {
        val left = others.filter { it.key in kept }
        return if (left.isEmpty()) null else DuplicateGroup(keeper, left)
    }
}

// Best keeper first: a real source over a local file, an installed source over one that is not, then the most read, the most
// history, a tracker link, the earliest added, the smallest key.
private val keeperOrder: Comparator<DuplicateCandidate> =
    Comparator { a, b ->
        var order = a.local.compareTo(b.local)
        if (order == 0) order = b.weight.installed.compareTo(a.weight.installed)
        if (order == 0) order = b.weight.reads.compareTo(a.weight.reads)
        if (order == 0) order = b.weight.history.compareTo(a.weight.history)
        if (order == 0) order = b.weight.tracked.compareTo(a.weight.tracked)
        if (order == 0) order = a.addedAtEpochMillis.compareTo(b.addedAtEpochMillis)
        if (order == 0) order = a.key.compareTo(b.key)
        order
    }

private fun mediumsMatch(
    a: Boolean?,
    b: Boolean?,
): Boolean = a == null || b == null || a == b

private class Entry(
    val item: DuplicateCandidate,
    val name: NormalizedTitle,
)

/**
 * The groups of [items] that are one book, best keeper first in each, groups in title order. A title joins the keeper it is the
 * same book as (see [sameBook]), never a chain of lookalikes, and never across a novel and a comic: a title that does not say
 * which it is joins either.
 */
public fun findDuplicateGroups(items: Iterable<DuplicateCandidate>): List<DuplicateGroup> {
    val buckets = LinkedHashMap<String, MutableList<Entry>>()
    for (item in items) {
        val name = normalizeTitle(item.title)
        if (name.isEmpty || codePointCount(name.compact) < MIN_BOOK_TITLE_LENGTH) continue
        buckets.getOrPut(name.compact) { ArrayList(2) } += Entry(item, name)
    }
    val groups = ArrayList<DuplicateGroup>()
    for (bucket in buckets.values) {
        if (bucket.size < 2) continue
        bucket.sortWith { a, b -> keeperOrder.compare(a.item, b.item) }
        val taken = HashSet<Int>()
        for (i in bucket.indices) {
            if (i in taken) continue
            taken += i
            val others = ArrayList<DuplicateCandidate>()
            var novel = bucket[i].item.novel
            for (j in i + 1 until bucket.size) {
                if (j in taken) continue
                if (!mediumsMatch(novel, bucket[j].item.novel)) continue
                if (sameBook(bucket[i].name, bucket[j].name)) {
                    taken += j
                    others += bucket[j].item
                    if (novel == null) novel = bucket[j].item.novel
                }
            }
            if (others.isNotEmpty()) groups += DuplicateGroup(bucket[i].item, others)
        }
    }
    groups.sortWith(compareBy<DuplicateGroup> { it.keeper.title.lowercase() }.thenBy { it.keeper.key })
    return groups
}
