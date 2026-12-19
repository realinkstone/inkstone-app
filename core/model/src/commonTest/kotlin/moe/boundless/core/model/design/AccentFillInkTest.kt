package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccentFillInkTest {
    private val surfaces = listOf("dark" to SurfaceTokens.Dark, "amoled" to SurfaceTokens.Amoled, "light" to SurfaceTokens.Light)

    private val fixed: List<AccentPalette> = AccentPalettes.all + AccentPalettes.monochromeInk + AccentPalettes.materialYou

    // Gray to vivid, near black to near white, every 30 degrees of hue: what the average of a cover can be.
    private val seeds: List<AccentPalette> =
        buildList {
            for (hue in 0 until 360 step 30) {
                for (saturation in listOf(0.0, 0.5, 1.0)) {
                    for (lightness in listOf(0.02, 0.5, 0.98)) {
                        add(AccentPalettes.fromSeed(Argb.fromHsl(Hsl(hue.toDouble(), saturation, lightness)), "seed"))
                    }
                }
            }
        }

    private val palettes = fixed + seeds

    private fun flatMiddle(palette: AccentPalette): Int = Argb.lerp(palette.accent.first(), palette.accent.last(), 0.5)

    private fun washFill(
        palette: AccentPalette,
        painted: Boolean,
        over: Int,
    ): Int {
        val stops = GlassRecipe.washStops(palette)
        val wash = Argb.lerp(stops.first(), stops.last(), 0.5)
        return Argb.blend(Argb.withAlpha(wash, AccentPalettes.glassFillStrength(palette, painted)), over)
    }

    @Test
    fun `the ink on a flat fill reads at 3 in the middle of every palette`() {
        for (palette in palettes) {
            val ink = AccentPalettes.accentFillInk(palette, glass = false, painted = true, over = SurfaceTokens.Dark.background)
            val ratio = Argb.contrast(ink, flatMiddle(palette))
            assertTrue(ratio >= AccentPalettes.FILL_INK_CONTRAST, "${palette.displayName} ${palette.tint.toString(16)} flat reads $ratio")
        }
    }

    @Test
    fun `the ink on a glass fill reads at 3 on every surface for every palette whether painted or real`() {
        for ((name, surface) in surfaces) {
            for (palette in palettes) {
                for (painted in listOf(true, false)) {
                    val ink = AccentPalettes.accentFillInk(palette, glass = true, painted = painted, over = surface.background)
                    val ratio = Argb.contrast(ink, washFill(palette, painted, surface.background))
                    assertTrue(
                        ratio >= AccentPalettes.FILL_INK_CONTRAST,
                        "${palette.displayName} ${palette.tint.toString(16)} on $name painted=$painted reads $ratio",
                    )
                }
            }
        }
    }

    @Test
    fun `the designed white stays on dark glass for every fixed accent but Mono`() {
        for ((name, surface) in surfaces.filter { it.second.isDark }) {
            for (palette in fixed.filter { it.id != AccentPalettes.MONOCHROME_ID }) {
                for (painted in listOf(true, false)) {
                    val ink = AccentPalettes.accentFillInk(palette, glass = true, painted = painted, over = surface.background)
                    assertEquals(Argb.WHITE, ink, "${palette.displayName} on $name painted=$painted")
                }
            }
        }
    }

    @Test
    fun `a designed ink that already reads on a flat fill is kept`() {
        for (palette in listOf(AccentPalettes.boundless, AccentPalettes.reverse, AccentPalettes.bonePalette, AccentPalettes.monochrome)) {
            val ink = AccentPalettes.accentFillInk(palette, glass = false, painted = true, over = SurfaceTokens.Dark.background)
            assertEquals(palette.onAccent, ink, palette.displayName)
        }
    }

    @Test
    fun `a pale accent takes the near black on light glass and on its flat fill`() {
        val pale = AccentPalettes.mint
        val light = SurfaceTokens.Light.background
        assertEquals(AccentPalettes.darkInk, AccentPalettes.accentFillInk(pale, glass = true, painted = true, over = light))
        assertEquals(AccentPalettes.darkInk, AccentPalettes.accentFillInk(pale, glass = false, painted = true, over = light))
    }

    @Test
    fun `a palette made from a seed carries the ink that reads on its own fill`() {
        for (palette in seeds) {
            assertTrue(palette.onAccent == Argb.WHITE || palette.onAccent == AccentPalettes.darkInk)
            assertTrue(Argb.contrast(palette.onAccent, flatMiddle(palette)) >= AccentPalettes.FILL_INK_CONTRAST, palette.tint.toString(16))
        }
    }

    @Test
    fun `high contrast still takes the better of the two over the fill`() {
        for (palette in palettes) {
            val ink =
                AccentPalettes.accentFillInk(
                    palette,
                    glass = false,
                    painted = true,
                    over = SurfaceTokens.Light.background,
                    highContrast = true,
                )
            val other = if (ink == Argb.WHITE) AccentPalettes.darkInk else Argb.WHITE
            assertTrue(Argb.contrast(ink, flatMiddle(palette)) >= Argb.contrast(other, flatMiddle(palette)))
        }
    }
}
