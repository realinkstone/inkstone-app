package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibraryProgressFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChipSwipeRulesTest {
    private val threshold = 100f

    @Test
    fun `a swipe to the left goes to the next pill`() {
        assertEquals(LibraryProgressFilter.Started, ChipSwipeRules.target(LibraryProgressFilter.Unread, -150f, threshold))
    }

    @Test
    fun `a swipe to the right goes to the pill before`() {
        assertEquals(LibraryProgressFilter.Unread, ChipSwipeRules.target(LibraryProgressFilter.Started, 150f, threshold))
    }

    @Test
    fun `a short drag moves nothing`() {
        assertNull(ChipSwipeRules.target(LibraryProgressFilter.Unread, -99f, threshold))
    }

    @Test
    fun `the first and last pills stay put at their ends`() {
        assertNull(ChipSwipeRules.target(LibraryProgressFilter.All, 200f, threshold))
        assertNull(ChipSwipeRules.target(LibraryProgressFilter.Tracked, -200f, threshold))
    }

    @Test
    fun `a swipe over the titles steps the shelves and stops at the ends`() {
        val ids = listOf("all", "a", "b")
        assertEquals("a", ChipSwipeRules.shelf(ids, "all", -150f, threshold))
        assertEquals("a", ChipSwipeRules.shelf(ids, "b", 150f, threshold))
        assertNull(ChipSwipeRules.shelf(ids, "b", -150f, threshold))
        assertNull(ChipSwipeRules.shelf(ids, "all", 150f, threshold))
    }

    @Test
    fun `a selected shelf that is gone counts as the first`() {
        assertEquals("a", ChipSwipeRules.shelf(listOf("all", "a"), "missing", -150f, threshold))
    }
}
