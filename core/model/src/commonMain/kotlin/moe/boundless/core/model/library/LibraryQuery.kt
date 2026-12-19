package moe.boundless.core.model.library

import moe.boundless.core.model.MangaStatus

/** The sorts of the Library tab, in the order and with the names of the Flutter `LibrarySortBy`. */
public enum class LibrarySortKey {
    Title,
    DateAdded,
    LastRead,
    ChapterCount,
    TrackerScore,
    LatestUpdated,
    Random,
    UnreadCount,
    ReadingProgress,
    NewChapters,
}

/** A sort key and a direction. [descending] means nothing for [LibrarySortKey.Random]: a shuffle has no direction. */
public data class LibrarySort(
    val key: LibrarySortKey = LibrarySortKey.Title,
    val descending: Boolean = false,
)

/** Which titles a tab of the rail shows. */
public sealed interface LibraryScope {
    /** Every saved title. */
    public data object All : LibraryScope

    /** Titles filed on no shelf. */
    public data object Uncategorized : LibraryScope

    /** The titles of one shelf. */
    public data class Shelf(
        val categoryId: String,
    ) : LibraryScope
}

/** The quick filter chips under the rail. */
public enum class LibraryProgressFilter {
    All,
    Unread,
    Started,
    Completed,
    Downloaded,
    Tracked,
}

/** The Type filter. A title of a source that publishes both counts as a comic and as a novel. */
public enum class LibraryContentType {
    All,
    Comics,
    Novels,
}

/**
 * What the Filters sheet narrows the Library by. Each facet matches any of its picks, and facets combine with each other
 * and with the rail and the chips. Tags, safety levels and tracker status are not facets in this slice.
 */
public data class LibraryFilters(
    val sourceIds: Set<String> = emptySet(),
    val statuses: Set<MangaStatus> = emptySet(),
    val contentType: LibraryContentType = LibraryContentType.All,
    /** Only titles with a starred chapter. */
    val bookmarkedOnly: Boolean = false,
) {
    /** How many facets narrow the list, for the count on the filters button. */
    val activeCount: Int get() =
        (if (sourceIds.isEmpty()) 0 else 1) + (if (statuses.isEmpty()) 0 else 1) +
            (if (contentType == LibraryContentType.All) 0 else 1) + (if (bookmarkedOnly) 1 else 0)

    /** True when no facet narrows the list. */
    val isEmpty: Boolean get() = activeCount == 0

    /** Every facet cleared, keeping the Type filter, which persists across visits. */
    public fun clearedFacets(): LibraryFilters = LibraryFilters(contentType = contentType)
}

/** How a page is ordered, after the category's own sort has been resolved against the Library's. */
public sealed interface LibraryOrder {
    /** An indexed sort. [key] is never [LibrarySortKey.Random]. */
    public data class By(
        val key: LibrarySortKey,
        val descending: Boolean,
    ) : LibraryOrder

    /** The sort key [LibrarySortKey.ReadingProgress] needs a light key list; it is its own case so the repository sees it. */
    public data class Progress(
        val descending: Boolean,
    ) : LibraryOrder

    /** A stable shuffle for one [seed], chosen once per time a screen is open. */
    public data class Shuffled(
        val seed: Long,
    ) : LibraryOrder

    /** The titles of a shelf in the order the reader dragged them, unplaced titles last by title. Needs a shelf scope. */
    public data class Custom(
        val descending: Boolean,
    ) : LibraryOrder

    /** Builds the order a sort asks for. */
    public companion object {
        /** The order for [sort]. */
        public fun of(
            sort: LibrarySort,
            seed: Long = 0L,
        ): LibraryOrder =
            when (sort.key) {
                LibrarySortKey.Random -> Shuffled(seed)
                LibrarySortKey.ReadingProgress -> Progress(sort.descending)
                else -> By(sort.key, sort.descending)
            }

        /**
         * The order a tab uses: the category's own sort when it has one, else the Library's. This is the Flutter
         * `sortSpecFor`: All and Uncategorized (no [category]) and a category on [CategorySortMode.LibraryDefault] use
         * [libraryDefault].
         */
        public fun resolve(
            libraryDefault: LibrarySort,
            category: Category?,
            seed: Long = 0L,
        ): LibraryOrder {
            if (category == null) return of(libraryDefault, seed)
            val key =
                when (category.sortMode) {
                    CategorySortMode.LibraryDefault -> return of(libraryDefault, seed)
                    CategorySortMode.CustomOrder -> return Custom(category.sortDescending)
                    CategorySortMode.Title -> LibrarySortKey.Title
                    CategorySortMode.DateAdded -> LibrarySortKey.DateAdded
                    CategorySortMode.LastRead -> LibrarySortKey.LastRead
                    CategorySortMode.ChapterCount -> LibrarySortKey.ChapterCount
                    CategorySortMode.TrackerScore -> LibrarySortKey.TrackerScore
                    CategorySortMode.LatestUpdated -> LibrarySortKey.LatestUpdated
                    CategorySortMode.Random -> LibrarySortKey.Random
                    CategorySortMode.UnreadCount -> LibrarySortKey.UnreadCount
                    CategorySortMode.ReadingProgress -> LibrarySortKey.ReadingProgress
                    CategorySortMode.NewChapters -> LibrarySortKey.NewChapters
                }
            return of(LibrarySort(key, category.sortDescending), seed)
        }
    }
}

/** Everything that decides which titles a page holds and in what order. */
public data class LibraryQuery(
    val scope: LibraryScope = LibraryScope.All,
    val order: LibraryOrder = LibraryOrder.By(LibrarySortKey.Title, descending = false),
    val progress: LibraryProgressFilter = LibraryProgressFilter.All,
    val filters: LibraryFilters = LibraryFilters(),
    /** The text typed in the Library search. Blank means no search. Matches the title ignoring case. */
    val search: String = "",
    /** The [libraryKey]s of titles the search finds as well: those whose display title the reader gave holds the text. */
    val alsoMatching: Set<String> = emptySet(),
)

/**
 * Where the next page starts. [sortValue], [titleKey], [sourceId] and [mangaId] are the last row of the page in the order
 * of an indexed sort (keyset paging); [position] is the index of the next row of an ordering done in memory. A caller
 * hands a cursor back untouched.
 */
public data class LibraryCursor(
    val sortValue: Double = 0.0,
    val titleKey: String = "",
    val sourceId: String = "",
    val mangaId: String = "",
    val position: Int = 0,
)

/**
 * One page of rows, and where the next begins. [next] is null at the end. A page can hold fewer rows than were asked for
 * while [next] is not null, when the visibility rule dropped rows: the caller asks again.
 */
public data class LibraryPage(
    val rows: List<LibraryRow>,
    val next: LibraryCursor?,
)

/**
 * A rule the content gate and the not yet built features (downloaded, tracked) apply to rows after the database has
 * ordered them. The repository asks for more rows until the page is full or the table ends, so a rule that hides few titles
 * costs one query.
 */
public fun interface LibraryVisibility {
    /** Whether [row] may be shown. */
    public fun isVisible(row: LibraryRow): Boolean

    /** The rule that shows every row. */
    public companion object {
        /** Every row is visible. */
        public val All: LibraryVisibility = LibraryVisibility { true }
    }
}
