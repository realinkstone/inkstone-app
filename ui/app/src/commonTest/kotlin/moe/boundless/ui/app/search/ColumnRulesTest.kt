package moe.boundless.ui.app.search

import moe.boundless.core.common.AdaptiveGrid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ColumnRulesTest {
    private val scale = 1.0

    @Test
    fun `a phone has the columns of the shared rule`() {
        // 402 dp window, 18 dp gutters: a 366 dp grid of covers 130 dp at most is three across.
        assertEquals(3, ColumnRules.columnsOf(366.0, 402.0, scale))
    }

    @Test
    fun `a wide window has more columns than a phone`() {
        val phone = ColumnRules.columnsOf(366.0, 402.0, scale)
        val wide = ColumnRules.columnsOf(1000.0, 1100.0, scale)
        assertTrue(wide > phone, "wide $wide, phone $phone")
    }

    @Test
    fun `no cover is narrower than the least that fits two lines of a title`() {
        for (available in listOf(200.0, 300.0, 366.0, 500.0, 760.0, 1000.0, 1400.0)) {
            for (window in listOf(360.0, 402.0, 768.0, 1100.0, 1600.0)) {
                for (scale in listOf(0.7, 1.0, 1.4)) {
                    val columns = ColumnRules.columnsOf(available, window, scale)
                    val width = (available - ColumnRules.GAP_ACROSS_DP * (columns - 1)) / columns
                    val floor = minOf(ColumnRules.MIN_TILE_DP, AdaptiveGrid.scaledTileWidth(window, scale))
                    assertTrue(columns == 1 || width >= floor - 0.5, "$columns columns of $width in $available, floor $floor")
                }
            }
        }
    }

    @Test
    fun `there is always at least one column`() {
        assertEquals(1, ColumnRules.columnsOf(0.0, 402.0, scale))
        assertEquals(1, ColumnRules.columnsOf(-10.0, 402.0, scale))
        assertEquals(1, ColumnRules.columnsOf(90.0, 402.0, scale))
    }

    @Test
    fun `a larger grid size gives fewer columns`() {
        val small = ColumnRules.columnsOf(760.0, 800.0, 0.7)
        val large = ColumnRules.columnsOf(760.0, 800.0, 1.4)
        assertTrue(large <= small, "large $large, small $small")
    }
}
