package moe.boundless.feature.library.screen

import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibraryUiState

/** What the Library tab asks the pages for, and how the sort choice moves (design section 5.1). */
internal object LibraryQueries {
    /** The scope a tab id names. */
    fun scopeOf(tabId: String): LibraryScope =
        when (tabId) {
            LibraryUiState.ALL_TAB_ID -> LibraryScope.All
            LibraryUiState.UNCATEGORIZED_TAB_ID -> LibraryScope.Uncategorized
            else -> LibraryScope.Shelf(tabId)
        }

    /**
     * The query of a tab. The order is the shelf's own sort when the tab is a shelf that has one, else the Library's. The search is
     * trimmed, so text that differs only in spaces is the same query. A title the reader renamed is found by its new name too.
     */
    fun query(
        tabId: String,
        shelf: Category?,
        settings: LibrarySettings,
        narrowing: LibraryNarrowing,
        seed: Long,
        titles: TitleOverrides = TitleOverrides(),
    ): LibraryQuery =
        LibraryQuery(
            scope = scopeOf(tabId),
            order = LibraryOrder.resolve(settings.sort, shelf, seed),
            progress = narrowing.progress,
            filters = LibraryFilters(narrowing.sourceIds, narrowing.statuses, settings.contentType, narrowing.bookmarkedOnly),
            search = narrowing.search.trim(),
            alsoMatching = titles.keysMatching(narrowing.search.trim().lowercase()),
        )

    /**
     * The sort in force on a tab, for the sort sheet: the shelf's own, else the Library's. A shelf on its stored custom order has no
     * key of the Library's to show, so it reads as the Library's sort.
     */
    fun sortInForce(
        shelf: Category?,
        library: LibrarySort,
    ): LibrarySort =
        when (val order = LibraryOrder.resolve(library, shelf)) {
            is LibraryOrder.By -> LibrarySort(order.key, order.descending)
            is LibraryOrder.Progress -> LibrarySort(LibrarySortKey.ReadingProgress, order.descending)
            is LibraryOrder.Shuffled -> LibrarySort(LibrarySortKey.Random)
            is LibraryOrder.Custom -> library
        }

    /**
     * The Flutter `setSortBy`: a new key starts ascending, the key already in force reverses, and random has no direction, so
     * choosing it again changes nothing.
     */
    fun nextSort(
        current: LibrarySort,
        key: LibrarySortKey,
    ): LibrarySort =
        when {
            key != current.key -> LibrarySort(key, descending = false)
            key == LibrarySortKey.Random -> current
            else -> current.copy(descending = !current.descending)
        }
}
