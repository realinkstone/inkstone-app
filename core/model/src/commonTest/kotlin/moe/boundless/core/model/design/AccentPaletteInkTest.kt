package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AccentPaletteInkTest {
    private fun solid(rgb: Int): Int = (0xFF shl 24) or rgb

    private val darkInk = solid(0x0B0B0F)
    private val mono = AccentPalettes.monochrome
    private val monoInk = AccentPalettes.monochromeInk
    private val dark = SurfaceTokens.Dark
    private val light = SurfaceTokens.Light

    // The ink of the palette that a surface of that appearance really shows.
    private fun palette(
        accent: AccentPalette,
        surface: SurfaceTokens,
    ) = accent.forSurface(surface.isDark)

    @Test
    fun `accentInk leaves a tint that already reads`() {
        assertEquals(AccentPalettes.boundless.tint, AccentPalettes.accentInk(AccentPalettes.boundless.tint, light))
    }

    @Test
    fun `accentInk lifts a tint that fails on the dark page`() {
        val tint = AccentPalettes.boundless.tint
        val ink = AccentPalettes.accentInk(tint, dark)
        assertNotEquals(tint, ink)
        assertTrue(Argb.contrast(ink, dark.background) >= 4.5)
    }

    @Test
    fun `accentInk pulls toward the text color`() {
        val ink = AccentPalettes.accentInk(AccentPalettes.boundless.tint, dark)
        assertTrue(Argb.luminance(ink) > Argb.luminance(AccentPalettes.boundless.tint))
        val onLight = AccentPalettes.accentInk(AccentPalettes.mint.tint, light)
        assertTrue(Argb.luminance(onLight) < Argb.luminance(AccentPalettes.mint.tint))
    }

    @Test
    fun `accentInk falls back to the text when nothing in between reads`() {
        // Text that is itself too close to the page: no tenth of the way there reaches 4.5.
        val faint = SurfaceTokens(solid(0x808080), solid(0x808080), solid(0x909090), solid(0x909090), 0, 0)
        assertEquals(faint.text, AccentPalettes.accentInk(solid(0x4B3AED), faint))
    }

    @Test
    fun `Mono on a dark UI has dark ink and on a light UI white ink`() {
        assertEquals(darkInk, palette(mono, dark).onAccent)
        assertEquals(Argb.WHITE, palette(mono, light).onAccent)
    }

    @Test
    fun `every other accent keeps white on both UIs`() {
        for (accent in listOf(AccentPalettes.boundless, AccentPalettes.nova)) {
            assertEquals(Argb.WHITE, palette(accent, dark).onAccent)
            assertEquals(Argb.WHITE, palette(accent, light).onAccent)
        }
    }

    @Test
    fun `a flat fill takes the onAccent ink while it reads and the better of the two when it does not`() {
        for (accent in AccentPalettes.all + AccentPalettes.monochromeInk) {
            val middle = Argb.lerp(accent.accent.first(), accent.accent.last(), 0.5)
            val ink = AccentPalettes.accentFillInk(accent, glass = false, painted = false, over = dark.background)
            if (Argb.contrast(accent.onAccent, middle) >= AccentPalettes.FILL_INK_CONTRAST) {
                assertEquals(accent.onAccent, ink, accent.displayName)
            } else {
                assertNotEquals(accent.onAccent, ink, accent.displayName)
                assertTrue(Argb.contrast(ink, middle) >= AccentPalettes.FILL_INK_CONTRAST, accent.displayName)
            }
        }
    }

    @Test
    fun `glassFillStrength is dense only for the light Mono`() {
        assertEquals(0.88, AccentPalettes.glassFillStrength(mono, painted = false))
        assertEquals(0.94, AccentPalettes.glassFillStrength(mono, painted = true))
        for (accent in AccentPalettes.all.filter { it !== mono } + monoInk) {
            assertEquals(0.34, AccentPalettes.glassFillStrength(accent, painted = false), accent.displayName)
            assertEquals(0.70, AccentPalettes.glassFillStrength(accent, painted = true), accent.displayName)
        }
    }

    @Test
    fun `without an over color Mono on a light page keeps its dark ink on real glass`() {
        assertEquals(darkInk, AccentPalettes.glassFillInk(monoInk, painted = false, over = light.background))
    }

    @Test
    fun `over a dark field Mono on a light page reads light`() {
        assertEquals(Argb.WHITE, AccentPalettes.glassFillInk(monoInk, painted = false, over = dark.surfaceSolid))
    }

    @Test
    fun `Mono on a dark UI is unchanged over a dark field`() {
        val plain = AccentPalettes.glassFillInk(mono, painted = false, over = dark.background)
        assertEquals(darkInk, plain)
        assertEquals(plain, AccentPalettes.glassFillInk(mono, painted = false, over = dark.surfaceSolid))
    }

    @Test
    fun `real glass Mono is silver with dark ink on dark and a dark wash that reads dark on light`() {
        assertEquals(darkInk, AccentPalettes.glassFillInk(mono, painted = false, over = dark.background))
        assertEquals(darkInk, AccentPalettes.glassFillInk(monoInk, painted = false, over = light.background))
    }

    @Test
    fun `painted glass is denser so the dark wash on a light UI reads white`() {
        assertEquals(darkInk, AccentPalettes.glassFillInk(mono, painted = true, over = dark.background))
        assertEquals(Argb.WHITE, AccentPalettes.glassFillInk(monoInk, painted = true, over = light.background))
    }

    @Test
    fun `another accent keeps white on dark glass and turns dark where white would not read on a light page`() {
        for (painted in listOf(false, true)) {
            assertEquals(Argb.WHITE, AccentPalettes.glassFillInk(AccentPalettes.nova, painted, dark.background))
            assertEquals(Argb.WHITE, AccentPalettes.glassFillInk(AccentPalettes.nova, painted, dark.surfaceSolid))
            assertEquals(darkInk, AccentPalettes.glassFillInk(AccentPalettes.nova, painted, light.background))
        }
    }

    @Test
    fun `inkOnWash blends the wash over the page before it chooses`() {
        // A near opaque light wash is light under dark ink; a faint one lets a dark page decide.
        val wash = solid(0xE8E8ED)
        assertEquals(darkInk, AccentPalettes.inkOnWash(mono, wash, 0.9, dark.background))
        assertEquals(Argb.WHITE, AccentPalettes.inkOnWash(mono, wash, 0.1, dark.background))
    }

    @Test
    fun `the glass accent fill uses the glass ink and the flat one onAccent`() {
        assertEquals(
            AccentPalettes.glassFillInk(mono, painted = false, over = dark.background),
            AccentPalettes.accentFillInk(mono, glass = true, painted = false, over = dark.background),
        )
        assertEquals(mono.onAccent, AccentPalettes.accentFillInk(mono, glass = false, painted = false, over = dark.background))
    }

    @Test
    fun `high contrast picks the better of white and dark ink on a flat fill`() {
        for (accent in AccentPalettes.all + monoInk) {
            val middle = Argb.lerp(accent.accent.first(), accent.accent.last(), 0.5)
            val ink = AccentPalettes.accentFillInk(accent, glass = false, painted = false, over = dark.background, highContrast = true)
            val other = if (ink == Argb.WHITE) darkInk else Argb.WHITE
            assertTrue(ink == Argb.WHITE || ink == darkInk, accent.displayName)
            assertTrue(Argb.contrast(ink, middle) >= Argb.contrast(other, middle), accent.displayName)
        }
    }

    @Test
    fun `a light accent like Mint is dark on its flat fill and high contrast turns Reverse from white to dark`() {
        val mint = AccentPalettes.accentFillInk(AccentPalettes.mint, glass = false, painted = false, over = dark.background)
        assertEquals(darkInk, mint)
        val flat = AccentPalettes.accentFillInk(AccentPalettes.reverse, glass = false, painted = false, over = dark.background)
        val high =
            AccentPalettes.accentFillInk(
                AccentPalettes.reverse,
                glass = false,
                painted = false,
                over = dark.background,
                highContrast = true,
            )
        assertEquals(Argb.WHITE, flat)
        assertEquals(darkInk, high)
    }

    @Test
    fun `high contrast keeps white on a dark accent like Void`() {
        val high =
            AccentPalettes.accentFillInk(
                AccentPalettes.bonePalette,
                glass = false,
                painted = false,
                over = dark.background,
                highContrast = true,
            )
        assertEquals(Argb.WHITE, high)
    }

    @Test
    fun `high contrast on glass reads against the wash over the page`() {
        for (accent in AccentPalettes.all) {
            val wash =
                Argb.withAlpha(
                    Argb.lerp(accent.brand[1], accent.brand[3], 0.5),
                    AccentPalettes.glassFillStrength(accent, painted = true),
                )
            val fill = Argb.blend(wash, light.background)
            val ink = AccentPalettes.accentFillInk(accent, glass = true, painted = true, over = light.background, highContrast = true)
            val other = if (ink == Argb.WHITE) darkInk else Argb.WHITE
            assertTrue(Argb.contrast(ink, fill) >= Argb.contrast(other, fill), accent.displayName)
        }
    }
}
