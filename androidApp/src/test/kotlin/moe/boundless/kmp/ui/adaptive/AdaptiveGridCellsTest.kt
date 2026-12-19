package moe.boundless.kmp.ui.adaptive

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import moe.boundless.core.common.AdaptiveGrid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AdaptiveGridCellsTest {
    private val spacingDp = 12

    /** The cell sizes a grid [widthDp] wide gets at one pixel per dp, with the tile limit its window width picks. */
    private fun cellsAt(widthDp: Int): List<Int> {
        val maxTile = AdaptiveGrid.maxTileWidth(widthDp.toDouble()).dp
        val cells = AdaptiveGridCells(maxTile, spacingDp.dp)
        return with(cells) { Density(1f).calculateCrossAxisCellSizes(widthDp, spacingDp) }
    }

    @Test
    fun `column counts at common widths follow the shared rule`() {
        val expected = mapOf(360 to 3, 411 to 3, 600 to 4, 840 to 5, 1024 to 6)
        for ((width, columns) in expected) {
            val rule =
                AdaptiveGrid.columnCount(
                    availableWidth = width.toDouble(),
                    maxTileWidth = AdaptiveGrid.maxTileWidth(width.toDouble()),
                    spacing = spacingDp.toDouble(),
                )
            assertEquals(rule, cellsAt(width).size, "rule at $width")
            assertEquals(columns, cellsAt(width).size, "columns at $width")
        }
    }

    @Test
    fun `no tile is wider than the maximum for its window`() {
        for (width in listOf(320, 360, 411, 480, 599, 600, 720, 840, 1024, 1280)) {
            val maxTile = AdaptiveGrid.maxTileWidth(width.toDouble())
            assertTrue(cellsAt(width).all { it <= maxTile }, "a tile passes $maxTile at $width")
        }
    }

    @Test
    fun `the cells and the gaps fill the width exactly`() {
        for (width in listOf(360, 411, 600, 840, 1024)) {
            val cells = cellsAt(width)
            assertEquals(width, cells.sum() + spacingDp * (cells.size - 1), "fill at $width")
        }
    }

    @Test
    fun `leftover pixels go to the first cells`() {
        assertEquals(listOf(4, 3, 3), splitCrossAxis(availableSize = 10, columns = 3, spacing = 0))
    }

    @Test
    fun `a grid with no width still has one column`() {
        assertEquals(listOf(0), cellsAt(0))
        assertEquals(listOf(5), splitCrossAxis(availableSize = 5, columns = 0, spacing = 12))
    }

    @Test
    fun `the width is counted in dp not pixels`() {
        val cells = AdaptiveGridCells(130.dp, spacingDp.dp)
        // 720 px at two pixels per dp is the 360 dp phone: three columns, with the gap doubled to 24 px.
        val sizes = with(cells) { Density(2f).calculateCrossAxisCellSizes(720, 24) }
        assertEquals(listOf(224, 224, 224), sizes)
    }

    @Test
    fun `equal rules are equal and different ones are not`() {
        assertEquals(AdaptiveGridCells(130.dp, 12.dp), AdaptiveGridCells(130.dp, 12.dp))
        assertEquals(AdaptiveGridCells(130.dp, 12.dp).hashCode(), AdaptiveGridCells(130.dp, 12.dp).hashCode())
        assertNotEquals(AdaptiveGridCells(130.dp, 12.dp), AdaptiveGridCells(180.dp, 12.dp))
        assertNotEquals(AdaptiveGridCells(130.dp, 12.dp), AdaptiveGridCells(130.dp, 8.dp))
    }
}
