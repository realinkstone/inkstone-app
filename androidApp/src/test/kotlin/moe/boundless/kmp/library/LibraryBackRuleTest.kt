package moe.boundless.kmp.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryBackRuleTest {
    /** Which of the Library's own handlers take the press; the shell's handler is the one that is left when this is empty. */
    private fun takers(
        searchOpen: Boolean = false,
        selectedCount: Int = 0,
        selectionActive: Boolean = selectedCount > 0,
        sidebarOpen: Boolean = false,
    ): List<String> =
        buildList {
            if (LibraryBackRule.enabled(selectedCount, sidebarOpen)) add("selection")
            if (LibraryBackRule.searchCloses(searchOpen, selectionActive, sidebarOpen)) add("search")
        }

    @Test
    fun `back is left alone with nothing selected`() {
        assertFalse(LibraryBackRule.enabled(selectedCount = 0, sidebarOpen = false))
    }

    @Test
    fun `back clears the selection when one title is selected`() {
        assertTrue(LibraryBackRule.enabled(selectedCount = 1, sidebarOpen = false))
    }

    @Test
    fun `back is left to the scaffold while the sidebar is open even with titles selected`() {
        assertFalse(LibraryBackRule.enabled(selectedCount = 3, sidebarOpen = true))
    }

    @Test
    fun `back clears the selection again once the sidebar closes`() {
        assertFalse(LibraryBackRule.enabled(selectedCount = 3, sidebarOpen = true))
        assertTrue(LibraryBackRule.enabled(selectedCount = 3, sidebarOpen = false))
    }

    @Test
    fun `a selection of any size is cleared the same way`() {
        for (count in listOf(1, 2, 60, 10_000)) {
            assertTrue(LibraryBackRule.enabled(selectedCount = count, sidebarOpen = false), "count $count")
        }
    }

    @Test
    fun `back closes an open search field when nothing is selected and the sidebar is closed`() {
        assertEquals(listOf("search"), takers(searchOpen = true))
    }

    @Test
    fun `back is left alone while the search field is closed`() {
        assertEquals(emptyList(), takers(searchOpen = false))
    }

    @Test
    fun `back clears the selection first when the search field is open behind the selection bar`() {
        assertEquals(listOf("selection"), takers(searchOpen = true, selectedCount = 2))
    }

    @Test
    fun `back closes the search field on the press after the selection is cleared`() {
        assertEquals(listOf("selection"), takers(searchOpen = true, selectedCount = 2))
        assertEquals(listOf("search"), takers(searchOpen = true, selectedCount = 0))
    }

    @Test
    fun `back closes only the sidebar when the search field is open and the sidebar is open`() {
        assertEquals(emptyList(), takers(searchOpen = true, sidebarOpen = true))
    }

    @Test
    fun `back closes the search field once the sidebar is closed`() {
        assertEquals(emptyList(), takers(searchOpen = true, sidebarOpen = true))
        assertEquals(listOf("search"), takers(searchOpen = true, sidebarOpen = false))
    }

    @Test
    fun `back leaves the sidebar first with a selection and an open search field behind it`() {
        assertEquals(emptyList(), takers(searchOpen = true, selectedCount = 2, sidebarOpen = true))
        assertEquals(listOf("selection"), takers(searchOpen = true, selectedCount = 2, sidebarOpen = false))
        assertEquals(listOf("search"), takers(searchOpen = true, selectedCount = 0, sidebarOpen = false))
    }

    @Test
    fun `a selection mode with nothing picked does not give the press to the hidden search field`() {
        assertEquals(emptyList(), takers(searchOpen = true, selectedCount = 0, selectionActive = true))
    }

    @Test
    fun `the two handlers are never on together whatever the state is`() {
        val flags = listOf(false, true)
        // Selection mode is active whenever a title is picked, and may be active with none picked for a moment.
        val selections = listOf(0 to false, 0 to true, 1 to true, 2 to true, 60 to true)
        for (searchOpen in flags) {
            for ((count, active) in selections) {
                for (sidebarOpen in flags) {
                    val on = takers(searchOpen, count, active, sidebarOpen)
                    assertTrue(on.size <= 1, "$on for search $searchOpen, picked $count, active $active, sidebar $sidebarOpen")
                }
            }
        }
    }
}
