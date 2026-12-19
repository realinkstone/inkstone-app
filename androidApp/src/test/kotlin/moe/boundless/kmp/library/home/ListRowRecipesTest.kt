package moe.boundless.kmp.library.home

import kotlin.test.Test
import kotlin.test.assertEquals

/** The numbers of a Library list row, which shares the History row recipe. */
class ListRowRecipesTest {
    @Test
    fun `the detailed list has the larger cover`() {
        assertEquals(56, ListRowRecipes.coverDp(detailed = false))
        assertEquals(80, ListRowRecipes.coverDp(detailed = true))
    }

    @Test
    fun `a row pads 8 in Normal and 10 in Liquid Glass`() {
        assertEquals(8, ListRowRecipes.paddingDp(liquidGlass = false))
        assertEquals(10, ListRowRecipes.paddingDp(liquidGlass = true))
    }

    @Test
    fun `the cover gap is 12 in Normal and 14 in Liquid Glass`() {
        assertEquals(12, ListRowRecipes.coverGapDp(liquidGlass = false))
        assertEquals(14, ListRowRecipes.coverGapDp(liquidGlass = true))
    }

    @Test
    fun `the title is 15 in Normal and 16 in Liquid Glass`() {
        assertEquals(15f, ListRowRecipes.titleSp(liquidGlass = false))
        assertEquals(16f, ListRowRecipes.titleSp(liquidGlass = true))
    }
}
