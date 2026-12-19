package moe.boundless.feature.library.screen

import moe.boundless.core.model.library.CategorySummary
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.feature.library.LibraryUiState

/** The category rail of the Library tab (design section 5.1), the Flutter `categoryRailIds` and `resolveCategoryFilter`. */
internal object LibraryRail {
    /**
     * All, then Uncategorized when some saved title is on no shelf, then the shelves shown, each with its title count. With no
     * shelf shown the rail is All alone, and turning the All tab off drops it only while another tab is shown.
     */
    fun tabs(
        summaries: List<CategorySummary>,
        uncategorized: Int,
        total: Int,
        showAllTab: Boolean,
    ): List<LibraryTab> {
        val all = LibraryTab(LibraryUiState.ALL_TAB_ID, LibraryTabKind.All, name = null, titleCount = total)
        val shown = summaries.filter { it.category.showInLibrary }
        if (shown.isEmpty()) return listOf(all)
        val tabs = ArrayList<LibraryTab>(shown.size + 2)
        if (showAllTab) tabs += all
        if (uncategorized > 0) {
            tabs += LibraryTab(LibraryUiState.UNCATEGORIZED_TAB_ID, LibraryTabKind.Uncategorized, name = null, titleCount = uncategorized)
        }
        shown.mapTo(tabs) { LibraryTab(it.category.id, LibraryTabKind.Shelf, it.category.name, it.titleCount) }
        return tabs
    }

    /** [selected] if the rail still offers it, otherwise the first tab. */
    fun resolve(
        selected: String,
        tabs: List<LibraryTab>,
    ): String = if (tabs.any { it.id == selected }) selected else tabs.first().id

    /**
     * Why an empty last page is empty. Decided only once a last page has been read. Nothing saved is [LibraryEmptyReason.NoTitles];
     * a shelf or Uncategorized with no title on it is [LibraryEmptyReason.TabEmpty] whatever narrows; a chip, a facet or the search
     * is [LibraryEmptyReason.NoMatches]; and saved titles the rules hide are [LibraryEmptyReason.AllHidden].
     */
    fun emptyReason(
        total: Int,
        tab: LibraryTab?,
        narrowing: LibraryNarrowing,
    ): LibraryEmptyReason =
        when {
            total == 0 -> LibraryEmptyReason.NoTitles
            tab != null && tab.kind != LibraryTabKind.All && tab.titleCount == 0 -> LibraryEmptyReason.TabEmpty
            narrowing.isNarrowing -> LibraryEmptyReason.NoMatches
            else -> LibraryEmptyReason.AllHidden
        }
}
