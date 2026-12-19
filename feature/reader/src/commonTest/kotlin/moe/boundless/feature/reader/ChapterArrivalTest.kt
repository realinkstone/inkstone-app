package moe.boundless.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class ChapterArrivalTest {
    private fun card(
        position: Int,
        count: Int,
        forward: Boolean,
    ) = ChapterArrival(1, "Chapter $position", position, count, forward)

    @Test
    fun `the place reads as a count of the list`() {
        assertEquals("3 of 120", card(3, 120, true).place)
        assertEquals("Now reading", card(3, 120, true).caption)
    }

    @Test
    fun `going forward the bar grows from the chapter left to the one reached`() {
        val forward = card(3, 10, true)
        assertEquals(0.2, forward.barFrom, 1e-9)
        assertEquals(0.3, forward.barTo, 1e-9)
    }

    @Test
    fun `going back the bar shrinks from the chapter left to the one reached`() {
        val back = card(3, 10, false)
        assertEquals(0.4, back.barFrom, 1e-9)
        assertEquals(0.3, back.barTo, 1e-9)
    }

    @Test
    fun `the bar stays inside the list at both ends and for an empty list`() {
        assertEquals(0.0, card(1, 10, true).barFrom, 1e-9)
        assertEquals(1.0, card(10, 10, true).barTo, 1e-9)
        assertEquals(1.0, card(10, 10, false).barFrom, 1e-9)
        assertEquals(0.0, card(1, 0, true).barTo, 1e-9)
    }
}
