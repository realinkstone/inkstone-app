package moe.boundless.ui.app.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ListRowRecipesTest {
    @Test
    fun `the cover is 64 in the plain list and 96 in the detailed one`() {
        assertEquals(64, ListRowRecipes.coverDp(detailed = false))
        assertEquals(96, ListRowRecipes.coverDp(detailed = true))
    }

    @Test
    fun `a row pads 8 and a detailed row 12 and leaves 14 after the cover`() {
        assertEquals(8, ListRowRecipes.paddingDp(detailed = false))
        assertEquals(12, ListRowRecipes.paddingDp(detailed = true))
        assertEquals(14, ListRowRecipes.COVER_GAP_DP)
    }

    @Test
    fun `the title line is taller than the title`() = assertTrue(ListRowRecipes.TITLE_LINE_SP > ListRowRecipes.TITLE_SP)
}
