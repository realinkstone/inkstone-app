package moe.boundless.kmp.ui.panel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The placement rules of the cover corner stack, ported from the Dart `CornerBadgeStack` tests. */
class CornerStacksTest {
    private val width = 120
    private val height = 180
    private val inset = 6
    private val gap = 4

    @Test
    fun `the four corners hold the inset and the lift`() {
        val chipW = 30
        val chipH = 14
        val lift = 10
        // Top start: 6 from the top and 6 from the start edge.
        assertEquals(6, CornerStacks.x(BadgeCorner.TopStart, width, inset, chipW))
        assertEquals(6, CornerStacks.y(BadgeCorner.TopStart, height, inset, lift, chipH, stacked = 0))
        // Top end: 6 from the end edge, 6 from the top.
        assertEquals(width - 6 - chipW, CornerStacks.x(BadgeCorner.TopEnd, width, inset, chipW))
        assertEquals(6, CornerStacks.y(BadgeCorner.TopEnd, height, inset, lift, chipH, stacked = 0))
        // Bottom corners ride up by the lift: 6 plus 10 from the bottom.
        assertEquals(height - 16 - chipH, CornerStacks.y(BadgeCorner.BottomStart, height, inset, lift, chipH, stacked = 0))
        assertEquals(6, CornerStacks.x(BadgeCorner.BottomStart, width, inset, chipW))
        assertEquals(height - 16 - chipH, CornerStacks.y(BadgeCorner.BottomEnd, height, inset, lift, chipH, stacked = 0))
        assertEquals(width - 6 - chipW, CornerStacks.x(BadgeCorner.BottomEnd, width, inset, chipW))
    }

    @Test
    fun `two chips in one top corner stack without overlapping`() {
        val h = 14
        val first = CornerStacks.y(BadgeCorner.TopStart, height, inset, 0, h, stacked = 0)
        val second = CornerStacks.y(BadgeCorner.TopStart, height, inset, 0, h, stacked = h + gap)
        assertTrue(second >= first + h, "the second chip starts below the first")
        assertEquals(h + gap, second - first)
        assertEquals(
            CornerStacks.x(BadgeCorner.TopStart, width, inset, 30),
            CornerStacks.x(BadgeCorner.TopStart, width, inset, 40),
            "chips of a start corner share the start edge",
        )
    }

    @Test
    fun `a bottom corner puts the first chip lowest`() {
        val h = 14
        val first = CornerStacks.y(BadgeCorner.BottomEnd, height, inset, 0, h, stacked = 0)
        val second = CornerStacks.y(BadgeCorner.BottomEnd, height, inset, 0, h, stacked = h + gap)
        assertTrue(first > second, "the first chip is lower")
        assertTrue(second + h <= first, "they do not overlap")
        assertEquals(h + gap, first - second)
    }

    @Test
    fun `chips of an end corner share the end edge`() {
        val a = CornerStacks.x(BadgeCorner.TopEnd, width, inset, itemWidth = 24)
        val b = CornerStacks.x(BadgeCorner.TopEnd, width, inset, itemWidth = 40)
        assertEquals(a + 24, b + 40)
    }

    @Test
    fun `the end corners swap sides when reading right to left`() {
        assertEquals(6, CornerStacks.x(BadgeCorner.TopEnd, width, inset, itemWidth = 30, rtl = true))
        assertEquals(width - 6 - 30, CornerStacks.x(BadgeCorner.TopStart, width, inset, itemWidth = 30, rtl = true))
    }

    @Test
    fun `a chip is never wider than the cover less its insets`() {
        assertEquals(108, CornerStacks.room(120, 6))
        assertEquals(104, CornerStacks.room(120, 8))
        assertEquals(0, CornerStacks.room(10, 6))
    }

    @Test
    fun `liquid glass insets chips 8 and normal 6 with a gap of 4`() {
        assertEquals(6, CornerStacks.insetDp(liquidGlass = false))
        assertEquals(8, CornerStacks.insetDp(liquidGlass = true))
        assertEquals(4, CornerStacks.GAP_DP)
    }

    @Test
    fun `every corner knows its edges`() {
        assertEquals(listOf(true, true, false, false), BadgeCorner.entries.map { it.isTop })
        assertEquals(listOf(true, false, true, false), BadgeCorner.entries.map { it.isStart })
    }

    @Test
    fun `two corners that fit side by side keep their width`() {
        val limits = CornerStacks.limits(intArrayOf(40, 30, 0, 0), room = 108, gap = 4)

        assertEquals(108, limits[BadgeCorner.TopStart.ordinal])
        assertEquals(108, limits[BadgeCorner.TopEnd.ordinal])
    }

    @Test
    fun `the wider of two corners on one edge gives way so the chips never overlap`() {
        // A status chip 70 wide and a score chip 36 wide on a 90 room: the status takes what the score leaves.
        val limits = CornerStacks.limits(intArrayOf(70, 36, 0, 0), room = 90, gap = 4)

        assertEquals(50, limits[BadgeCorner.TopStart.ordinal])
        assertEquals(36, limits[BadgeCorner.TopEnd.ordinal])
        assertTrue(limits[BadgeCorner.TopStart.ordinal] + 4 + limits[BadgeCorner.TopEnd.ordinal] <= 90)
    }

    @Test
    fun `two wide chips share the edge in halves`() {
        val limits = CornerStacks.limits(intArrayOf(0, 0, 80, 80), room = 90, gap = 4)

        assertEquals(43, limits[BadgeCorner.BottomStart.ordinal])
        assertEquals(43, limits[BadgeCorner.BottomEnd.ordinal])
    }
}
