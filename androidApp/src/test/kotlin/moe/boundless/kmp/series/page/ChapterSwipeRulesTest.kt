package moe.boundless.kmp.series.page

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterSwipeRulesTest {
    @Test
    fun `a short drag is no swipe at all`() {
        assertFalse(ChapterSwipeRules.isSideways(width = 23f, height = 0f))
        assertTrue(ChapterSwipeRules.isSideways(width = 24f, height = 0f))
    }

    @Test
    fun `a drag that is only a little more sideways than vertical is the lists`() {
        assertFalse(ChapterSwipeRules.isSideways(width = 60f, height = 40f))
        assertFalse(ChapterSwipeRules.isSideways(width = 60f, height = 28f))
        assertTrue(ChapterSwipeRules.isSideways(width = 60f, height = 27f))
    }

    @Test
    fun `a pull to the right always has an action and one to the left only when the row has one`() {
        assertEquals(SwipeEdge.Leading, ChapterSwipeRules.edge(60f, 0f, hasTrailing = false))
        assertEquals(SwipeEdge.Leading, ChapterSwipeRules.edge(60f, 0f, hasTrailing = true))
        assertNull(ChapterSwipeRules.edge(-60f, 0f, hasTrailing = false))
        assertEquals(SwipeEdge.Trailing, ChapterSwipeRules.edge(-60f, 0f, hasTrailing = true))
    }

    @Test
    fun `the row follows the finger up to the commit distance and slowly after it`() {
        assertEquals(50f, ChapterSwipeRules.pull(50f, 0f, hasTrailing = true))
        assertEquals(88f, ChapterSwipeRules.pull(88f, 0f, hasTrailing = true))
        // 8 past the commit distance moves the row 2.
        assertEquals(90f, ChapterSwipeRules.pull(96f, 0f, hasTrailing = true), 1e-4f)
    }

    @Test
    fun `the row never goes past the limit`() {
        assertEquals(ChapterSwipeRules.MAX_PULL, ChapterSwipeRules.pull(400f, 0f, hasTrailing = true))
        assertEquals(-ChapterSwipeRules.MAX_PULL, ChapterSwipeRules.pull(-400f, 0f, hasTrailing = true))
    }

    @Test
    fun `a pull to the left is negative, and none where the row has no trailing action`() {
        assertEquals(-50f, ChapterSwipeRules.pull(-50f, 0f, hasTrailing = true))
        assertEquals(0f, ChapterSwipeRules.pull(-50f, 0f, hasTrailing = false))
    }

    @Test
    fun `a drag that is not sideways moves nothing`() {
        assertEquals(0f, ChapterSwipeRules.pull(50f, 40f, hasTrailing = true))
    }

    @Test
    fun `a release fires only after the commit distance and only while still sideways`() {
        assertNull(ChapterSwipeRules.committed(87f, 0f, hasTrailing = true))
        assertEquals(SwipeEdge.Leading, ChapterSwipeRules.committed(88f, 0f, hasTrailing = true))
        assertEquals(SwipeEdge.Trailing, ChapterSwipeRules.committed(-100f, 5f, hasTrailing = true))
        assertNull(ChapterSwipeRules.committed(100f, 60f, hasTrailing = true), "the finger drifted down, so the list has it")
        assertNull(ChapterSwipeRules.committed(-100f, 0f, hasTrailing = false))
    }

    @Test
    fun `the strip says armed once letting go would fire`() {
        assertFalse(ChapterSwipeRules.isArmed(87f))
        assertTrue(ChapterSwipeRules.isArmed(88f))
        assertTrue(ChapterSwipeRules.isArmed(-90f))
    }

    @Test
    fun `the leading swipe flips the read mark and the trailing one marks up to here when it can`() {
        assertEquals(ChapterMenuAction.MarkRead, ChapterSwipeRules.leading(isRead = false))
        assertEquals(ChapterMenuAction.MarkUnread, ChapterSwipeRules.leading(isRead = true))
        assertEquals(ChapterMenuAction.MarkUpTo, ChapterSwipeRules.trailing(canMarkUpTo = true))
        assertNull(ChapterSwipeRules.trailing(canMarkUpTo = false))
    }
}
