package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey

/** What the sort sheet draws at the end of a sort row. */
internal enum class SortMark {
    /** Not the sort in force. */
    None,

    /** The sort in force, ascending. */
    Ascending,

    /** The sort in force, descending. */
    Descending,

    /** Random is in force: a check, because a shuffle has no direction. */
    Chosen,
}

/** The rows of the sort sheet. */
internal object SortRules {
    /** The sort keys in the order the Flutter sheet lists them. */
    val keys: List<LibrarySortKey> =
        listOf(
            LibrarySortKey.Title,
            LibrarySortKey.DateAdded,
            LibrarySortKey.LastRead,
            LibrarySortKey.ChapterCount,
            LibrarySortKey.TrackerScore,
            LibrarySortKey.LatestUpdated,
            LibrarySortKey.NewChapters,
            LibrarySortKey.UnreadCount,
            LibrarySortKey.ReadingProgress,
            LibrarySortKey.Random,
        )

    /** What [key]'s row shows when [sort] is in force. */
    fun markOf(
        sort: LibrarySort,
        key: LibrarySortKey,
    ): SortMark =
        when {
            sort.key != key -> SortMark.None
            key == LibrarySortKey.Random -> SortMark.Chosen
            sort.descending -> SortMark.Descending
            else -> SortMark.Ascending
        }

    /** Whether the Descending Order switch shows: a shuffle has no direction. */
    fun showsDirection(sort: LibrarySort): Boolean = sort.key != LibrarySortKey.Random
}
