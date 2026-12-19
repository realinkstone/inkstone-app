package moe.boundless.kmp.settings.appearance

import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.UiFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class AppearanceTagsTest {
    @Test
    fun `the fixed tags are the names tests use`() {
        assertEquals("appearance_back", AppearanceTags.BACK)
        assertEquals("appearance_list", AppearanceTags.LIST)
        assertEquals("appearance_accents", AppearanceTags.ACCENTS)
        assertEquals("appearance_dynamic_cover_accent", AppearanceTags.DYNAMIC_COVER_ACCENT)
        assertEquals("appearance_theme_note", AppearanceTags.THEME_NOTE)
        assertEquals("appearance_reduce_effects", AppearanceTags.REDUCE_EFFECTS)
    }

    @Test
    fun `a display segment is tagged by the stored name of its mode`() {
        assertEquals("appearance_display_system", AppearanceTags.displayMode(AppearanceMode.System))
        assertEquals("appearance_display_amoled", AppearanceTags.displayMode(AppearanceMode.Amoled))
    }

    @Test
    fun `a theme segment is tagged by the stored name of its finish`() {
        assertEquals("appearance_theme_flat", AppearanceTags.finish(ChromeFinish.Flat))
        assertEquals("appearance_theme_glass", AppearanceTags.finish(ChromeFinish.Glass))
    }

    @Test
    fun `a font segment is tagged by the stored name of its font`() {
        assertEquals("appearance_font_bricolage", AppearanceTags.font(UiFont.Bricolage))
        assertEquals("appearance_font_system", AppearanceTags.font(UiFont.System))
    }

    @Test
    fun `every segment of the page has its own tag`() {
        val tags =
            AppearanceMode.entries.map { AppearanceTags.displayMode(it) } +
                ChromeFinish.entries.map { AppearanceTags.finish(it) } +
                UiFont.entries.map { AppearanceTags.font(it) } +
                listOf(
                    AppearanceTags.BACK,
                    AppearanceTags.LIST,
                    AppearanceTags.ACCENTS,
                    AppearanceTags.DYNAMIC_COVER_ACCENT,
                    AppearanceTags.THEME_NOTE,
                    AppearanceTags.REDUCE_EFFECTS,
                )

        assertEquals(tags.size, tags.toSet().size)
    }

    @Test
    fun `no tag can be taken for the hub row or another page`() {
        val tags =
            AppearanceMode.entries.map { AppearanceTags.displayMode(it) } +
                listOf(AppearanceTags.BACK, AppearanceTags.LIST, AppearanceTags.ACCENTS)

        assertTrue(tags.all { it.startsWith("appearance_") })
        assertTrue(tags.none { it == "more_appearance" })
    }
}
