package moe.boundless.kmp.ui.panel

import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassKind
import moe.boundless.core.model.design.GlassRecipe
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The numbers every painted surface is drawn with: design 3.3 for the Normal card, 3.8 for painted glass. */
class SurfaceRecipesTest {
    private fun glassLook(
        mode: AppearanceMode = AppearanceMode.Dark,
        accent: String = AccentPalettes.DEFAULT_ID,
    ): ResolvedLook = PreviewLooks.of(ChromeFinish.Glass, mode, accent)

    private fun flatLook(mode: AppearanceMode = AppearanceMode.Dark): ResolvedLook = PreviewLooks.of(ChromeFinish.Flat, mode)

    private fun alphaOf(fraction: Double): Int = (fraction * 255).roundToInt()

    @Test
    fun `the painted fill alpha follows the frost of each glass kind`() {
        val look = glassLook()
        val expected =
            mapOf(
                GlassKind.Surface to 0.72,
                GlassKind.Tile to 0.68,
                GlassKind.Fill to 0.66,
                GlassKind.Pane to 0.92,
                GlassKind.Sheet to 0.92,
            )
        for ((kind, alpha) in expected) {
            val spec = SurfaceRecipes.glass(look, kind, PanelRadius.Card)
            assertEquals(alphaOf(alpha), Argb.alpha(spec.fill), "fill alpha of $kind")
            assertEquals(look.surface.surfaceSolid and 0xFFFFFF, spec.fill and 0xFFFFFF, "fill color of $kind")
        }
    }

    @Test
    fun `a custom frost sets the fill density`() {
        val spec = SurfaceRecipes.glass(glassLook(), GlassKind.Fill, PanelRadius.Pill, frost = 16.0)
        assertEquals(alphaOf(0.92), Argb.alpha(spec.fill))
        val none = SurfaceRecipes.glass(glassLook(), GlassKind.Fill, PanelRadius.Pill, frost = 0.0)
        assertEquals(alphaOf(0.6), Argb.alpha(none.fill))
    }

    @Test
    fun `the wash drops the near black stop and takes the strength of the kind`() {
        val look = glassLook()
        val accent = look.accent
        val quiet = SurfaceRecipes.glass(look, GlassKind.Surface, PanelRadius.Card)
        assertEquals(GlassRecipe.washColors(accent, 0.10), quiet.wash)
        assertEquals(accent.brand.size - 1, quiet.wash.size)
        val branded = SurfaceRecipes.glass(look, GlassKind.Surface, PanelRadius.Card, accent = AccentPalettes.nova)
        assertEquals(GlassRecipe.washColors(AccentPalettes.nova, 0.26), branded.wash)
        assertEquals(GlassRecipe.washColors(accent, 0.10), SurfaceRecipes.glass(look, GlassKind.Tile, PanelRadius.Tile).wash)
        assertEquals(GlassRecipe.washColors(accent, 0.30), SurfaceRecipes.glass(look, GlassKind.Tile, PanelRadius.Tile, strong = true).wash)
        assertEquals(GlassRecipe.washColors(accent, 0.10), SurfaceRecipes.glass(look, GlassKind.Pane, PanelRadius.Tile).wash)
        assertEquals(GlassRecipe.washColors(accent, 0.12), SurfaceRecipes.glass(look, GlassKind.Sheet, PanelRadius.Card).wash)
    }

    @Test
    fun `an accent fill washes at 0_70 painted and a neutral one at 0_10`() {
        val look = glassLook()
        val accent = SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, accent = look.accent)
        assertEquals(GlassRecipe.washColors(look.accent, 0.70), accent.wash)
        val neutral = SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, neutral = true)
        assertEquals(GlassRecipe.washColors(look.accent, 0.10), neutral.wash)
    }

    @Test
    fun `a light mono fill is nearly opaque`() {
        val look = glassLook(accent = AccentPalettes.MONOCHROME_ID)
        val spec = SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, accent = look.accent)
        assertEquals(GlassRecipe.washColors(look.accent, 0.94), spec.wash)
    }

    @Test
    fun `the rim is the glass ink at 0_28 0_06 and 0_14`() {
        val dark = glassLook()
        val darkRim = SurfaceRecipes.glass(dark, GlassKind.Surface, PanelRadius.Card).rim
        assertEquals(listOf(0.28, 0.06, 0.14).map { dark.surface.glassInk(it) }, darkRim)
        val light = glassLook(AppearanceMode.Light)
        val rim = SurfaceRecipes.glass(light, GlassKind.Surface, PanelRadius.Card).rim
        assertEquals(listOf(0.28, 0.06, 0.14).map { light.surface.glassInk(it) }, rim)
        assertEquals(0, rim.first() and 0xFFFFFF, "black ink on light")
    }

    @Test
    fun `only a pane and a sheet carry a tone layer`() {
        val dark = glassLook()
        val none = listOf(GlassKind.Surface, GlassKind.Tile, GlassKind.Fill)
        for (kind in none) assertEquals(0, SurfaceRecipes.glass(dark, kind, PanelRadius.Card).tone, "tone of $kind")
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.38), SurfaceRecipes.glass(dark, GlassKind.Pane, PanelRadius.Tile).tone)
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.42), SurfaceRecipes.glass(dark, GlassKind.Sheet, PanelRadius.Card).tone)
        val light = glassLook(AppearanceMode.Light)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.55), SurfaceRecipes.glass(light, GlassKind.Pane, PanelRadius.Tile).tone)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.50), SurfaceRecipes.glass(light, GlassKind.Sheet, PanelRadius.Card).tone)
    }

    @Test
    fun `visibility scales every alpha and zero draws nothing`() {
        val look = glassLook()
        val full = SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, accent = look.accent, dim = 0.4)
        val half = SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, accent = look.accent, dim = 0.4, visibility = 0.5)
        assertEquals(alphaOf(0.66 * 0.5), Argb.alpha(half.fill))
        assertEquals(alphaOf(0.4 * 0.5), Argb.alpha(half.dim))
        assertEquals(alphaOf(0.7 * 0.5), Argb.alpha(half.wash.first()))
        assertEquals(alphaOf(0.28 * 0.5), Argb.alpha(half.rim.first()))
        assertNotEquals(full, half)
        assertEquals(full, SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, accent = look.accent, dim = 0.4, visibility = 1.0))
        assertTrue(SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, visibility = 0.0).isEmpty)
        assertTrue(SurfaceRecipes.glass(look, GlassKind.Fill, PanelRadius.Pill, visibility = -1.0).isEmpty)
    }

    @Test
    fun `visibility scales a tone layer too`() {
        val spec = SurfaceRecipes.glass(glassLook(), GlassKind.Pane, PanelRadius.Tile, visibility = 0.5)
        assertEquals(alphaOf(0.38 * 0.5), Argb.alpha(spec.tone), 1)
    }

    @Test
    fun `glass uses the glass radius and normal the flat one`() {
        assertEquals(32f, SurfaceRecipes.glass(glassLook(), GlassKind.Surface, PanelRadius.Card).radiusDp)
        assertEquals(26f, SurfaceRecipes.glass(glassLook(), GlassKind.Tile, PanelRadius.Tile).radiusDp)
        assertEquals(8f, SurfaceRecipes.card(flatLook()).radiusDp)
        assertEquals(6f, SurfaceRecipes.flat(flatLook(), PanelRadius.Tile).radiusDp)
    }

    @Test
    fun `the normal card is the solid fill a hairline the top line and the card shadow`() {
        for (mode in listOf(AppearanceMode.Dark, AppearanceMode.Amoled, AppearanceMode.Light)) {
            val look = flatLook(mode)
            val spec = SurfaceRecipes.card(look)
            assertEquals(look.surface.surfaceSolid, spec.fill)
            assertEquals(look.surface.border, spec.hairline)
            assertEquals(1f, spec.hairlineDp)
            assertEquals(look.surface.rim, spec.topLine)
            assertEquals(look.surface.cardShadow, spec.shadow)
            assertTrue(spec.rim.isEmpty() && spec.wash.isEmpty() && spec.tone == 0, "nothing glassy in $mode")
        }
    }

    @Test
    fun `the card shadow is the one of design 3_3`() {
        val dark = SurfaceRecipes.card(flatLook(AppearanceMode.Dark)).shadow
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.75), dark?.color)
        assertEquals(listOf(0.0, 10.0, 26.0, -16.0), listOf(dark?.dx, dark?.dy, dark?.blur, dark?.spread))
        val light = SurfaceRecipes.card(flatLook(AppearanceMode.Light)).shadow
        assertEquals(Argb.withAlpha(Argb.opaque(0x14163C), 0.28), light?.color)
    }

    @Test
    fun `an unelevated card has no shadow`() {
        assertNull(SurfaceRecipes.card(flatLook(), elevated = false).shadow)
        assertNull(SurfaceRecipes.flat(flatLook(), PanelRadius.Tile).shadow)
        assertEquals(0, SurfaceRecipes.flat(flatLook(), PanelRadius.Tile).topLine)
    }

    @Test
    fun `the top line is white at 8 percent on dark and 70 percent on light`() {
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.08), SurfaceRecipes.card(flatLook(AppearanceMode.Dark)).topLine)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.70), SurfaceRecipes.card(flatLook(AppearanceMode.Light)).topLine)
    }

    @Test
    fun `an etched panel is a faint ink fill with a hairline`() {
        val dark = glassLook()
        val spec = SurfaceRecipes.etched(dark, PanelRadius.Tile)
        assertEquals(dark.surface.glassInk(0.05), spec.fill)
        assertEquals(dark.surface.glassInk(0.12), spec.hairline)
        assertEquals(26f, spec.radiusDp)
        val light = glassLook(AppearanceMode.Light)
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.05), SurfaceRecipes.etched(light, PanelRadius.Tile).fill)
        assertEquals(dark.surface.glassInk(0.06), SurfaceRecipes.etched(dark, PanelRadius.Button, 0.06).fill)
    }

    @Test
    fun `a selection thumb is the tint to the last stop with a white half dp rim and the tint shadow`() {
        val accent = AccentPalettes.boundless
        val spec = SurfaceRecipes.selection(17f, accent)
        assertEquals(listOf(accent.tint, accent.accent.last()), spec.fillGradient)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.22), spec.hairline)
        assertEquals(0.5f, spec.hairlineDp)
        val shadow = spec.shadow
        assertEquals(Argb.withAlpha(accent.tint, 0.3), shadow?.color)
        assertEquals(12.0, shadow?.blur)
        assertEquals(3.0, shadow?.dy)
        assertEquals(17f, spec.radiusDp)
    }

    @Test
    fun `the normal accent fill is the accent gradient faded by visibility`() {
        val look = flatLook()
        val spec = SurfaceRecipes.accentGradient(look, PanelRadius.Button, null)
        assertEquals(look.accent.accent, spec.fillGradient)
        assertEquals(4f, spec.radiusDp)
        val faded = SurfaceRecipes.accentGradient(look, PanelRadius.Button, null, visibility = 0.5)
        assertEquals(look.accent.accent.map { Argb.withAlpha(it, 0.5) }, faded.fillGradient)
    }

    @Test
    fun `the quiet normal fill is the card color and a hairline`() {
        val look = flatLook()
        val spec = SurfaceRecipes.quietFlat(look, PanelRadius.Pill)
        assertEquals(look.surface.surfaceSolid, spec.fill)
        assertEquals(look.surface.border, spec.hairline)
        assertEquals(3f, spec.radiusDp)
    }

    @Test
    fun `a sheet shell runs past the bottom edge and is glass only in liquid glass`() {
        val glass = SurfaceRecipes.sheet(glassLook())
        assertEquals(PanelSurfaces.SHEET_BLEED_DP, glass.bleedBottomDp)
        assertEquals(32f, glass.radiusDp)
        assertEquals(alphaOf(0.92), Argb.alpha(glass.fill))
        assertFalse(glass.rim.isEmpty())
        val look = flatLook()
        val flat = SurfaceRecipes.sheet(look)
        assertEquals(look.surface.surfaceSolid, flat.fill)
        assertEquals(8f, flat.radiusDp)
        assertEquals(PanelSurfaces.SHEET_BLEED_DP, flat.bleedBottomDp)
        assertTrue(flat.rim.isEmpty() && flat.wash.isEmpty())
    }

    @Test
    fun `an oval fill ignores the radius`() {
        val spec = SurfaceRecipes.glass(glassLook(), GlassKind.Fill, PanelRadius.Pill, oval = true)
        assertTrue(spec.oval)
    }

    @Test
    fun `scaling an alpha keeps the color and leaves full strength alone`() {
        val color = Argb.withAlpha(0x112233, 0.8)
        assertEquals(color, SurfaceRecipes.scaled(color, 1.0))
        val half = SurfaceRecipes.scaled(color, 0.5)
        assertEquals(color and 0xFFFFFF, half and 0xFFFFFF)
        assertEquals(alphaOf(0.8 * 0.5), Argb.alpha(half), 1)
    }

    private fun assertEquals(
        expected: Int,
        actual: Int,
        tolerance: Int,
    ) = assertTrue(kotlin.math.abs(expected - actual) <= tolerance, "$actual is not within $tolerance of $expected")
}
