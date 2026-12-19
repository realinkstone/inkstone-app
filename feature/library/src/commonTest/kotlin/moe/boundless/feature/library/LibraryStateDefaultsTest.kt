package moe.boundless.feature.library

import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryStateDefaultsTest {
    @Test
    fun `a fresh Library waits for its first page and shows nothing`() {
        val state = LibraryUiState()

        assertEquals(LibraryPhase.Loading, state.phase)
        assertTrue(state.cards.isEmpty())
        assertTrue(state.tabs.isEmpty())
        assertEquals(LibraryUiState.ALL_TAB_ID, state.selectedTabId)
        assertEquals(LibrarySortKey.Title, state.sort.key)
        assertFalse(state.sort.descending)
        assertNull(state.emptyReason)
        assertNull(state.error)
        assertNull(state.navRequest)
        assertFalse(state.selection.active)
        assertNull(state.bulk)
    }

    @Test
    fun `a bulk action in progress names the action and how far it has got`() {
        val bulk = LibraryBulkProgress(LibraryBulkAction.MarkRead, done = 3, total = 40)

        assertEquals(LibraryBulkAction.MarkRead, LibraryUiState(bulk = bulk).bulk?.action)
        assertEquals(40, bulk.total)
    }

    @Test
    fun `narrowing is on for a chip a facet or a search and not for a type`() {
        assertFalse(LibraryNarrowing().isNarrowing)
        assertTrue(LibraryNarrowing(progress = LibraryProgressFilter.Unread).isNarrowing)
        assertTrue(LibraryNarrowing(sourceIds = setOf("a")).isNarrowing)
        assertTrue(LibraryNarrowing(search = "solo").isNarrowing)
        assertTrue(LibraryNarrowing(contentType = LibraryContentType.Novels).isNarrowing)
        assertFalse(LibraryNarrowing(search = "  ").isNarrowing)
    }

    @Test
    fun `a selection counts its keys`() {
        assertEquals(2, LibrarySelection(active = true, keys = setOf("a:1", "a:2")).count)
        assertEquals(0, LibrarySelection().count)
    }

    @Test
    fun `a fresh assignment sheet has nothing to save and is not done`() {
        val state = CategoryAssignUiState()

        assertFalse(state.isSaving)
        assertFalse(state.done)
        assertTrue(state.rows.isEmpty())
    }

    @Test
    fun `a fresh Manage Categories screen offers the All tab and has no error`() {
        val state = CategoriesUiState()

        assertTrue(state.showAllTab)
        assertNull(state.inputError)
        assertFalse(state.isLoaded)
    }
}

class LibraryUpdatesStateDefaultsTest {
    @Test
    fun `the interval row offers the Flutter choices`() {
        assertEquals(listOf(1, 3, 6, 12, 24), LibraryUpdatesUiState().intervalChoices)
    }

    @Test
    fun `the categories summary counts uncategorized as one more row`() {
        val state =
            LibraryUpdatesUiState(
                categories = listOf(TrackedCategoryRow("a", "A", tracked = true), TrackedCategoryRow("b", "B", tracked = false)),
            )

        assertEquals(2, state.includedCount)
        assertEquals(3, state.totalCount)
        assertEquals(1, state.copy(settings = state.settings.copy(excludeUncategorized = true)).includedCount)
    }
}
