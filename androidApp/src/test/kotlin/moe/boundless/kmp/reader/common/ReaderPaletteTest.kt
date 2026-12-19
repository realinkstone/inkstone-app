package moe.boundless.kmp.reader.common

import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.model.reader.luminanceOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderPaletteTest {
    @Test
    fun `a white page gets the light tone and a black page the dark one`() {
        assertEquals(ChromeTone.Light, ReaderPalette.toneOver(0xFFFFFFFF.toInt()))
        assertEquals(ChromeTone.Dark, ReaderPalette.toneOver(0xFF000000.toInt()))
    }

    @Test
    fun `the line is a luminance of 0 point 35`() {
        // Gray 160 is just above the line and gray 159 just below it.
        assertTrue(luminanceOf(0xFFA0A0A0.toInt()) > ReaderPalette.LIGHT_ABOVE)
        assertTrue(luminanceOf(0xFF9F9F9F.toInt()) < ReaderPalette.LIGHT_ABOVE)
        assertEquals(ChromeTone.Light, ReaderPalette.toneOver(0xFFA0A0A0.toInt()))
        assertEquals(ChromeTone.Dark, ReaderPalette.toneOver(0xFF9F9F9F.toInt()))
    }

    @Test
    fun `sepia and warm paper pages are light and a dark gray page is dark`() {
        assertEquals(ChromeTone.Light, ReaderPalette.toneOver(0xFFF4ECD8.toInt()))
        assertEquals(ChromeTone.Dark, ReaderPalette.toneOver(0xFF303030.toInt()))
    }

    @Test
    fun `the comic chrome is always the dark tone`() {
        assertEquals(ChromeTone.Dark, ReaderPalette.comicTone)
    }

    @Test
    fun `the light tone has dark ink on a light surface and the dark tone the reverse`() {
        val light = ReaderPalette.colors(ChromeTone.Light)
        val dark = ReaderPalette.colors(ChromeTone.Dark)

        assertTrue(luminanceOf(light.surface.toArgb()) > luminanceOf(light.onSurface.toArgb()))
        assertTrue(luminanceOf(dark.surface.toArgb()) < luminanceOf(dark.onSurface.toArgb()))
    }

    @Test
    fun `muted ink is the main ink faded and not a gray`() {
        for (tone in ChromeTone.entries) {
            val colors = ReaderPalette.colors(tone)
            assertEquals(colors.onSurface.copy(alpha = 0.72f), colors.onSurfaceMuted)
        }
    }
}
