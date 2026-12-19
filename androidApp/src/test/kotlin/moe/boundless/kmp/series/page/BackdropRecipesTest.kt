package moe.boundless.kmp.series.page

import moe.boundless.core.model.design.Argb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The backdrop behind the hero: `_buildGlassHero` and the flat info page of the Flutter series screen. */
class BackdropRecipesTest {
    private val background = 0xFF0B0B0F.toInt()
    private val tint = 0xFF4B3AED.toInt()

    @Test
    fun `the backdrop is 340 tall below the top inset`() {
        assertEquals(340, BackdropRecipes.HEIGHT_DP)
    }

    @Test
    fun `the cover is decoded at a quarter of the width`() {
        assertEquals(98, BackdropRecipes.decodePx(393))
        assertEquals(1, BackdropRecipes.decodePx(2))
        assertEquals(1, BackdropRecipes.decodePx(0))
    }

    @Test
    fun `Normal lays the page color over the picture at 55 percent`() {
        val spec = BackdropRecipes.spec(glass = false, background = background, tint = tint, coverAccent = false)
        assertEquals(Argb.withAlpha(background, 0.55), spec.scrim)
        assertEquals(0, spec.darkBottom)
    }

    @Test
    fun `a cover accent tints the Normal scrim by 22 percent`() {
        val spec = BackdropRecipes.spec(glass = false, background = background, tint = tint, coverAccent = true)
        assertEquals(Argb.withAlpha(Argb.lerp(background, tint, 0.22), 0.55), spec.scrim)
    }

    @Test
    fun `Liquid Glass keeps the backdrop dark whatever the page color`() {
        val dark = BackdropRecipes.spec(glass = true, background = background, tint = tint, coverAccent = false)
        val light = BackdropRecipes.spec(glass = true, background = 0xFFF4F4F8.toInt(), tint = tint, coverAccent = false)
        assertEquals(dark.copy(topScrim = 0), light.copy(topScrim = 0))
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.35), dark.darkBottom)
        assertEquals(0.4f, dark.darkFrom)
        assertEquals(Argb.blend(Argb.withAlpha(tint, 0.12), Argb.withAlpha(Argb.BLACK, 0.24)), dark.scrim)
    }

    @Test
    fun `the picture is whole down to 40 percent and fades out after`() {
        assertEquals(0.4f, BackdropRecipes.spec(false, background, tint, false).fadeFrom)
        assertEquals(0.4f, BackdropRecipes.spec(true, background, tint, false).fadeFrom)
    }

    @Test
    fun `the top of the picture takes the page color at 70 percent in either look`() {
        for (glass in listOf(false, true)) {
            val spec = BackdropRecipes.spec(glass = glass, background = background, tint = tint, coverAccent = false)
            assertEquals(Argb.withAlpha(background, 0.7), spec.topScrim, "glass $glass")
        }
    }

    @Test
    fun `the top scrim holds, then eases out to nothing`() {
        assertEquals(1f, BackdropRecipes.topScrimShare(at = 0f, hold = 0.5f), 1e-6f)
        assertEquals(1f, BackdropRecipes.topScrimShare(at = 0.5f, hold = 0.5f), 1e-6f)
        assertEquals(0.5f, BackdropRecipes.topScrimShare(at = 0.75f, hold = 0.5f), 1e-6f)
        assertEquals(0f, BackdropRecipes.topScrimShare(at = 1f, hold = 0.5f), 1e-6f)
        assertEquals(1f, BackdropRecipes.topScrimShare(at = 1f, hold = 1f), 1e-6f)
    }

    @Test
    fun `the backdrop follows the first item and leaves with the rest`() {
        assertEquals(0f, BackdropRecipes.scrolledPx(firstIndex = 0, firstOffset = 0, heightPx = 900f))
        assertEquals(240f, BackdropRecipes.scrolledPx(firstIndex = 0, firstOffset = 240, heightPx = 900f))
        assertEquals(900f, BackdropRecipes.scrolledPx(firstIndex = 0, firstOffset = 4000, heightPx = 900f))
        assertEquals(900f, BackdropRecipes.scrolledPx(firstIndex = 1, firstOffset = 0, heightPx = 900f))
    }

    @Test
    fun `a hidden cover or none draws no backdrop`() {
        assertTrue(BackdropRecipes.shown(hasCover = true, coverHidden = false))
        assertFalse(BackdropRecipes.shown(hasCover = true, coverHidden = true))
        assertFalse(BackdropRecipes.shown(hasCover = false, coverHidden = false))
    }

    @Test
    fun `the bar goes from clear to the page color over 64 dp of scroll`() {
        assertEquals(64, NavBarRecipes.SOLID_RANGE_DP)
        assertEquals(0f, NavBarRecipes.solid(firstIndex = 0, firstOffset = 0, rangePx = 160f))
        assertEquals(0.5f, NavBarRecipes.solid(firstIndex = 0, firstOffset = 80, rangePx = 160f))
        assertEquals(1f, NavBarRecipes.solid(firstIndex = 0, firstOffset = 400, rangePx = 160f))
        assertEquals(1f, NavBarRecipes.solid(firstIndex = 2, firstOffset = 0, rangePx = 160f))
        assertEquals(1f, NavBarRecipes.solid(firstIndex = 0, firstOffset = 0, rangePx = 0f))
    }
}
