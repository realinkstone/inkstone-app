package moe.boundless.kmp.reader.settings

import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The device checks find nodes by these strings, so a rename must fail here first. */
class ReaderSettingsTagsTest {
    @Test
    fun `the fixed tags keep their names`() {
        val fixed =
            listOf(
                ReaderSettingsTags.PAGE to "reader_settings_page",
                ReaderSettingsTags.BACK to "reader_settings_back",
                ReaderSettingsTags.KIND_SWITCH to "reader_settings_kind",
                ReaderSettingsTags.LIST to "reader_settings_list",
                ReaderSettingsTags.PREVIEW to "reader_settings_preview",
                ReaderSettingsTags.PRESETS to "reader_settings_presets",
                ReaderSettingsTags.LOADING to "reader_settings_loading",
                ReaderSettingsTags.CHOICE_SHEET to "reader_settings_choice_sheet",
                ReaderSettingsTags.CONFIRM to "reader_settings_confirm",
                ReaderSettingsTags.CONFIRM_ACTION to "reader_settings_confirm_action",
                ReaderSettingsTags.CONFIRM_CANCEL to "reader_settings_confirm_cancel",
                ReaderSettingsTags.GRID_EDITOR to "reader_settings_grid_editor",
                ReaderSettingsTags.GRID_CLOSE to "reader_settings_grid_close",
                ReaderSettingsTags.GRID_MORE to "reader_settings_grid_more",
                ReaderSettingsTags.GRID_RESET to "reader_settings_grid_reset",
                ReaderSettingsTags.GRID_CLEAR to "reader_settings_grid_clear",
                ReaderSettingsTags.GRID_PRESETS to "reader_settings_grid_presets",
                ReaderSettingsTags.GRID_CAPTION to "reader_settings_grid_caption",
                ReaderSettingsTags.CELL_SHEET to "reader_settings_cell_sheet",
                ReaderSettingsTags.FLOATING_SHEET to "reader_settings_floating_sheet",
                ReaderSettingsTags.FLOATING_FULL to "reader_settings_floating_full",
            )

        fixed.forEach { (tag, name) -> assertEquals(name, tag) }
        assertEquals(fixed.size, fixed.map { it.first }.toSet().size)
    }

    @Test
    fun `the built tags keep their shape`() {
        assertEquals("reader_settings_kind_comics", ReaderSettingsTags.kind(ReadingSettingsKind.Comics))
        assertEquals("reader_settings_kind_novels", ReaderSettingsTags.kind(ReadingSettingsKind.Novels))
        assertEquals("reader_settings_row_fullScreen", ReaderSettingsTags.row("fullScreen"))
        assertEquals("reader_settings_preset_book", ReaderSettingsTags.preset("book"))
        assertEquals("reader_settings_section_display", ReaderSettingsTags.header("display"))
        assertEquals("reader_settings_option_tapZones_edges", ReaderSettingsTags.option("tapZones", "edges"))
        assertEquals("reader_settings_grid_cell_topLeft", ReaderSettingsTags.gridCell(TapGridArea.TopLeft))
        assertEquals("reader_settings_cell_tap_nextPage", ReaderSettingsTags.cellTap(TapGridAction.NextPage))
        assertEquals("reader_settings_cell_long_tap_showMenu", ReaderSettingsTags.cellLongTap(TapGridAction.ShowMenu))
        assertEquals("reader_settings_floating_sharePage", ReaderSettingsTags.floatingButton(ReaderFloatingButton.SharePage))
    }

    @Test
    fun `each cell and each button has its own tag`() {
        val cells = TapGridArea.entries.map { ReaderSettingsTags.gridCell(it) }
        val taps = TapGridAction.entries.map { ReaderSettingsTags.cellTap(it) }
        val longs = TapGridAction.entries.map { ReaderSettingsTags.cellLongTap(it) }
        val buttons = ReaderFloatingButton.entries.map { ReaderSettingsTags.floatingButton(it) }

        listOf(cells, taps, longs, buttons).forEach { assertEquals(it.size, it.toSet().size) }
        assertTrue((cells + taps + longs + buttons).all { it.startsWith(ReaderSettingsTags.PREFIX) })
    }
}
