package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SurfaceTokensTest {
    private fun solid(rgb: Int): Int = (0xFF shl 24) or rgb

    @Test
    fun `dark equals its Dart literals`() {
        val t = SurfaceTokens.Dark
        assertEquals(solid(0x0A0B11), t.background)
        assertEquals(solid(0x14161F), t.surfaceSolid)
        assertEquals(solid(0xE9EBF5), t.text)
        assertEquals(solid(0x868DA5), t.textMuted)
        assertEquals(0x17FFFFFF, t.border)
        assertEquals(0x29FFFFFF, t.borderStrong)
    }

    @Test
    fun `amoled equals its Dart literals`() {
        val t = SurfaceTokens.Amoled
        assertEquals(solid(0x000000), t.background)
        assertEquals(solid(0x0D0F18), t.surfaceSolid)
        assertEquals(solid(0xE9EBF5), t.text)
        assertEquals(solid(0x868DA5), t.textMuted)
        assertEquals(0x17FFFFFF, t.border)
        assertEquals(0x29FFFFFF, t.borderStrong)
    }

    @Test
    fun `light equals its Dart literals`() {
        val t = SurfaceTokens.Light
        assertEquals(solid(0xF3F3FA), t.background)
        assertEquals(solid(0xFFFFFF), t.surfaceSolid)
        assertEquals(solid(0x14161F), t.text)
        assertEquals(solid(0x5B5F72), t.textMuted)
        assertEquals(0x21241D57, t.border)
        assertEquals(0x38241D57, t.borderStrong)
    }

    @Test
    fun `dark and amoled are dark and light is not`() {
        assertTrue(SurfaceTokens.Dark.isDark)
        assertTrue(SurfaceTokens.Amoled.isDark)
        assertFalse(SurfaceTokens.Light.isDark)
    }

    @Test
    fun `the card rim is white at 8 percent on dark and 70 on light`() {
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.08), SurfaceTokens.Dark.rim)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.08), SurfaceTokens.Amoled.rim)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.7), SurfaceTokens.Light.rim)
        assertEquals(0x14FFFFFF, SurfaceTokens.Dark.rim)
        assertEquals(0xB3FFFFFF.toInt(), SurfaceTokens.Light.rim)
    }

    @Test
    fun `the card shadow is black on dark and navy on light`() {
        val dark = SurfaceTokens.Dark.cardShadow
        assertEquals(0xBF000000.toInt(), dark.color)
        val light = SurfaceTokens.Light.cardShadow
        assertEquals(0x4714163C, light.color)
        for (shadow in listOf(dark, light)) {
            assertEquals(0.0, shadow.dx)
            assertEquals(10.0, shadow.dy)
            assertEquals(26.0, shadow.blur)
            assertEquals(-16.0, shadow.spread)
        }
    }

    @Test
    fun `glass ink is white on dark and black on light`() {
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.05), SurfaceTokens.Dark.glassInk(0.05))
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.12), SurfaceTokens.Amoled.glassInk(0.12))
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.05), SurfaceTokens.Light.glassInk(0.05))
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.12), SurfaceTokens.Light.glassInk(0.12))
    }

    @Test
    fun `a surface with lighter text than page is dark whatever its values`() {
        val custom = SurfaceTokens(Argb.BLACK, Argb.BLACK, Argb.WHITE, Argb.WHITE, 0, 0)
        assertTrue(custom.isDark)
        assertFalse(SurfaceTokens(Argb.WHITE, Argb.WHITE, Argb.BLACK, Argb.BLACK, 0, 0).isDark)
    }
}
