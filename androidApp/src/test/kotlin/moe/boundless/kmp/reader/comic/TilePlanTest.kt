package moe.boundless.kmp.reader.comic

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TilePlanTest {
    private fun view(
        top: Double,
        bottom: Double,
        width: Double = 1080.0,
    ) = FrameRect(0.0, top, width, bottom)

    @Test
    fun `a page drawn at its own size or larger is level 1`() {
        assertEquals(1, TilePlan.level(900, 1080.0))
        assertEquals(1, TilePlan.level(900, 4320.0))
        assertEquals(1, TilePlan.level(900, 900.0))
    }

    @Test
    fun `a page drawn smaller is decoded at a power of two`() {
        assertEquals(2, TilePlan.level(1800, 900.0))
        assertEquals(4, TilePlan.level(3600, 900.0))
        assertEquals(2, TilePlan.level(1800, 600.0))
    }

    @Test
    fun `a tile covers 512 pixels of the picture at level 1 and more at coarser levels`() {
        assertEquals(512, TilePlan.span(1))
        assertEquals(1024, TilePlan.span(2))
        assertEquals(2048, TilePlan.span(4))
    }

    @Test
    fun `a 900 by 16000 page needs the tiles of the screen and a margin and no more`() {
        val scale = 1080.0 / 900.0
        val tiles = TilePlan.visible(900, 16000, 1, scale, view(0.0, 2400.0), marginPx = 0.0)
        // 2400 drawn pixels are 2000 picture pixels: four rows of 512, over two columns.
        assertEquals(8, tiles.size)
        assertTrue(tiles.all { it.row in 0..3 && it.col in 0..1 })
        assertTrue(tiles.size < 2 * 32)
    }

    @Test
    fun `the margin pulls in the next row`() {
        val scale = 1080.0 / 900.0
        val tight = TilePlan.visible(900, 16000, 1, scale, view(0.0, 2400.0), marginPx = 0.0)
        val loose = TilePlan.visible(900, 16000, 1, scale, view(0.0, 2400.0), marginPx = 400.0)
        assertTrue(loose.size > tight.size)
        assertTrue(loose.maxOf { it.row } > tight.maxOf { it.row })
    }

    @Test
    fun `the last tiles are cut at the edge of the picture`() {
        val tiles = TilePlan.visible(900, 16000, 1, 1.0, view(15500.0, 16000.0, width = 900.0), marginPx = 0.0)
        assertTrue(tiles.all { it.bottom <= 16000 && it.right <= 900 })
        val last = tiles.maxByOrNull { it.row }!!
        assertEquals(16000, last.bottom)
        assertEquals(900, tiles.maxOf { it.right })
    }

    @Test
    fun `the nearest tiles to the middle of the view come first`() {
        val tiles = TilePlan.visible(900, 16000, 1, 1.0, view(4000.0, 6000.0, width = 900.0), marginPx = 0.0)
        val centre = 5000.0
        val distances = tiles.map { abs((it.top + it.bottom) / 2.0 - centre) }
        assertTrue(distances.first() <= distances.last())
    }

    @Test
    fun `a view with no area or a page with no size has no tiles`() {
        assertEquals(emptyList(), TilePlan.visible(900, 16000, 1, 1.0, FrameRect(0.0, 100.0, 900.0, 100.0), 0.0))
        assertEquals(emptyList(), TilePlan.visible(0, 16000, 1, 1.0, view(0.0, 100.0), 0.0))
        assertEquals(emptyList(), TilePlan.visible(900, 16000, 1, 0.0, view(0.0, 100.0), 0.0))
    }

    @Test
    fun `a view past the end of the page has no tiles`() {
        assertEquals(emptyList(), TilePlan.visible(900, 1000, 1, 1.0, view(5000.0, 6000.0, width = 900.0), 0.0))
    }

    @Test
    fun `a coarser level covers the same page with fewer tiles`() {
        val fine = TilePlan.visible(1800, 8000, 1, 0.5, view(0.0, 4000.0, width = 900.0), 0.0)
        val coarse = TilePlan.visible(1800, 8000, 2, 0.5, view(0.0, 4000.0, width = 900.0), 0.0)
        assertTrue(coarse.size < fine.size)
        assertTrue(coarse.all { it.level == 2 })
    }

    @Test
    fun `tiles that meet share an edge in whole pixels`() {
        val scale = 1080.0 / 900.0
        val a = TilePlan.dest(TileSpec(1, 0, 0, 0, 0, 512, 512), scale)
        val b = TilePlan.dest(TileSpec(1, 0, 1, 0, 512, 900, 1024), scale)
        assertEquals(a.bottom, b.top)
        val c = TilePlan.dest(TileSpec(1, 1, 0, 512, 0, 900, 512), scale)
        assertEquals(a.right, c.left)
    }

    @Test
    fun `a tile is never drawn smaller than a pixel`() {
        val rect = TilePlan.dest(TileSpec(1, 0, 0, 0, 0, 1, 1), 0.1)
        assertTrue(rect.right > rect.left && rect.bottom > rect.top)
    }

    @Test
    fun `the coarse levels are drawn first`() {
        assertEquals(listOf(4, 2, 1), TilePlan.drawOrder(listOf(1, 4, 2, 2)))
    }

    @Test
    fun `a tile key tells the level the row and the column apart`() {
        val keys = setOf(TileSpec(1, 2, 3, 0, 0, 1, 1).key, TileSpec(1, 3, 2, 0, 0, 1, 1).key, TileSpec(2, 2, 3, 0, 0, 1, 1).key)
        assertEquals(3, keys.size)
    }
}
