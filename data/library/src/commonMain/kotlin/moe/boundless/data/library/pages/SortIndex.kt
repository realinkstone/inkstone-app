package moe.boundless.data.library.pages

import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySortKey

/**
 * The eight sorts that have an index of their own (migration 3), each with the column it sorts on. Every index ends in the tie
 * break `(titleKey, sourceId, mangaId)`, which is why a title sort has no column of its own: its key is the first term of the
 * tie break. The names are the only identifiers [LibraryPageSql] puts into a statement for a sort, so they come from here and
 * from nowhere else.
 */
internal enum class SortIndex(
    /** The column the index leads with. */
    val column: String,
    /** Whether the column holds a real number; every other sort column holds an integer. */
    val isReal: Boolean = false,
) {
    Title("titleKey"),
    Added("addedAtEpochMillis"),
    LastRead("lastReadAtEpochMillis"),
    Updated("latestChapterAtEpochMillis"),
    Unread("unreadCount"),
    New("newChapterCount"),
    Chapters("knownChapterCount"),
    Score("trackerScore", isReal = true),
    ;

    /** The value of the sort column of [row], as a cursor holds it. The unknown total and the missing score are -1, as stored. */
    fun valueOf(row: LibraryRow): Double =
        when (this) {
            Title -> 0.0
            Added -> row.addedAtEpochMillis.toDouble()
            LastRead -> row.lastReadAtEpochMillis.toDouble()
            Updated -> row.latestChapterAtEpochMillis.toDouble()
            Unread -> row.unreadCount.toDouble()
            New -> row.newChapterCount.toDouble()
            Chapters -> (row.knownChapterCount ?: NONE).toDouble()
            Score -> row.trackerScore ?: NONE.toDouble()
        }

    /** The cursor that continues a page of this index after [row]. */
    fun cursorOf(row: LibraryRow): LibraryCursor =
        LibraryCursor(
            sortValue = valueOf(row),
            titleKey = row.titleKey,
            sourceId = row.series.sourceId,
            mangaId = row.series.mangaId,
        )

    companion object {
        private const val NONE: Int = -1

        /**
         * The index of an indexed sort key. Random and reading progress have none and are ordered in memory; a stray one reads
         * as the title sort, as the reference ordering does.
         */
        fun of(key: LibrarySortKey): SortIndex =
            when (key) {
                LibrarySortKey.Title -> Title
                LibrarySortKey.DateAdded -> Added
                LibrarySortKey.LastRead -> LastRead
                LibrarySortKey.ChapterCount -> Chapters
                LibrarySortKey.TrackerScore -> Score
                LibrarySortKey.LatestUpdated -> Updated
                LibrarySortKey.UnreadCount -> Unread
                LibrarySortKey.NewChapters -> New
                LibrarySortKey.Random, LibrarySortKey.ReadingProgress -> Title
            }
    }
}

/** The direction of an indexed page, with the words it puts into a statement. One index serves both. */
internal enum class Direction(
    /** The `ORDER BY` word. */
    val keyword: String,
    /** The row value comparison that goes past a cursor in this direction. */
    val pastCursor: String,
    /** The comparison of the portable form for "the same or past" on the leading column. */
    val pastOrSame: String,
) {
    Ascending("ASC", ">", ">="),
    Descending("DESC", "<", "<="),
    ;

    companion object {
        /** The direction a query asks for. */
        fun of(descending: Boolean): Direction = if (descending) Descending else Ascending
    }
}
