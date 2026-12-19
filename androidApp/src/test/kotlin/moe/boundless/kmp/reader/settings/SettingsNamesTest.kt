package moe.boundless.kmp.reader.settings

import moe.boundless.feature.reader.settings.SettingOption
import moe.boundless.feature.reader.settings.SettingRow
import kotlin.test.Test
import kotlin.test.assertEquals

/** The names are the contract between the shared holder and the strings file, so each form is pinned. */
class SettingsNamesTest {
    @Test
    fun `a title is the prefix and the id`() {
        assertEquals("reader_settings_fullScreen", SettingsNames.title("fullScreen"))
    }

    @Test
    fun `a sheet title and a hint hang a suffix on the id`() {
        assertEquals("reader_settings_rotationLock_sheet", SettingsNames.sheetTitle("rotationLock"))
        assertEquals("reader_settings_fullScreen_summary", SettingsNames.summary("fullScreen"))
    }

    @Test
    fun `an option name joins the row id and the option id`() {
        assertEquals("reader_settings_tapZones_lShaped", SettingsNames.option("tapZones", "lShaped"))
        assertEquals("reader_settings_readingMode_pagedLtr", SettingsNames.option("readingMode", "pagedLtr"))
    }

    @Test
    fun `a heading is section then the id`() {
        assertEquals("reader_settings_section_rotation", SettingsNames.section("rotation"))
        assertEquals("reader_settings_section_privacy", SettingsNames.section("privacy"))
    }

    @Test
    fun `a toggle with a hint id uses it in place of its own summary`() {
        val plain = SettingRow.Toggle("incognito", value = false)
        val always = SettingRow.Toggle("incognito", value = true, enabled = false, hintId = "incognito_always_summary")

        assertEquals("reader_settings_incognito_summary", SettingsNames.hint(plain))
        assertEquals("reader_settings_incognito_always_summary", SettingsNames.hint(always))
    }

    @Test
    fun `every other row kind uses its own summary`() {
        val rows =
            listOf(
                SettingRow.Slider("brightness", 100.0, 0.0, 200.0, 1.0),
                SettingRow.Choice("tapZones", listOf(SettingOption("edges")), "edges"),
                SettingRow.Action("clearTitleFilters", destructive = true),
                SettingRow.TapGrid("tapGrid", grid = null, custom = false),
                SettingRow.FloatingButtons("floatingButtons", picks = emptyList(), max = 4),
            )

        assertEquals(rows.map { "reader_settings_${it.id}_summary" }, rows.map { SettingsNames.hint(it) })
    }

    @Test
    fun `the alert of a button has a title a message and an action`() {
        assertEquals("reader_settings_clearTitleFilters_confirm_title", SettingsNames.confirmTitle("clearTitleFilters"))
        assertEquals("reader_settings_clearTitleFilters_confirm_message", SettingsNames.confirmMessage("clearTitleFilters"))
        assertEquals("reader_settings_clearTitleFilters_confirm_action", SettingsNames.confirmAction("clearTitleFilters"))
    }
}
