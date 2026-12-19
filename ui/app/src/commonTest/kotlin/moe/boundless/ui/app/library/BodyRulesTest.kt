package moe.boundless.ui.app.library

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryLook
import moe.boundless.feature.library.LibraryPaging
import moe.boundless.feature.library.LibrarySelection
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.feature.library.LibraryUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BodyRulesTest {
    private val failure = ScreenError("Could not read the library.", ErrorKind.Storage)

    @Test
    fun `an empty list with no reason and no error shows progress and never a blank`() {
        assertEquals(LibraryBody.Loading, BodyRules.bodyOf(LibraryUiState()))
    }

    @Test
    fun `an undecided list stays progress while a check runs`() {
        val state = LibraryUiState(update = LibraryUpdateProgress(running = true, total = 3, done = 1))
        assertEquals(LibraryBody.Loading, BodyRules.bodyOf(state))
    }

    @Test
    fun `an empty list with a decided reason shows that empty state`() {
        val state = LibraryUiState(emptyReason = LibraryEmptyReason.NoMatches)
        assertEquals(LibraryBody.Empty(LibraryEmptyReason.NoMatches), BodyRules.bodyOf(state))
    }

    @Test
    fun `a failed first page shows the error with retry`() {
        assertEquals(LibraryBody.Failed(failure), BodyRules.bodyOf(LibraryUiState(error = failure)))
    }

    @Test
    fun `cards win over everything else`() {
        val state = LibraryUiState(cards = listOf(libraryCard()), error = failure, emptyReason = LibraryEmptyReason.TabEmpty)
        assertEquals(LibraryBody.Cards, BodyRules.bodyOf(state))
    }

    @Test
    fun `a failed later page is the footer and not the body`() {
        val state = LibraryUiState(cards = listOf(libraryCard()), paging = LibraryPaging(error = failure))
        assertEquals(LibraryBody.Cards, BodyRules.bodyOf(state))
        assertEquals(LibraryFooter.Failed(failure), BodyRules.footerOf(state.paging))
    }

    @Test
    fun `the footer shows the spinner of the next page`() {
        assertEquals(LibraryFooter.Loading, BodyRules.footerOf(LibraryPaging(isLoadingMore = true)))
    }

    @Test
    fun `a failed page outranks the spinner`() {
        assertEquals(LibraryFooter.Failed(failure), BodyRules.footerOf(LibraryPaging(isLoadingMore = true, error = failure)))
    }

    @Test
    fun `the end of the list has no footer`() {
        assertEquals(LibraryFooter.None, BodyRules.footerOf(LibraryPaging(hasMore = false)))
    }

    private val shelves =
        listOf(LibraryTab("all", LibraryTabKind.All, null, 3), LibraryTab("s1", LibraryTabKind.Shelf, "Isekai", 2))

    @Test
    fun `the rail shows when a shelf is shown and the chips are on`() {
        assertTrue(BodyRules.railVisible(LibraryUiState(tabs = shelves, look = LibraryLook(showFilterChips = true))))
    }

    @Test
    fun `the rail is hidden with the chips off`() {
        assertFalse(BodyRules.railVisible(LibraryUiState(tabs = shelves, look = LibraryLook(showFilterChips = false))))
    }

    @Test
    fun `the rail is hidden when All is the only tab`() {
        val state = LibraryUiState(tabs = shelves.take(1), look = LibraryLook(showFilterChips = true))
        assertFalse(BodyRules.railVisible(state))
    }

    @Test
    fun `the rail shows for a single shelf when the All tab is off`() {
        val state = LibraryUiState(tabs = shelves.drop(1), look = LibraryLook(showFilterChips = true))
        assertTrue(BodyRules.railVisible(state))
    }

    private val rail: List<ContinueCard> = listOf(continueCard("a:1"))

    @Test
    fun `the Continue row shows when the holder offers it`() {
        assertTrue(BodyRules.continueVisible(LibraryUiState(continueReading = rail)))
    }

    @Test
    fun `the Continue row is hidden when the holder offers none`() {
        assertFalse(BodyRules.continueVisible(LibraryUiState()))
    }

    @Test
    fun `the Continue row is hidden while titles are being picked`() {
        assertFalse(BodyRules.continueVisible(LibraryUiState(continueReading = rail, selection = LibrarySelection(active = true))))
    }
}
