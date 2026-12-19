package moe.boundless.kmp.reader.common

import moe.boundless.core.model.reader.PullDirection
import kotlin.test.Test
import kotlin.test.assertEquals

class PullHintPlacementTest {
    private fun edge(
        direction: PullDirection,
        vertical: Boolean,
        reverse: Boolean = false,
    ) = PullHintPlacement.edge(direction, vertical, reverse)

    private fun arrow(
        direction: PullDirection,
        vertical: Boolean,
        reverse: Boolean = false,
    ) = PullHintPlacement.arrow(direction, vertical, reverse)

    @Test
    fun `a strip pulls the next chapter from the bottom with the finger moving up`() {
        assertEquals(PullEdge.Bottom, edge(PullDirection.Next, vertical = true))
        assertEquals(PullArrow.Up, arrow(PullDirection.Next, vertical = true))
    }

    @Test
    fun `a strip pulls the previous chapter from the top with the finger moving down`() {
        assertEquals(PullEdge.Top, edge(PullDirection.Previous, vertical = true))
        assertEquals(PullArrow.Down, arrow(PullDirection.Previous, vertical = true))
    }

    @Test
    fun `a left to right page view pulls the next chapter from the right with the finger moving left`() {
        assertEquals(PullEdge.Right, edge(PullDirection.Next, vertical = false))
        assertEquals(PullArrow.Left, arrow(PullDirection.Next, vertical = false))
        assertEquals(PullEdge.Left, edge(PullDirection.Previous, vertical = false))
        assertEquals(PullArrow.Right, arrow(PullDirection.Previous, vertical = false))
    }

    @Test
    fun `a right to left page view swaps the sides`() {
        assertEquals(PullEdge.Left, edge(PullDirection.Next, vertical = false, reverse = true))
        assertEquals(PullArrow.Right, arrow(PullDirection.Next, vertical = false, reverse = true))
        assertEquals(PullEdge.Right, edge(PullDirection.Previous, vertical = false, reverse = true))
        assertEquals(PullArrow.Left, arrow(PullDirection.Previous, vertical = false, reverse = true))
    }

    @Test
    fun `reverse means nothing for a vertical view`() {
        assertEquals(PullEdge.Bottom, edge(PullDirection.Next, vertical = true, reverse = true))
    }

    @Test
    fun `the arrows turn an up arrow by quarter turns`() {
        assertEquals(listOf(0f, 90f, 180f, 270f), PullArrow.entries.map { it.degrees })
    }
}
