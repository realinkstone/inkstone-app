package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryBulkAction
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibrarySelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SelectionRulesTest {
    private val running = LibraryBulkProgress(LibraryBulkAction.MarkRead, done = 1, total = 5)

    @Test
    fun `with titles picked and nothing running every action is enabled`() {
        val actions = SelectionRules.actions(selectedCount = 2, cardCount = 60, bulk = null)
        assertEquals(SelectionActions(true, true, true, true, true, true, true, true), actions)
    }

    @Test
    fun `edit details needs exactly one title picked and nothing running`() {
        assertTrue(SelectionRules.actions(selectedCount = 1, cardCount = 60, bulk = null).editDetails)
        assertFalse(SelectionRules.actions(selectedCount = 0, cardCount = 60, bulk = null).editDetails)
        assertFalse(SelectionRules.actions(selectedCount = 2, cardCount = 60, bulk = null).editDetails)
        assertFalse(SelectionRules.actions(selectedCount = 1, cardCount = 60, bulk = running).editDetails)
    }

    @Test
    fun `with nothing picked only select all and invert are enabled`() {
        val actions = SelectionRules.actions(selectedCount = 0, cardCount = 60, bulk = null)
        assertTrue(actions.selectAll && actions.invert)
        assertFalse(actions.moveToCategory || actions.markRead || actions.markUnread || actions.pin || actions.remove)
    }

    @Test
    fun `with no cards there is nothing to select or invert`() {
        val actions = SelectionRules.actions(selectedCount = 0, cardCount = 0, bulk = null)
        assertFalse(actions.selectAll)
        assertFalse(actions.invert)
    }

    @Test
    fun `while a bulk action runs every action is disabled`() {
        val actions = SelectionRules.actions(selectedCount = 3, cardCount = 60, bulk = running)
        assertEquals(SelectionActions(false, false, false, false, false, false, false, false), actions)
    }

    @Test
    fun `pin unpins when every picked title is pinned`() {
        val cards = listOf(libraryCard("a:1", pinned = true), libraryCard("a:2", pinned = true), libraryCard("a:3"))
        assertTrue(SelectionRules.pinUnpins(cards, LibrarySelection(true, setOf("a:1", "a:2"))))
    }

    @Test
    fun `pin pins when one picked title is not pinned`() {
        val cards = listOf(libraryCard("a:1", pinned = true), libraryCard("a:2"))
        assertFalse(SelectionRules.pinUnpins(cards, LibrarySelection(true, setOf("a:1", "a:2"))))
    }

    @Test
    fun `a pinned title that is not picked does not decide the pin action`() {
        val cards = listOf(libraryCard("a:1", pinned = true), libraryCard("a:2"))
        assertFalse(SelectionRules.pinUnpins(cards, LibrarySelection(true, setOf("a:2"))))
    }

    @Test
    fun `with nothing picked pin does not unpin`() {
        assertFalse(SelectionRules.pinUnpins(listOf(libraryCard("a:1", pinned = true)), LibrarySelection(true, emptySet())))
    }

    @Test
    fun `selection mode with nothing picked is left by the view`() {
        assertTrue(SelectionRules.shouldLeave(LibrarySelection(active = true, keys = emptySet())))
    }

    @Test
    fun `selection mode with a title picked stays`() {
        assertFalse(SelectionRules.shouldLeave(LibrarySelection(active = true, keys = setOf("a:1"))))
    }

    @Test
    fun `no selection mode has nothing to leave`() {
        assertFalse(SelectionRules.shouldLeave(LibrarySelection()))
    }
}
