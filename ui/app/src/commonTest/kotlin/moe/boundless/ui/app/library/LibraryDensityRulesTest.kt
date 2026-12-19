package moe.boundless.ui.app.library

import moe.boundless.core.common.AdaptiveGrid
import moe.boundless.core.model.library.LibraryGridDensity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryDensityRulesTest {
    private companion object {
        /** The gutters the grid keeps on both sides, and the gap between two covers. */
        const val GUTTERS_DP = 36.0
        const val GAP_DP = 12.0
    }

    private fun width(
        density: LibraryGridDensity,
        window: Double,
    ): Double = LibraryDensityRules.maxTileWidthDp(density, window)

    @Test
    fun `compact covers are at most 100 wide on a phone`() {
        assertEquals(100.0, width(LibraryGridDensity.Compact, 360.0))
    }

    @Test
    fun `compact covers are at most 100 wide on a tablet too`() {
        assertEquals(100.0, width(LibraryGridDensity.Compact, 900.0))
    }

    @Test
    fun `medium covers are 130 on a phone and 180 from 600`() {
        assertEquals(130.0, width(LibraryGridDensity.Medium, 599.0))
        assertEquals(180.0, width(LibraryGridDensity.Medium, 600.0))
    }

    @Test
    fun `large covers are 200 on a phone and 220 from 600`() {
        assertEquals(200.0, width(LibraryGridDensity.Large, 599.0))
        assertEquals(220.0, width(LibraryGridDensity.Large, 600.0))
    }

    @Test
    fun `a phone shows two large columns and three medium ones`() {
        fun columns(
            density: LibraryGridDensity,
            window: Double,
        ) = AdaptiveGrid.columnCount(window - GUTTERS_DP, width(density, window), GAP_DP)
        for (window in listOf(360.0, 393.0, 411.0, 440.0)) {
            assertEquals(2, columns(LibraryGridDensity.Large, window), "large at $window")
        }
        assertEquals(3, columns(LibraryGridDensity.Medium, 393.0))
    }

    @Test
    fun `a larger density never gives a narrower cover in the same window`() {
        for (window in listOf(320.0, 411.0, 599.0, 600.0, 840.0, 1280.0)) {
            val compact = width(LibraryGridDensity.Compact, window)
            val medium = width(LibraryGridDensity.Medium, window)
            val large = width(LibraryGridDensity.Large, window)
            assertTrue(compact <= medium && medium <= large, "window $window")
        }
    }
}
