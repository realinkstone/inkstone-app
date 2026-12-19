package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GlassRecipeTest {
    private val dark = SurfaceTokens.Dark
    private val light = SurfaceTokens.Light

    @Test
    fun `painted fill alpha follows frost from 0 point 6 to 0 point 92`() {
        assertEquals(0.6, GlassRecipe.paintedAlpha(0.0), 1e-12)
        assertEquals(0.92, GlassRecipe.paintedAlpha(16.0), 1e-12)
        assertEquals(0.76, GlassRecipe.paintedAlpha(8.0), 1e-12)
    }

    @Test
    fun `painted fill alpha stops growing past 16 frost`() {
        assertEquals(0.92, GlassRecipe.paintedAlpha(18.0), 1e-12)
        assertEquals(0.92, GlassRecipe.paintedAlpha(100.0), 1e-12)
        assertEquals(0.6, GlassRecipe.paintedAlpha(-3.0), 1e-12)
    }

    @Test
    fun `each surface paints at the table value`() {
        assertEquals(0.72, GlassRecipe.paintedAlpha(GlassKind.Surface.frost), 1e-12)
        assertEquals(0.68, GlassRecipe.paintedAlpha(GlassKind.Tile.frost), 1e-12)
        assertEquals(0.66, GlassRecipe.paintedAlpha(GlassKind.Fill.frost), 1e-12)
        assertEquals(0.92, GlassRecipe.paintedAlpha(GlassKind.Pane.frost), 1e-12)
        assertEquals(0.92, GlassRecipe.paintedAlpha(GlassKind.Sheet.frost), 1e-12)
    }

    @Test
    fun `the frost of each kind equals the table`() {
        assertEquals(
            listOf(6.0, 4.0, 3.0, 16.0, 18.0),
            listOf(GlassKind.Surface, GlassKind.Tile, GlassKind.Fill, GlassKind.Pane, GlassKind.Sheet).map { it.frost },
        )
    }

    @Test
    fun `the painted fill is the card color at the painted alpha`() {
        val fill = GlassRecipe.paintedFill(GlassKind.Surface, dark)
        assertEquals(dark.surfaceSolid and 0x00FFFFFF, fill and 0x00FFFFFF)
        assertEquals(184, Argb.alpha(fill))
    }

    @Test
    fun `a painted fill fades by its alpha`() {
        assertEquals(0, Argb.alpha(GlassRecipe.paintedFill(GlassKind.Pane, light, 0.0)))
        assertEquals(Argb.alpha(GlassRecipe.paintedFill(GlassKind.Pane, light, 0.5)), 117)
        assertEquals(235, Argb.alpha(GlassRecipe.paintedFill(GlassKind.Pane, light, 1.0)))
    }

    @Test
    fun `wash strengths equal the table`() {
        assertEquals(0.10, GlassRecipe.washStrength(GlassKind.Surface))
        assertEquals(0.26, GlassRecipe.washStrength(GlassKind.Surface, branded = true))
        assertEquals(0.10, GlassRecipe.washStrength(GlassKind.Tile))
        assertEquals(0.30, GlassRecipe.washStrength(GlassKind.Tile, branded = true))
        assertEquals(0.10, GlassRecipe.washStrength(GlassKind.Fill))
        assertEquals(0.34, GlassRecipe.washStrength(GlassKind.Fill, branded = true))
        assertEquals(0.70, GlassRecipe.washStrength(GlassKind.Fill, branded = true, painted = true))
        assertEquals(0.10, GlassRecipe.washStrength(GlassKind.Pane))
        assertEquals(0.12, GlassRecipe.washStrength(GlassKind.Sheet))
    }

    @Test
    fun `a pane and a sheet wash the same branded or not`() {
        assertEquals(GlassRecipe.washStrength(GlassKind.Pane), GlassRecipe.washStrength(GlassKind.Pane, branded = true, painted = true))
        assertEquals(GlassRecipe.washStrength(GlassKind.Sheet), GlassRecipe.washStrength(GlassKind.Sheet, branded = true, painted = true))
    }

    @Test
    fun `the light Mono wash is 0 point 88 real and 0 point 94 painted`() {
        assertEquals(0.88, GlassRecipe.LIGHT_MONO_WASH_REAL)
        assertEquals(0.94, GlassRecipe.LIGHT_MONO_WASH_PAINTED)
    }

    @Test
    fun `only a pane and a sheet carry a tone layer`() {
        assertNull(GlassRecipe.toneColor(GlassKind.Surface, dark))
        assertNull(GlassRecipe.toneColor(GlassKind.Tile, light))
        assertNull(GlassRecipe.toneColor(GlassKind.Fill, dark))
    }

    @Test
    fun `a pane tones black on dark and white on light`() {
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.38), GlassRecipe.toneColor(GlassKind.Pane, dark))
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.55), GlassRecipe.toneColor(GlassKind.Pane, light))
    }

    @Test
    fun `a sheet tones black on dark and white on light`() {
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.42), GlassRecipe.toneColor(GlassKind.Sheet, SurfaceTokens.Amoled))
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.50), GlassRecipe.toneColor(GlassKind.Sheet, light))
    }

    @Test
    fun `the rim is a two point stroke whose inner half shows`() {
        assertEquals(2.0, GlassRecipe.RIM_STROKE)
        assertEquals(1.0, GlassRecipe.RIM_VISIBLE)
        assertEquals(listOf(0.28, 0.06, 0.14), GlassRecipe.rimAlphas)
    }

    @Test
    fun `the rim colors are the glass ink at the rim alphas`() {
        assertEquals(listOf(0.28, 0.06, 0.14).map { dark.glassInk(it) }, GlassRecipe.rimColors(dark))
        assertEquals(listOf(0.28, 0.06, 0.14).map { light.glassInk(it) }, GlassRecipe.rimColors(light))
    }

    @Test
    fun `the rim fades with visibility`() {
        assertEquals(listOf(0, 0, 0), GlassRecipe.rimColors(dark, 0.0).map { Argb.alpha(it) })
    }

    @Test
    fun `the wash drops the near black first stop`() {
        val stops = GlassRecipe.washStops(AccentPalettes.boundless)
        assertEquals(AccentPalettes.boundless.brand.drop(1), stops)
        assertEquals(3, stops.size)
    }

    @Test
    fun `a two stop gradient is washed whole`() {
        val short = AccentPalette("x", "X", AccentPalettes.boundless.tint, listOf(1, 2), listOf(1, 2))
        assertEquals(listOf(1, 2), GlassRecipe.washStops(short))
    }

    @Test
    fun `wash colors carry the strength as alpha`() {
        val colors = GlassRecipe.washColors(AccentPalettes.nova, 0.26)
        assertEquals(3, colors.size)
        for (color in colors) assertEquals(66, Argb.alpha(color))
    }

    @Test
    fun `a selected control gradients from the tint to the last accent stop`() {
        val gradient = GlassRecipe.selectionGradient(AccentPalettes.mint)
        assertEquals(listOf(AccentPalettes.mint.tint, AccentPalettes.mint.accent.last()), gradient)
    }

    @Test
    fun `a selected control has a half point white rim at 0 point 22`() {
        assertEquals(0.5, GlassRecipe.SELECTION_RIM_WIDTH)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.22), GlassRecipe.selectionRim())
    }

    @Test
    fun `a selected control casts a tint shadow of blur 12 down 3 at 0 point 3`() {
        val shadow = GlassRecipe.selectionShadow(AccentPalettes.nova)
        assertEquals(Argb.withAlpha(AccentPalettes.nova.tint, 0.3), shadow.color)
        assertEquals(ShadowSpec(shadow.color, 0.0, 3.0, 12.0, 0.0), shadow)
    }
}
