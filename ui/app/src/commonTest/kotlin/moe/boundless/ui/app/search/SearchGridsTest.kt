package moe.boundless.ui.app.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class SearchGridsTest {
    @Test
    fun `a query keeps its own place`() {
        val grids = SearchGrids()
        val first = grids.grid("solo")
        assertSame(first, grids.grid("solo"))
        assertNotSame(first, grids.grid("tower"))
    }

    @Test
    fun `only the newest eight places are kept`() {
        val grids = SearchGrids()
        val first = grids.grid("q0")
        for (index in 1..8) grids.grid("q$index")
        assertEquals(8, grids.size)
        assertNotSame(first, grids.grid("q0"), "the oldest place was dropped and made again")
    }

    @Test
    fun `a place that is used again is not the one dropped`() {
        val grids = SearchGrids()
        val kept = grids.grid("q0")
        for (index in 1..7) grids.grid("q$index")
        grids.grid("q0")
        grids.grid("q8")
        assertSame(kept, grids.grid("q0"))
        assertEquals(8, grids.size)
    }
}
