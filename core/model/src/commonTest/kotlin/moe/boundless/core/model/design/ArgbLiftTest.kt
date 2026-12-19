package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArgbLiftTest {
    private fun solid(rgb: Int): Int = (0xFF shl 24) or rgb

    @Test
    fun `lift leaves a color that already reads`() {
        val white = Argb.WHITE
        assertEquals(white, Argb.liftToContrast(white, Argb.BLACK, solid(0x101014), 4.5))
    }

    @Test
    fun `lift stops at the first tenth that reaches the ratio`() {
        val tint = solid(0x4B3AED)
        val page = solid(0x0A0B11)
        val lifted = Argb.liftToContrast(tint, Argb.WHITE, page, 4.5)
        assertTrue(Argb.contrast(lifted, page) >= 4.5)
        val tenth = (0..10).first { Argb.lerp(tint, Argb.WHITE, it / 10.0) == lifted }
        assertTrue(tenth > 0)
        assertTrue(Argb.contrast(Argb.lerp(tint, Argb.WHITE, (tenth - 1) / 10.0), page) < 4.5)
    }

    @Test
    fun `lift gives the target when no tenth reaches`() {
        val gray = solid(0x808080)
        assertEquals(gray, Argb.liftToContrast(gray, gray, gray, 4.5))
    }

    @Test
    fun `either leaves a color that already reads`() {
        val white = Argb.WHITE
        assertEquals(white, Argb.liftToContrastEither(white, solid(0x101014), 4.5))
    }

    @Test
    fun `either goes dark on a mid tone card where white cannot reach`() {
        val card = solid(0x7A7A80)
        val ink = Argb.liftToContrastEither(solid(0xE6E6EB), card, 4.5)
        assertTrue(Argb.contrast(ink, card) >= 4.5)
        assertTrue(Argb.luminance(ink) < Argb.luminance(card))
    }

    @Test
    fun `either goes light on a dark card`() {
        val card = solid(0x202028)
        val ink = Argb.liftToContrastEither(solid(0x4B3AED), card, 4.5)
        assertTrue(Argb.contrast(ink, card) >= 4.5)
        assertTrue(Argb.luminance(ink) > Argb.luminance(card))
    }

    @Test
    fun `either returns the better of two poor choices when neither reaches`() {
        val card = solid(0x808080)
        val ink = Argb.liftToContrastEither(solid(0x808080), card, 21.0)
        assertTrue(Argb.contrast(ink, card) > 3.0)
        assertTrue(ink == Argb.WHITE || ink == Argb.BLACK)
    }

    @Test
    fun `either picks the side closer to the color when both reach`() {
        // A mid tone on a page both ends can beat: the lighter color lifts toward white.
        val page = solid(0x808080)
        val ink = Argb.liftToContrastEither(solid(0x909090), page, 1.5)
        assertTrue(Argb.luminance(ink) > Argb.luminance(page))
    }
}
