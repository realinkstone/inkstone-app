package moe.boundless.ui.app.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeroRulesTest {
    @Test
    fun `a few cards are told in dots and many in words`() {
        assertFalse(HeroRules.usesDots(1))
        assertTrue(HeroRules.usesDots(2))
        assertTrue(HeroRules.usesDots(HeroRecipes.MAX_DOTS))
        assertFalse(HeroRules.usesDots(HeroRecipes.MAX_DOTS + 1))
    }

    @Test
    fun `the place counts from one`() {
        assertEquals("1 / 12", HeroRules.place(count = 12, current = 0))
        assertEquals("12 / 12", HeroRules.place(count = 12, current = 11))
    }

    @Test
    fun `a place outside the pages stays on the nearest page`() {
        assertEquals("1 / 3", HeroRules.place(count = 3, current = -4))
        assertEquals("3 / 3", HeroRules.place(count = 3, current = 9))
    }

    @Test
    fun `no pages read as the first of none`() = assertEquals("1 / 0", HeroRules.place(count = 0, current = 0))

    @Test
    fun `the art and the words share the wide layout`() =
        assertEquals(1f, HeroRecipes.WIDE_ART_FRACTION + HeroRecipes.WIDE_TEXT_FRACTION, 0.0001f)

    @Test
    fun `the words stand above the button with a gap between`() = assertTrue(HeroRecipes.TEXT_BOTTOM_DP > HeroRecipes.BUTTON_BOTTOM_DP + 54)

    @Test
    fun `the hero is tall enough for its words`() {
        val words = HeroRecipes.TEXT_BOTTOM_DP + HeroRecipes.TITLE_LINE_SP * 2 + 60
        assertTrue(HeroRecipes.WIDE_HEIGHT_DP > words, "wide hero ${HeroRecipes.WIDE_HEIGHT_DP} against $words")
        assertTrue(HeroRecipes.HEIGHT_DP >= HeroRecipes.WIDE_HEIGHT_DP)
    }
}
