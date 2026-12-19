package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedLooksTest {
    @Test
    fun `a phone card leaves room for the next one to show`() {
        val width = SpotlightLook.cardWidth(screenWidth = 360.0, gutter = 20.0)

        assertEquals(360.0 * 0.88 - 20.0 - 6.0, width, 1e-9)
        assertTrue(20.0 + width + SpotlightLook.PAGE_GAP < 360.0)
    }

    @Test
    fun `the current card is whole and a card a page away is smaller and fainter`() {
        assertEquals(1.0, SpotlightLook.scale(0.0))
        assertEquals(1.0, SpotlightLook.alpha(0.0))
        assertEquals(0.94, SpotlightLook.scale(1.0), 1e-9)
        assertEquals(0.65, SpotlightLook.alpha(-1.0), 1e-9)
        assertEquals(SpotlightLook.scale(1.0), SpotlightLook.scale(3.0))
    }

    @Test
    fun `only the current dot stretches`() {
        assertEquals(1.0, SpotlightLook.dotStretch(0.0))
        assertEquals(0.5, SpotlightLook.dotStretch(0.5))
        assertEquals(0.0, SpotlightLook.dotStretch(2.0))
    }

    @Test
    fun `a two digit rank takes more room and the poster overlaps the numeral`() {
        assertTrue(RankedRowLook.numeralWidth(10) > RankedRowLook.numeralWidth(9))
        assertEquals(44.0 + 104.0 - 14.0, RankedRowLook.itemWidth(6))
        assertEquals(RankedRowLook.POSTER_WIDTH * 1.5, RankedRowLook.POSTER_HEIGHT)
    }

    @Test
    fun `a wide window card is taller`() {
        assertTrue(SpotlightLook.height(wide = true) > SpotlightLook.height(wide = false))
    }
}
