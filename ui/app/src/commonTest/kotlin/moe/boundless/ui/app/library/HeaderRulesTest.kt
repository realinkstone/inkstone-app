package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibraryPaging
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.feature.library.LibraryUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeaderRulesTest {
    private val tabs =
        listOf(
            LibraryTab("all", LibraryTabKind.All, null, titleCount = 40),
            LibraryTab("s1", LibraryTabKind.Shelf, "Isekai", titleCount = 12),
        )

    private fun ready(
        narrowing: LibraryNarrowing = LibraryNarrowing(),
        hasMore: Boolean = false,
        selected: String = "all",
        update: LibraryUpdateProgress = LibraryUpdateProgress.Idle,
    ): LibraryUiState =
        LibraryUiState(
            phase = LibraryPhase.Ready,
            tabs = tabs,
            selectedTabId = selected,
            totalTitles = 40,
            cards = List(5) { libraryCard("a:$it") },
            paging = LibraryPaging(hasMore = hasMore),
            narrowing = narrowing,
            update = update,
        )

    @Test
    fun `an unnarrowed list reads the title count of the tab`() {
        assertEquals(HeaderText.Titles(40), HeaderRules.of(ready()))
    }

    @Test
    fun `a shelf reads its own title count`() {
        assertEquals(HeaderText.Titles(12), HeaderRules.of(ready(selected = "s1")))
    }

    @Test
    fun `a narrowed list reads shown of total`() {
        val header = HeaderRules.of(ready(narrowing = LibraryNarrowing(progress = LibraryProgressFilter.Unread)))
        assertEquals(HeaderText.Narrowed(shown = 5, total = 40, hasMore = false), header)
    }

    @Test
    fun `a narrowed list with more pages puts a plus after the shown count`() {
        val header = HeaderRules.of(ready(narrowing = LibraryNarrowing(search = "dragon"), hasMore = true))
        assertEquals(HeaderText.Narrowed(shown = 5, total = 40, hasMore = true), header)
        assertEquals("5+", (header as HeaderText.Narrowed).shownText)
    }

    @Test
    fun `a narrowed list on its last page has no plus`() {
        val header = HeaderRules.of(ready(narrowing = LibraryNarrowing(search = "dragon"), hasMore = false)) as HeaderText.Narrowed
        assertEquals("5", header.shownText)
    }

    @Test
    fun `a facet narrows the list`() {
        val header = HeaderRules.of(ready(narrowing = LibraryNarrowing(sourceIds = setOf("x"))))
        assertEquals(HeaderText.Narrowed(5, 40, false), header)
    }

    @Test
    fun `a search of spaces does not narrow the list`() {
        assertEquals(HeaderText.Titles(40), HeaderRules.of(ready(narrowing = LibraryNarrowing(search = "   "))))
    }

    @Test
    fun `a running check shows its progress in place of the count`() {
        val header = HeaderRules.of(ready(update = LibraryUpdateProgress(running = true, total = 20, done = 7)))
        assertEquals(HeaderText.Checking(done = 7, total = 20), header)
    }

    @Test
    fun `a check that has no total yet does not replace the count`() {
        val header = HeaderRules.of(ready(update = LibraryUpdateProgress(running = true, total = 0, done = 0)))
        assertEquals(HeaderText.Titles(40), header)
    }

    @Test
    fun `nothing is said before anything has been read`() {
        assertNull(HeaderRules.of(LibraryUiState()))
    }

    @Test
    fun `nothing is said when the first page failed and no tab is known`() {
        assertNull(HeaderRules.of(LibraryUiState(phase = LibraryPhase.Failed)))
    }

    @Test
    fun `a failed first page still reads the count of a known tab`() {
        val state = LibraryUiState(phase = LibraryPhase.Failed, tabs = tabs, selectedTabId = "all", totalTitles = 40)
        assertEquals(HeaderText.Titles(40), HeaderRules.of(state))
    }

    @Test
    fun `a running check shows its progress even when the first page failed`() {
        val update = LibraryUpdateProgress(running = true, total = 20, done = 7)
        assertEquals(HeaderText.Checking(7, 20), HeaderRules.of(LibraryUiState(phase = LibraryPhase.Failed, update = update)))
    }

    @Test
    fun `an empty library says zero titles once it has loaded`() {
        val state = LibraryUiState(phase = LibraryPhase.Ready, tabs = listOf(LibraryTab("all", LibraryTabKind.All, null, 0)))
        assertEquals(HeaderText.Titles(0), HeaderRules.of(state))
    }
}
