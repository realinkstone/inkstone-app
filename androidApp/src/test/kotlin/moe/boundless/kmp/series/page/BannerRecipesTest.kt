package moe.boundless.kmp.series.page

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The numbers of the cover banner, from `series_cover_banner.dart`. */
class BannerRecipesTest {
    @Test
    fun `a crisp banner decodes at 480`() {
        assertEquals(480, BannerRecipes.decodeWidthPx(0.0))
        assertEquals(480, BannerRecipes.decodeWidthPx(0.04))
    }

    @Test
    fun `a soft banner decodes smaller the softer it is`() {
        assertEquals(200, BannerRecipes.decodeWidthPx(2.8)) // 480 / (1 + 1.4)
        assertTrue(BannerRecipes.decodeWidthPx(14.4) < BannerRecipes.decodeWidthPx(2.88))
    }

    @Test
    fun `the decode never goes under 24`() {
        assertEquals(24, BannerRecipes.decodeWidthPx(1000.0))
    }

    @Test
    fun `a sigma of 0_05 and over is soft`() {
        assertFalse(BannerRecipes.isSoft(0.049))
        assertTrue(BannerRecipes.isSoft(0.05))
    }

    @Test
    fun `the banner is as tall as its range says of the width`() {
        assertEquals(480.0, BannerRecipes.heightPx(400f, 1.2).toDouble(), 0.001)
        assertEquals(240.0, BannerRecipes.heightPx(400f, 0.6).toDouble(), 0.001)
    }

    @Test
    fun `a list at its first item has moved the banner by its offset and past it by far`() {
        assertEquals(120f, BannerRecipes.scrolledPx(0, 120))
        assertEquals(BannerRecipes.FAR_PX, BannerRecipes.scrolledPx(1, 0))
        assertEquals(BannerRecipes.FAR_PX, BannerRecipes.scrolledPx(7, 90))
    }

    @Test
    fun `the scrim is black in Liquid Glass and a lighter share of the ground in Normal`() {
        assertEquals(0.28f, BannerRecipes.SCRIM_GLASS)
        assertEquals(0.45f, BannerRecipes.SCRIM_FLAT)
    }
}
