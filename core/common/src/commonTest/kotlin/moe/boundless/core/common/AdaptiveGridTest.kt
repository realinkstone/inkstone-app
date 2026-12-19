package moe.boundless.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdaptiveGridTest {
    @Test
    fun `a phone fits three covers across about 360`() {
        assertEquals(3, AdaptiveGrid.columnCount(360.0, AdaptiveGrid.PHONE_TILE_WIDTH, 12.0))
    }

    @Test
    fun `a wider window takes more columns instead of bigger covers`() {
        val narrow = AdaptiveGrid.columnCount(600.0, AdaptiveGrid.TABLET_TILE_WIDTH, 12.0)
        val wide = AdaptiveGrid.columnCount(1200.0, AdaptiveGrid.TABLET_TILE_WIDTH, 12.0)

        assertTrue(wide > narrow)
    }

    @Test
    fun `no tile is wider than the maximum`() {
        for (width in listOf(280.0, 360.0, 411.0, 600.0, 840.0, 1024.0, 1440.0, 2560.0)) {
            val maxTile = AdaptiveGrid.maxTileWidth(width)
            val columns = AdaptiveGrid.columnCount(width, maxTile, 12.0)

            assertTrue(AdaptiveGrid.tileWidth(width, columns, 12.0) <= maxTile, "width $width")
        }
    }

    @Test
    fun `a window too small for the maximum still has one column`() {
        assertEquals(1, AdaptiveGrid.columnCount(100.0, 180.0, 12.0))
    }

    @Test
    fun `an empty or negative width has one column`() {
        assertEquals(1, AdaptiveGrid.columnCount(0.0, 130.0, 12.0))
        assertEquals(1, AdaptiveGrid.columnCount(-5.0, 130.0, 12.0))
    }

    @Test
    fun `a window from 600 counts as a tablet`() {
        assertEquals(AdaptiveGrid.PHONE_TILE_WIDTH, AdaptiveGrid.maxTileWidth(599.0))
        assertEquals(AdaptiveGrid.TABLET_TILE_WIDTH, AdaptiveGrid.maxTileWidth(600.0))
    }

    @Test
    fun `tile width shares the space left by the gaps`() {
        assertEquals(100.0, AdaptiveGrid.tileWidth(324.0, 3, 12.0))
    }

    @Test
    fun `a bad column count is read as one`() {
        assertEquals(300.0, AdaptiveGrid.tileWidth(300.0, 0, 12.0))
    }

    @Test
    fun `the Browse grid size scales the widest cover`() {
        assertEquals(AdaptiveGrid.PHONE_TILE_WIDTH, AdaptiveGrid.scaledTileWidth(360.0, 1.0))
        assertEquals(AdaptiveGrid.PHONE_TILE_WIDTH * 1.5, AdaptiveGrid.scaledTileWidth(360.0, 1.5))
        assertEquals(AdaptiveGrid.TABLET_TILE_WIDTH * 0.6, AdaptiveGrid.scaledTileWidth(800.0, 0.6))
    }

    @Test
    fun `a bigger size takes fewer columns and a smaller one more`() {
        val width = 360.0
        val columns = { scale: Double -> AdaptiveGrid.columnCount(width, AdaptiveGrid.scaledTileWidth(width, scale), 12.0) }

        assertTrue(columns(1.5) < columns(1.0))
        assertTrue(columns(0.6) > columns(1.0))
    }
}
