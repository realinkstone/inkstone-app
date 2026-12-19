package moe.boundless.ui.app.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScrollRulesTest {
    @Test
    fun `a page below the header goes back to the shelves`() = assertEquals(1, ScrollRules.landing(current = 40, settle = 1))

    @Test
    fun `a page at or above the shelves stays where it is`() {
        assertEquals(0, ScrollRules.landing(current = 0, settle = 1))
        assertEquals(1, ScrollRules.landing(current = 1, settle = 1))
    }

    @Test
    fun `the shelves are the last of the items above the cards`() {
        assertEquals(1, ScrollRules.settleIndex(leadingCount = 2))
        assertEquals(0, ScrollRules.settleIndex(leadingCount = 1))
        assertEquals(0, ScrollRules.settleIndex(leadingCount = 0))
    }

    @Test
    fun `the shelves pin once they scroll off the top`() {
        assertFalse(ScrollRules.pinned(index = 0, offset = 300, railIndex = 1), "still on the header")
        assertFalse(ScrollRules.pinned(index = 1, offset = 0, railIndex = 1), "the shelves stand at the top")
        assertTrue(ScrollRules.pinned(index = 1, offset = 1, railIndex = 1), "the shelves began to leave")
        assertTrue(ScrollRules.pinned(index = 2, offset = 0, railIndex = 1), "the cards are at the top")
    }

    @Test
    fun `with no header the shelves are the first item and pin when moved`() {
        assertFalse(ScrollRules.pinned(index = 0, offset = 0, railIndex = 0))
        assertTrue(ScrollRules.pinned(index = 0, offset = 5, railIndex = 0))
    }

    @Test
    fun `the bar says its title when there is no headline or the headline has gone`() {
        assertTrue(ScrollRules.titleShown(headerShown = false, index = 0, offset = 0, gonePx = 100f))
        assertFalse(ScrollRules.titleShown(headerShown = true, index = 0, offset = 50, gonePx = 100f))
        assertTrue(ScrollRules.titleShown(headerShown = true, index = 0, offset = 101, gonePx = 100f))
        assertTrue(ScrollRules.titleShown(headerShown = true, index = 1, offset = 0, gonePx = 100f))
    }
}
