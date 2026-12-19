package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppearanceSettingsTest {
    @Test
    fun `a fresh document holds the defaults of the design`() {
        val settings = AppearanceSettings()
        assertEquals("boundless", settings.accentId)
        assertEquals(AppearanceMode.Dark, settings.mode)
        assertEquals(ChromeFinish.Flat, settings.finish)
        assertEquals(false, settings.reduceVisualEffects)
        assertEquals(UiFont.Bricolage, settings.uiFont)
        assertEquals(true, settings.dynamicCoverAccentEnabled)
        assertEquals(1.0, settings.uiTextScale)
        assertNull(settings.systemAccentSeed)
    }

    @Test
    fun `the default accent id is the one palette the picker starts on`() {
        assertEquals(AccentPalettes.boundless, AccentPalettes.byId(AppearanceSettings().accentId))
    }

    @Test
    fun `each enum keeps the Flutter name as its stored name`() {
        assertEquals(listOf("system", "light", "dark", "amoled"), AppearanceMode.entries.map { it.storedName })
        assertEquals(listOf("flat", "glass"), ChromeFinish.entries.map { it.storedName })
        assertEquals(listOf("bricolage", "system"), UiFont.entries.map { it.storedName })
    }

    @Test
    fun `every stored name parses back to its value`() {
        AppearanceMode.entries.forEach { assertEquals(it, AppearanceMode.parse(it.storedName)) }
        ChromeFinish.entries.forEach { assertEquals(it, ChromeFinish.parse(it.storedName)) }
        UiFont.entries.forEach { assertEquals(it, UiFont.parse(it.storedName)) }
    }

    @Test
    fun `an unknown or missing name takes the default`() {
        assertEquals(AppearanceMode.Dark, AppearanceMode.parse("sepia"))
        assertEquals(AppearanceMode.Dark, AppearanceMode.parse(null))
        assertEquals(AppearanceMode.Dark, AppearanceMode.parse(""))
        assertEquals(ChromeFinish.Flat, ChromeFinish.parse("frosted"))
        assertEquals(ChromeFinish.Flat, ChromeFinish.parse(null))
        assertEquals(UiFont.Bricolage, UiFont.parse("comicSans"))
        assertEquals(UiFont.Bricolage, UiFont.parse(null))
    }

    @Test
    fun `names are matched exactly like the Flutter enum lookup`() {
        assertEquals(AppearanceMode.Dark, AppearanceMode.parse("Amoled"))
        assertEquals(ChromeFinish.Flat, ChromeFinish.parse("GLASS"))
        assertEquals(UiFont.Bricolage, UiFont.parse("System"))
    }

    @Test
    fun `the enum defaults are the settings defaults`() {
        val settings = AppearanceSettings()
        assertEquals(AppearanceMode.Default, settings.mode)
        assertEquals(ChromeFinish.Default, settings.finish)
        assertEquals(UiFont.Default, settings.uiFont)
    }

    @Test
    fun `normalizing clamps and snaps the text size and leaves the rest`() {
        val raw =
            AppearanceSettings(
                accentId = "materialYou",
                mode = AppearanceMode.Amoled,
                finish = ChromeFinish.Glass,
                reduceVisualEffects = true,
                uiFont = UiFont.System,
                dynamicCoverAccentEnabled = false,
                uiTextScale = 1.07,
                systemAccentSeed = 0x3F6FE0,
            )
        assertEquals(raw.copy(uiTextScale = 1.05), raw.normalized())
        assertEquals(1.30, raw.copy(uiTextScale = 3.0).normalized().uiTextScale)
        assertEquals(0.85, raw.copy(uiTextScale = 0.1).normalized().uiTextScale)
        assertEquals(1.0, raw.copy(uiTextScale = Double.NaN).normalized().uiTextScale)
    }

    @Test
    fun `normalizing a normal document changes nothing`() {
        val settings = AppearanceSettings(uiTextScale = 1.15)
        assertEquals(settings, settings.normalized())
    }

    @Test
    fun `a stored Wallpaper id with no seed survives a copy`() {
        val settings = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)
        val next = settings.copy(uiTextScale = 1.1).normalized()
        assertEquals("materialYou", next.accentId)
        assertNull(next.systemAccentSeed)
    }

    @Test
    fun `the cached seed is kept as given`() {
        val seed = 0xFF3F6FE0.toInt()
        val settings = AppearanceSettings(systemAccentSeed = seed)
        assertEquals(seed, settings.systemAccentSeed)
        assertTrue(settings.copy(accentId = "mint").systemAccentSeed == seed)
    }
}
