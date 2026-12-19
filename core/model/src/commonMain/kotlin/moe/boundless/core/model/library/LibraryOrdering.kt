package moe.boundless.core.model.library

import kotlin.random.Random

/**
 * The reference for how the Library orders and narrows its rows, written over plain lists. The database answers the same
 * questions with indexes; its tests run every page against this on the same fixture, and the fakes use it directly, so
 * there is one definition of "sorted" (the Flutter `sortLibraryItems`, `applyLibraryFilters`, `matchesProgressFilter`).
 *
 * Two deliberate differences from Flutter, for one reason, so that a single index serves both directions: ties break by
 * title and then ids **in the direction of the sort** (Flutter broke them ascending whatever the direction), and a title
 * whose chapter total is not known yet sorts below one with zero chapters (Flutter read both as zero), because the
 * database stores the unknown total as -1 and an index cannot hold a NULL it can seek past. The Continue rail breaks ties the
 * same way.
 */
public object LibraryOrdering {
    /** [rows] ordered by [order], pinned titles first. [placed] is the shelf order for [LibraryOrder.Custom]: key to position. */
    public fun sort(
        rows: List<LibraryRow>,
        order: LibraryOrder,
        placed: Map<String, Int> = emptyMap(),
    ): List<LibraryRow> {
        val ordered =
            when (order) {
                is LibraryOrder.By -> rows.sortedWith(by(order.key, order.descending))
                is LibraryOrder.Progress -> progress(rows, order.descending)
                is LibraryOrder.Shuffled -> rows.sortedWith(byTitleThenId(false)).shuffled(Random(order.seed))
                is LibraryOrder.Custom -> custom(rows, placed, order.descending)
            }
        return pinnedFirst(ordered)
    }

    /** Pinned titles first, each group keeping its order. Always the outermost step. */
    public fun pinnedFirst(rows: List<LibraryRow>): List<LibraryRow> {
        if (rows.none { it.pinned }) return rows
        return rows.filter { it.pinned } + rows.filter { !it.pinned }
    }

    /** The comparator of an indexed sort: the key, then title, then ids, all in one direction. */
    public fun by(
        key: LibrarySortKey,
        descending: Boolean,
    ): Comparator<LibraryRow> {
        val primary: Comparator<LibraryRow> =
            when (key) {
                LibrarySortKey.Title -> compareBy { it.titleKey }
                LibrarySortKey.DateAdded -> compareBy { it.addedAtEpochMillis }
                LibrarySortKey.LastRead -> compareBy { it.lastReadAtEpochMillis }
                LibrarySortKey.ChapterCount -> compareBy { it.knownChapterCount ?: NO_TOTAL }
                LibrarySortKey.TrackerScore -> compareBy { it.trackerScore ?: NO_SCORE }
                LibrarySortKey.LatestUpdated -> compareBy { it.latestChapterAtEpochMillis }
                LibrarySortKey.UnreadCount -> compareBy { it.unreadCount }
                LibrarySortKey.NewChapters -> compareBy { it.newChapterCount }
                LibrarySortKey.Random, LibrarySortKey.ReadingProgress -> byTitleThenId(false)
            }
        val full = primary.then(byTitleThenId(false))
        return if (descending) full.reversed() else full
    }

    private fun byTitleThenId(descending: Boolean): Comparator<LibraryRow> {
        val ascending = compareBy<LibraryRow>({ it.titleKey }, { it.series.sourceId }, { it.series.mangaId })
        return if (descending) ascending.reversed() else ascending
    }

    /** Reading progress sinks titles with an unknown total below the known ones in both directions. */
    private fun progress(
        rows: List<LibraryRow>,
        descending: Boolean,
    ): List<LibraryRow> {
        val known = rows.filter { it.progressPermille != null }
        val unknown = rows.filter { it.progressPermille == null }.sortedWith(byTitleThenId(false))
        val knownOrder: Comparator<LibraryRow> = compareBy<LibraryRow> { it.progressPermille ?: 0 }.then(byTitleThenId(false))
        return known.sortedWith(if (descending) knownOrder.reversed() else knownOrder) + unknown
    }

    /** Placed titles in shelf order (reversed when descending), then the unplaced by title. */
    private fun custom(
        rows: List<LibraryRow>,
        placed: Map<String, Int>,
        descending: Boolean,
    ): List<LibraryRow> {
        val listed = rows.filter { it.key in placed }.sortedBy { placed.getValue(it.key) }
        val unlisted = rows.filter { it.key !in placed }.sortedWith(byTitleThenId(false))
        return (if (descending) listed.reversed() else listed) + unlisted
    }

    /** Whether [row] passes the chip. Downloaded and Tracked are decided by [downloaded] and [tracked], the facts of other slices. */
    public fun matches(
        chip: LibraryProgressFilter,
        row: LibraryRow,
        downloaded: Set<String> = emptySet(),
        tracked: Set<String> = emptySet(),
    ): Boolean =
        when (chip) {
            LibraryProgressFilter.Downloaded -> row.key in downloaded
            LibraryProgressFilter.Tracked -> row.key in tracked
            else -> LibraryStats.matchesProgress(chip, row.knownChapterCount, row.readCount)
        }

    /**
     * Whether [row] passes every facet. A title of a source that publishes both counts as a comic and as a novel. The Bookmarked
     * facet is decided by [bookmarked], the keys of the titles with a starred chapter, a fact of the preferences.
     */
    public fun matches(
        filters: LibraryFilters,
        row: LibraryRow,
        bookmarked: Set<String> = emptySet(),
    ): Boolean {
        if (filters.bookmarkedOnly && row.key !in bookmarked) return false
        if (filters.sourceIds.isNotEmpty() && row.series.sourceId !in filters.sourceIds) return false
        if (filters.statuses.isNotEmpty() && row.mangaStatus !in filters.statuses) return false
        return contentTypeMatches(filters.contentType, row)
    }

    /** The Type filter: comics is anything but a novel source, novels is a novel or a source that publishes both. */
    public fun contentTypeMatches(
        type: LibraryContentType,
        row: LibraryRow,
    ): Boolean =
        when (type) {
            LibraryContentType.All -> {
                true
            }

            LibraryContentType.Comics -> {
                row.medium != moe.boundless.core.model.SourceMedium.Novel
            }

            LibraryContentType.Novels -> {
                row.medium == moe.boundless.core.model.SourceMedium.Novel ||
                    row.medium == moe.boundless.core.model.SourceMedium.Both
            }
        }

    /**
     * Whether the lower case [query] is in the title, or the title's key is one of [also] (its display title holds the text). A
     * blank query matches everything.
     */
    public fun matchesSearch(
        row: LibraryRow,
        query: String,
        also: Set<String> = emptySet(),
    ): Boolean {
        val needle = query.trim().lowercase()
        return needle.isEmpty() || needle in row.titleKey || row.key in also
    }

    /**
     * The Continue Reading rail: titles the reader started, that are not finished, most recently read first, at most
     * [limit]. A title with read chapters and no history goes last; one with neither is left out; a title whose total is
     * unknown stays in because it cannot be told finished.
     */
    public fun continueReading(
        rows: List<LibraryRow>,
        limit: Int = CONTINUE_LIMIT,
    ): List<LibraryRow> =
        rows
            .filter { it.lastReadAtEpochMillis > 0 || it.readCount > 0 }
            .filter { !LibraryStats.isFinished(it.knownChapterCount, it.readCount) }
            .sortedWith(by(LibrarySortKey.LastRead, descending = true))
            .take(limit)

    /** The most titles the Continue Reading rail shows. */
    public const val CONTINUE_LIMIT: Int = 12

    private const val NO_SCORE: Double = -1.0
    private const val NO_TOTAL: Int = -1
}
