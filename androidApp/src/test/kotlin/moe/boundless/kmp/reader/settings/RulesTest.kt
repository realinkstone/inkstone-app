package moe.boundless.kmp.reader.settings

import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import moe.boundless.core.model.reader.TapZones
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingOption
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.reader.settings.SettingsSection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The pure rules of the picker, the list, the tap grid editor and the floating button picker. */
class RulesTest {
    @Test
    fun `a short list opens a menu and a long one a sheet`() {
        assertEquals(PickerStyle.Menu, PickerRules.style(2))
        assertEquals(PickerStyle.Menu, PickerRules.style(PickerRules.MENU_MAX_OPTIONS))
        assertEquals(PickerStyle.Sheet, PickerRules.style(PickerRules.MENU_MAX_OPTIONS + 1))
        assertEquals(PickerStyle.Sheet, PickerRules.style(8))
    }

    @Test
    fun `a heading and its rows come in order and an empty section is left out`() {
        val state =
            ReadingSettingsUiState(
                sections =
                    listOf(
                        SettingsSection(
                            "display",
                            listOf(SettingRow.Toggle("fullScreen", true), SettingRow.Slider("pageSpacing", 4.0, 0.0, 24.0, 1.0)),
                        ),
                        SettingsSection("empty", emptyList()),
                        SettingsSection("actions", listOf(SettingRow.Action("resetNovelReaderSettings", destructive = true))),
                    ),
            )

        val entries = entriesOf(state)

        assertEquals(
            listOf(
                "section:display",
                "row:display:fullScreen",
                "row:display:pageSpacing",
                "section:actions",
                "row:actions:resetNovelReaderSettings",
            ),
            entries.map { it.key },
        )
        assertEquals(
            listOf(
                SettingsEntry.TYPE_HEADER,
                SettingsEntry.TYPE_TOGGLE,
                SettingsEntry.TYPE_SLIDER,
                SettingsEntry.TYPE_HEADER,
                SettingsEntry.TYPE_ACTION,
            ),
            entries.map { it.type },
        )
    }

    @Test
    fun `the same row id in two sections gets two keys`() {
        val row = SettingRow.Toggle("einkMode", false)
        val state = ReadingSettingsUiState(sections = listOf(SettingsSection("display", listOf(row)), SettingsSection("eink", listOf(row))))

        val rowKeys = entriesOf(state).filterIsInstance<SettingsEntry.Item>().map { it.key }

        assertEquals(listOf("row:display:einkMode", "row:eink:einkMode"), rowKeys)
    }

    @Test
    fun `the editors share one content type and the plain rows each have their own`() {
        val types =
            listOf(
                SettingRow.Toggle("a", true),
                SettingRow.Slider("b", 1.0, 0.0, 2.0, 1.0),
                SettingRow.Choice("c", listOf(SettingOption("x")), "x"),
                SettingRow.Action("d"),
                SettingRow.TapGrid("e", null, false),
                SettingRow.FloatingButtons("f", emptyList(), 4),
            ).map { SettingsEntry.typeOf(it) }

        assertEquals(
            listOf(
                SettingsEntry.TYPE_TOGGLE,
                SettingsEntry.TYPE_SLIDER,
                SettingsEntry.TYPE_CHOICE,
                SettingsEntry.TYPE_ACTION,
                SettingsEntry.TYPE_EDITOR,
                SettingsEntry.TYPE_EDITOR,
            ),
            types,
        )
    }

    @Test
    fun `a missing grid is nine cells that do nothing`() {
        val cells = GridRules.cells(null)

        assertEquals(TapGridArea.entries, cells.map { it.area })
        assertTrue(cells.all { it.tap == TapGridAction.None && it.longTap == TapGridAction.None })
    }

    @Test
    fun `cells carry the tap and long tap of their area`() {
        val grid =
            ReaderTapGrid.Cleared
                .withCell(TapGridArea.TopLeft, TapGridCell(TapGridAction.PreviousPage, TapGridAction.ShowMenu))
                .withCell(TapGridArea.BottomRight, TapGridCell(TapGridAction.NextPage))

        val cells = GridRules.cells(grid)

        assertEquals(GridCell(TapGridArea.TopLeft, TapGridAction.PreviousPage, TapGridAction.ShowMenu), cells.first())
        assertEquals(GridCell(TapGridArea.BottomRight, TapGridAction.NextPage, TapGridAction.None), cells.last())
        assertEquals(TapGridAction.None, cells[TapGridArea.MiddleCenter.ordinal].tap)
    }

    @Test
    fun `a preset grid shows the preset it was sampled from`() {
        val cells = GridRules.cells(ReaderTapGrid.fromPreset(TapZones.Edges, longTapMenu = true))

        assertTrue(cells.any { it.tap == TapGridAction.NextPage })
        assertTrue(cells.all { it.longTap == TapGridAction.ShowMenu })
    }

    @Test
    fun `the cells are drawn as three rows of three`() {
        val rows = GridRules.rows(GridRules.cells(null))

        assertEquals(listOf(3, 3, 3), rows.map { it.size })
        assertEquals(TapGridArea.MiddleLeft, rows[1].first().area)
        assertEquals(TapGridArea.BottomRight, rows[2].last().area)
    }

    @Test
    fun `only a comic grid has a long tap`() {
        assertTrue(GridRules.hasLongTap(ReadingSettingsKind.Comics))
        assertFalse(GridRules.hasLongTap(ReadingSettingsKind.Novels))
    }

    @Test
    fun `picking a tap keeps the long tap of a comic cell`() {
        val cell = GridCell(TapGridArea.TopCenter, TapGridAction.ToggleControls, TapGridAction.ShowMenu)

        val event = GridRules.setCell(ReadingSettingsKind.Comics, cell, tap = TapGridAction.NextChapter)

        assertEquals(ReadingSettingsEvent.SetTapGridCell(TapGridArea.TopCenter, TapGridAction.NextChapter, TapGridAction.ShowMenu), event)
    }

    @Test
    fun `picking a long tap keeps the tap`() {
        val cell = GridCell(TapGridArea.TopCenter, TapGridAction.ToggleControls, TapGridAction.None)

        val event = GridRules.setCell(ReadingSettingsKind.Comics, cell, longTap = TapGridAction.ShowMenu)

        assertEquals(
            ReadingSettingsEvent.SetTapGridCell(TapGridArea.TopCenter, TapGridAction.ToggleControls, TapGridAction.ShowMenu),
            event,
        )
    }

    @Test
    fun `a novel cell never carries a long tap`() {
        val cell = GridCell(TapGridArea.MiddleCenter, TapGridAction.None, TapGridAction.ShowMenu)

        val event = GridRules.setCell(ReadingSettingsKind.Novels, cell, tap = TapGridAction.NextPage)

        assertEquals(ReadingSettingsEvent.SetTapGridCell(TapGridArea.MiddleCenter, TapGridAction.NextPage, TapGridAction.None), event)
    }

    @Test
    fun `the caption follows the kind and whether the grid is in use`() {
        assertEquals(GridCaption.OnComics, GridRules.caption(ReadingSettingsKind.Comics, custom = true))
        assertEquals(GridCaption.OffComics, GridRules.caption(ReadingSettingsKind.Comics, custom = false))
        assertEquals(GridCaption.OnNovels, GridRules.caption(ReadingSettingsKind.Novels, custom = true))
        assertEquals(GridCaption.OffNovels, GridRules.caption(ReadingSettingsKind.Novels, custom = false))
    }

    @Test
    fun `use preset layouts is offered only to a novel grid in use`() {
        val always = listOf(GridMenuItem.ResetToDefaults, GridMenuItem.ClearAll)

        assertEquals(always, GridRules.menu(ReadingSettingsKind.Comics, custom = true))
        assertEquals(always, GridRules.menu(ReadingSettingsKind.Comics, custom = false))
        assertEquals(always, GridRules.menu(ReadingSettingsKind.Novels, custom = false))
        assertEquals(always + GridMenuItem.UsePresets, GridRules.menu(ReadingSettingsKind.Novels, custom = true))
    }

    @Test
    fun `every button is listed and the picks are numbered in pick order`() {
        val choices = FloatingRules.choices(listOf(ReaderFloatingButton.SharePage, ReaderFloatingButton.RotateScreen), max = 4)

        assertEquals(ReaderFloatingButton.entries, choices.map { it.button })
        assertEquals(1, choices.first { it.button == ReaderFloatingButton.SharePage }.order)
        assertEquals(2, choices.first { it.button == ReaderFloatingButton.RotateScreen }.order)
        assertEquals(0, choices.first { it.button == ReaderFloatingButton.AutoScroll }.order)
        assertTrue(choices.all { it.enabled })
    }

    @Test
    fun `at the limit the unpicked buttons wait and the picked ones can be removed`() {
        val picks = ReaderFloatingButton.entries.take(4)

        val choices = FloatingRules.choices(picks, max = 4)

        assertTrue(choices.filter { it.picked }.all { it.enabled })
        assertTrue(choices.filterNot { it.picked }.none { it.enabled })
        assertEquals(2, choices.count { !it.picked })
        assertTrue(FloatingRules.isFull(picks, max = 4))
    }

    @Test
    fun `fewer than the limit is not full`() {
        assertFalse(FloatingRules.isFull(emptyList(), max = 4))
        assertFalse(FloatingRules.isFull(ReaderFloatingButton.entries.take(3), max = 4))
    }
}
