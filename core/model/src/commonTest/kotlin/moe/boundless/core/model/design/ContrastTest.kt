package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertTrue

class ContrastTest {
    private val surfaces = mapOf("dark" to SurfaceTokens.Dark, "amoled" to SurfaceTokens.Amoled, "light" to SurfaceTokens.Light)

    private val palettes: List<AccentPalette> =
        AccentPalettes.all +
            AccentPalettes.monochromeInk +
            AccentPalettes.materialYou +
            listOf(0x010102, 0xFEFEFE, 0x808080, 0xFF0000, 0x00FF00, 0xFFFF00, 0x0000FF, 0x3F6FE0, 0xC9A0A0)
                .map { AccentPalettes.fromSeed((0xFF shl 24) or it, "seed") }

    @Test
    fun `accent ink reads at 4 point 5 on every surface for every palette`() {
        for ((name, surface) in surfaces) {
            for (palette in palettes) {
                val ink = AccentPalettes.accentInk(palette.tint, surface)
                val ratio = Argb.contrast(ink, surface.background)
                assertTrue(ratio >= 4.5, "${palette.displayName} on $name reads $ratio")
            }
        }
    }

    @Test
    fun `accent ink of every palette tint that already reads is the tint`() {
        for ((name, surface) in surfaces) {
            for (palette in palettes) {
                if (Argb.contrast(palette.tint, surface.background) >= 4.5) {
                    assertTrue(AccentPalettes.accentInk(palette.tint, surface) == palette.tint, "${palette.displayName} on $name")
                }
            }
        }
    }

    @Test
    fun `text and muted text read at 4 point 5 on the page and the card`() {
        for ((name, surface) in surfaces) {
            for (ground in listOf(surface.background, surface.surfaceSolid)) {
                assertTrue(Argb.contrast(surface.text, ground) >= 4.5, "text on $name")
                assertTrue(Argb.contrast(surface.textMuted, ground) >= 4.5, "muted on $name")
            }
        }
    }

    @Test
    fun `most raw tints fail 4 point 5 so the ink matters`() {
        val failing = palettes.count { Argb.contrast(it.tint, SurfaceTokens.Dark.background) < 4.5 }
        assertTrue(failing > 0)
    }

    @Test
    fun `the flat ink on an accent fill is one of white and the dark ink`() {
        val ink = AccentPalettes.darkInk
        for (palette in palettes) {
            assertTrue(palette.onAccent == Argb.WHITE || palette.onAccent == ink, palette.displayName)
        }
    }
}
