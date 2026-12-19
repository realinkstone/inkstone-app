package moe.boundless.kmp.history.screen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The day card of the History list, drawn one row at a time (Flutter's `_CardEdgeClip`). */
class GroupEdgesTest {
    @Test
    fun `a lone row carries all four corners`() {
        assertEquals(GroupEdge.Only, GroupEdges.of(index = 0, count = 1))
        assertTrue(GroupEdges.roundsTop(GroupEdge.Only))
        assertTrue(GroupEdges.roundsBottom(GroupEdge.Only))
    }

    @Test
    fun `the first row carries the top corners only`() {
        val edge = GroupEdges.of(index = 0, count = 4)
        assertEquals(GroupEdge.First, edge)
        assertTrue(GroupEdges.roundsTop(edge))
        assertFalse(GroupEdges.roundsBottom(edge))
    }

    @Test
    fun `the last row carries the bottom corners only`() {
        val edge = GroupEdges.of(index = 3, count = 4)
        assertEquals(GroupEdge.Last, edge)
        assertFalse(GroupEdges.roundsTop(edge))
        assertTrue(GroupEdges.roundsBottom(edge))
    }

    @Test
    fun `a row between has no corners`() {
        val edge = GroupEdges.of(index = 2, count = 4)
        assertEquals(GroupEdge.Middle, edge)
        assertFalse(GroupEdges.roundsTop(edge))
        assertFalse(GroupEdges.roundsBottom(edge))
    }

    @Test
    fun `two rows are a first and a last`() {
        assertEquals(GroupEdge.First, GroupEdges.of(0, 2))
        assertEquals(GroupEdge.Last, GroupEdges.of(1, 2))
    }

    @Test
    fun `every row after the first has a divider above it`() {
        assertFalse(GroupEdges.dividerAbove(GroupEdge.Only))
        assertFalse(GroupEdges.dividerAbove(GroupEdge.First))
        assertTrue(GroupEdges.dividerAbove(GroupEdge.Middle))
        assertTrue(GroupEdges.dividerAbove(GroupEdge.Last))
    }

    @Test
    fun `the border runs along the top and bottom where the corners are`() {
        for (edge in GroupEdge.entries) {
            assertEquals(GroupEdges.roundsTop(edge), GroupEdges.borderTop(edge))
            assertEquals(GroupEdges.roundsBottom(edge), GroupEdges.borderBottom(edge))
        }
    }

    @Test
    fun `a count of zero or a stray index still gives an edge`() {
        assertEquals(GroupEdge.Only, GroupEdges.of(0, 0))
        assertEquals(GroupEdge.First, GroupEdges.of(-1, 3))
        assertEquals(GroupEdge.Last, GroupEdges.of(9, 3))
    }
}
