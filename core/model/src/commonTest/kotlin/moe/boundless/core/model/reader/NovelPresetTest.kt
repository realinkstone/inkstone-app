package moe.boundless.core.model.reader

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelPresetTest {
    @Test
    fun `every look stays inside the ranges of the sliders it sets`() {
        for (preset in NovelPreset.entries) {
            assertTrue(preset.fontSize in 80.0..160.0, "${preset.name} font size")
            assertTrue(preset.lineSpacing in 0.8..2.0, "${preset.name} line spacing")
            assertTrue(preset.paragraphSpacing in 4.0..32.0, "${preset.name} paragraph spacing")
            assertTrue(preset.margins in 60.0..160.0, "${preset.name} margins")
        }
    }

    @Test
    fun `a look writes its appearance and nothing about how pages turn`() {
        val before = NovelReaderSettings(readingMode = NovelReadingMode.PagedRtl, tapZones = TapZones.Disabled, pageCurl = false)

        val after = NovelPreset.Book.applyTo(before)

        assertEquals(NovelFont.LiterarySerif, after.font)
        assertEquals(TextBackground.Sepia, after.textBackground)
        assertTrue(after.justify)
        assertTrue(after.firstLineIndent)
        assertEquals(NovelReadingMode.PagedRtl, after.readingMode)
        assertEquals(TapZones.Disabled, after.tapZones)
        assertFalse(after.pageCurl)
    }

    @Test
    fun `a settings document matches the look that was applied to it and no other`() {
        for (preset in NovelPreset.entries) {
            val applied = preset.applyTo(NovelReaderSettings())
            assertTrue(preset.matches(applied), preset.name)
            for (other in NovelPreset.entries.filter { it != preset }) {
                assertFalse(
                    other.matches(applied),
                    "${other.name} on ${preset.name}",
                )
            }
        }
    }

    @Test
    fun `the dark pages offered for the dark mode choice include the new dark ones`() {
        val dark = TextBackground.darkChoices
        for (page in listOf(TextBackground.Slate, TextBackground.Forest, TextBackground.Amber, TextBackground.SolarizedDark)) {
            assertTrue(page in dark, page.name)
        }
        for (page in listOf(
            TextBackground.Mint,
            TextBackground.Lavender,
            TextBackground.Rose,
            TextBackground.Gray,
            TextBackground.Solarized,
        )) {
            assertFalse(page in dark, page.name)
        }
    }

    @Test
    fun `every page has an ink that reads on it`() {
        for (page in TextBackground.entries) {
            assertTrue(contrast(page.background, page.foreground) >= 4.5, "${page.name} contrast")
        }
    }

    @Test
    fun `the settings offer five pages and AMOLED is one of them`() {
        assertEquals(
            listOf(TextBackground.Paper, TextBackground.White, TextBackground.Sepia, TextBackground.Dark, TextBackground.Black),
            TextBackground.simpleChoices,
        )
        assertEquals(listOf(TextBackground.Dark, TextBackground.Black), TextBackground.simpleDarkChoices)
        assertTrue(TextBackground.simpleDarkChoices.all { it in TextBackground.darkChoices })
        assertEquals(0xFF000000.toInt(), TextBackground.Black.background, "the AMOLED page is true black")
    }

    @Test
    fun `every preset page still draws though the settings no longer list it`() {
        val listed = TextBackground.simpleChoices.toSet()
        val used = NovelPreset.entries.map { it.page }.toSet()
        assertTrue((used - listed).isNotEmpty(), "presets still reach pages beyond the five")
        for (page in used) assertTrue(page in TextBackground.entries)
    }

    private fun contrast(
        a: Int,
        b: Int,
    ): Double {
        val high = maxOf(luminance(a), luminance(b))
        val low = minOf(luminance(a), luminance(b))
        return (high + 0.05) / (low + 0.05)
    }

    private fun luminance(argb: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)
    }
}
