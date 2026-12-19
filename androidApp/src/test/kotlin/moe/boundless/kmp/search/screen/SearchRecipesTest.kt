package moe.boundless.kmp.search.screen

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchRecipesTest {
    @Test
    fun `the field sits in a gutter of 20 with 8 over it and 4 under it`() {
        assertEquals(20, SearchRecipes.FIELD_SIDE_DP)
        assertEquals(8, SearchRecipes.FIELD_TOP_DP)
        assertEquals(4, SearchRecipes.FIELD_BOTTOM_DP)
    }

    @Test
    fun `the text has 12 over and under it`() {
        assertEquals(12, SearchRecipes.FIELD_PADDING_Y_DP)
    }

    @Test
    fun `the search icon is 20 in Normal and 22 in Liquid Glass`() {
        assertEquals(20, SearchRecipes.fieldIconDp(liquidGlass = false))
        assertEquals(22, SearchRecipes.fieldIconDp(liquidGlass = true))
    }

    @Test
    fun `a source header is 15 bold with a 14 dp favicon gap of 8`() {
        assertEquals(700, SearchRecipes.HEADER_NAME_WEIGHT)
        assertEquals(8, SearchRecipes.HEADER_ICON_GAP_DP)
    }

    @Test
    fun `a suggestion thumbnail is 40 wide with a corner of 4 and 10 in Liquid Glass`() {
        assertEquals(40, SearchRecipes.THUMB_WIDTH_DP)
        assertEquals(4, SearchRecipes.thumbRadiusDp(liquidGlass = false))
        assertEquals(10, SearchRecipes.thumbRadiusDp(liquidGlass = true))
    }

    @Test
    fun `the notice above results is 12 and a half`() {
        assertEquals(12.5f, SearchRecipes.NOTICE_TEXT_SP)
        assertEquals(15, SearchRecipes.NOTICE_MARK_DP)
    }

    @Test
    fun `the searching card floats with a padding of 28 in Liquid Glass`() {
        assertEquals(28, SearchRecipes.SEARCHING_GLASS_PADDING_DP)
        assertEquals(15.5f, SearchRecipes.SEARCHING_GLASS_TEXT_SP)
    }
}
