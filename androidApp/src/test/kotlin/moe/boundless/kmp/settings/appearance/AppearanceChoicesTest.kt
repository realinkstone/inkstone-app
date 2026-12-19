package moe.boundless.kmp.settings.appearance

import androidx.compose.ui.graphics.Color
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.UiFont
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.kmp.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the Appearance page offers and which choice it shows as the current one. */
class AppearanceChoicesTest {
    private val seed = 0xFF3F6FE0.toInt()

    private fun state(
        accentId: String = AccentPalettes.DEFAULT_ID,
        wallpaperOffered: Boolean = false,
        systemAccentSeed: Int? = null,
    ) = AppearanceUiState(
        settings = AppearanceSettings(accentId = accentId, systemAccentSeed = systemAccentSeed),
        wallpaperOffered = wallpaperOffered,
        isLoaded = true,
    )

    @Test
    fun `the grid has the nine accents in the order of the picker`() {
        val options = accentOptions(state(), wallpaperLabel = "Wallpaper")

        assertEquals(AccentPalettes.all.map { it.id }, options.map { it.id })
        assertEquals(9, options.size)
        assertEquals(AccentPalettes.all.map { it.displayName }, options.map { it.label })
    }

    @Test
    fun `each swatch shows the tint of its accent`() {
        val options = accentOptions(state(), wallpaperLabel = "Wallpaper")

        assertEquals(AccentPalettes.all.map { Color(it.tint) }, options.map { it.color })
    }

    @Test
    fun `Wallpaper comes last and only when the system has a color`() {
        val without = accentOptions(state(wallpaperOffered = false), wallpaperLabel = "Wallpaper")
        val with = accentOptions(state(wallpaperOffered = true, systemAccentSeed = seed), wallpaperLabel = "Wallpaper")

        assertTrue(without.none { it.id == AccentPalettes.WALLPAPER_ID })
        assertEquals(10, with.size)
        assertEquals(AccentPalettes.WALLPAPER_ID, with.last().id)
        assertEquals("Wallpaper", with.last().label)
    }

    @Test
    fun `the Wallpaper swatch shows the cached system color`() {
        val color = wallpaperColor(state(wallpaperOffered = true, systemAccentSeed = seed))

        assertEquals(Color(AccentPalettes.systemAccent(seed).tint), color)
    }

    @Test
    fun `the Wallpaper swatch falls back to the gray placeholder with no seed`() {
        assertEquals(Color(AccentPalettes.materialYou.tint), wallpaperColor(state(wallpaperOffered = true)))
    }

    @Test
    fun `the stored accent carries the check`() {
        assertEquals("nova", chosenAccentId(state(accentId = "nova")))
        assertEquals("monochrome", chosenAccentId(state(accentId = "monochrome")))
    }

    @Test
    fun `the old Nova name checks Nova`() {
        assertEquals("nova", chosenAccentId(state(accentId = "cosmicOrange")))
    }

    @Test
    fun `an unknown accent checks Default`() {
        assertEquals(AccentPalettes.DEFAULT_ID, chosenAccentId(state(accentId = "chartreuse")))
    }

    @Test
    fun `Wallpaper is checked only while it is offered`() {
        assertEquals(
            AccentPalettes.WALLPAPER_ID,
            chosenAccentId(state(accentId = AccentPalettes.WALLPAPER_ID, wallpaperOffered = true, systemAccentSeed = seed)),
        )
        assertEquals(AccentPalettes.DEFAULT_ID, chosenAccentId(state(accentId = AccentPalettes.WALLPAPER_ID, wallpaperOffered = false)))
    }

    @Test
    fun `the checked swatch is always one of the swatches shown`() {
        val ids = listOf("boundless", "cosmicOrange", "materialYou", "nope", "void")
        for (offered in listOf(true, false)) {
            for (id in ids) {
                val s = state(accentId = id, wallpaperOffered = offered, systemAccentSeed = seed)
                assertTrue(accentOptions(s, "Wallpaper").any { it.id == chosenAccentId(s) }, "$id offered $offered")
            }
        }
    }

    @Test
    fun `Display offers System Light Dark and AMOLED in that order`() {
        assertEquals(listOf(AppearanceMode.System, AppearanceMode.Light, AppearanceMode.Dark, AppearanceMode.Amoled), DisplayModes)
        assertEquals(
            listOf(
                R.string.appearance_display_system,
                R.string.appearance_display_light,
                R.string.appearance_display_dark,
                R.string.appearance_display_amoled,
            ),
            DisplayModes.map { it.labelRes() },
        )
    }

    @Test
    fun `UI Theme offers Normal and Liquid Glass`() {
        assertEquals(listOf(ChromeFinish.Flat, ChromeFinish.Glass), UiThemes)
        assertEquals(listOf(R.string.appearance_theme_normal, R.string.appearance_theme_glass), UiThemes.map { it.labelRes() })
    }

    @Test
    fun `Interface Font offers Default and System`() {
        assertEquals(listOf(UiFont.Bricolage, UiFont.System), InterfaceFonts)
        assertEquals(listOf(R.string.appearance_font_default, R.string.appearance_font_system), InterfaceFonts.map { it.labelRes() })
        assertEquals(R.string.appearance_font_default_hint, UiFont.Bricolage.hintRes())
        assertEquals(R.string.appearance_font_system_hint, UiFont.System.hintRes())
    }

    @Test
    fun `every choice of the model has a segment`() {
        assertEquals(AppearanceMode.entries.toSet(), DisplayModes.toSet())
        assertEquals(ChromeFinish.entries.toSet(), UiThemes.toSet())
        assertEquals(UiFont.entries.toSet(), InterfaceFonts.toSet())
    }

    @Test
    fun `Normal states its cost whatever else is true`() {
        assertEquals(R.string.appearance_theme_note_normal, themeNoteRes(ChromeFinish.Flat, supported = true, heldOff = false))
        assertEquals(R.string.appearance_theme_note_normal, themeNoteRes(ChromeFinish.Flat, supported = false, heldOff = true))
    }

    @Test
    fun `Liquid Glass states its cost when it can show`() {
        assertEquals(R.string.appearance_theme_note_glass, themeNoteRes(ChromeFinish.Glass, supported = true, heldOff = false))
    }

    @Test
    fun `Liquid Glass says so when something holds it off`() {
        assertEquals(R.string.appearance_theme_note_held_off, themeNoteRes(ChromeFinish.Glass, supported = true, heldOff = true))
    }

    @Test
    fun `Liquid Glass says so when the device cannot show it`() {
        assertEquals(R.string.appearance_theme_note_unsupported, themeNoteRes(ChromeFinish.Glass, supported = false, heldOff = false))
        assertEquals(R.string.appearance_theme_note_unsupported, themeNoteRes(ChromeFinish.Glass, supported = false, heldOff = true))
    }

    @Test
    fun `the two switches say what on and off mean`() {
        assertEquals(R.string.appearance_dynamic_cover_on, dynamicCoverSummaryRes(true))
        assertEquals(R.string.appearance_dynamic_cover_off, dynamicCoverSummaryRes(false))
        assertEquals(R.string.appearance_reduce_effects_on, reduceEffectsSummaryRes(true))
        assertEquals(R.string.appearance_reduce_effects_off, reduceEffectsSummaryRes(false))
        assertFalse(dynamicCoverSummaryRes(true) == dynamicCoverSummaryRes(false))
    }
}
