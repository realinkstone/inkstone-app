package moe.boundless.feature.reader.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DimmerColor
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import moe.boundless.core.model.reader.TapZones
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.settings.specs.NovelSpecGroups
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The editors the generic rows cannot express: the tap grids, the pinned buttons, the novel layout and Reset Novel Reader Settings. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingSettingsEditorsTest {
    private val lShapedWithMenu = ReaderSettings(comics = ComicReaderSettings(tapZones = TapZones.LShaped, showActionsOnLongTap = true))

    @Test
    fun `the first edit of a comic cell starts from the preset in force and leaves the other eight alone`() =
        settingsRig(initial = lShapedWithMenu) { viewModel, preferences ->
            viewModel.onEvent(
                ReadingSettingsEvent.SetTapGridCell(TapGridArea.TopCenter, TapGridAction.NextChapter, TapGridAction.ShowMenu),
            )
            runCurrent()

            val grid = checkNotNull(preferences.current.comics.tapGrid)
            val seed = ReaderTapGrid.fromPreset(TapZones.LShaped, longTapMenu = true)
            assertEquals(TapGridCell(TapGridAction.NextChapter, TapGridAction.ShowMenu), grid.cell(TapGridArea.TopCenter))
            for (area in TapGridArea.entries.filter { it != TapGridArea.TopCenter }) assertEquals(seed.cell(area), grid.cell(area), "$area")
            // The grid is saved; whether it is used is the switch's business, as in the Flutter editor.
            assertFalse(preferences.current.comics.customTapGridEnabled)
        }

    @Test
    fun `every comic cell takes every action`() =
        settingsRig { viewModel, preferences ->
            for (area in TapGridArea.entries) {
                viewModel.onEvent(ReadingSettingsEvent.SetTapGridCell(area, TapGridAction.PreviousChapter, TapGridAction.None))
            }
            runCurrent()

            val grid = checkNotNull(preferences.current.comics.tapGrid)
            for (area in TapGridArea.entries) assertEquals(TapGridAction.PreviousChapter, grid.cell(area).tap, "$area")
        }

    @Test
    fun `Clear All sets every cell to none and Reset to Defaults goes back to the seed of the preset in force`() =
        settingsRig(initial = lShapedWithMenu) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.ClearTapGrid)
            runCurrent()
            assertEquals(ReaderTapGrid.Cleared, preferences.current.comics.tapGrid)
            for (area in TapGridArea.entries) assertEquals(TapGridCell(), checkNotNull(preferences.current.comics.tapGrid).cell(area))

            viewModel.onEvent(ReadingSettingsEvent.ResetTapGrid)
            runCurrent()
            assertEquals(ReaderTapGrid.fromPreset(TapZones.LShaped, longTapMenu = true), preferences.current.comics.tapGrid)
        }

    @Test
    fun `the custom grid switch seeds the grid and the row follows it`() =
        settingsRig { viewModel, preferences ->
            val before = viewModel.row("tapGrid") as SettingRow.TapGrid
            assertFalse(before.custom)
            assertFalse(before.enabled)
            assertEquals(ReaderTapGrid.fromPreset(TapZones.DefaultZones, longTapMenu = true), before.grid)

            viewModel.onEvent(ReadingSettingsEvent.SetToggle("customTapGridEnabled", true))
            runCurrent()

            assertTrue(preferences.current.comics.customTapGridEnabled)
            assertEquals(ReaderTapGrid.fromPreset(TapZones.DefaultZones, longTapMenu = true), preferences.current.comics.tapGrid)
            val after = viewModel.row("tapGrid") as SettingRow.TapGrid
            assertTrue(after.custom && after.enabled)
        }

    @Test
    fun `using the presets again switches the comic grid off and keeps it saved`() =
        settingsRig(initial = ReaderSettings(comics = ComicReaderSettings(customTapGridEnabled = true, tapGrid = ReaderTapGrid.Cleared))) {
            viewModel,
            preferences,
            ->
            viewModel.onEvent(ReadingSettingsEvent.UseTapPreset)
            runCurrent()

            assertFalse(preferences.current.comics.customTapGridEnabled)
            assertEquals(ReaderTapGrid.Cleared, preferences.current.comics.tapGrid)
        }

    @Test
    fun `a novel grid edit turns the grid on and drops long taps and keeps the other cells`() =
        settingsRig(
            kind = ReadingSettingsKind.Novels,
            initial = ReaderSettings(novels = NovelReaderSettings(tapZones = TapZones.Edges)),
        ) { viewModel, preferences ->
            val preset = viewModel.row("customTapGrid") as SettingRow.TapGrid
            assertFalse(preset.custom)
            assertEquals(ReaderTapGrid.fromPreset(TapZones.Edges), preset.grid)

            viewModel.onEvent(ReadingSettingsEvent.SetTapGridCell(TapGridArea.MiddleCenter, TapGridAction.NextPage, TapGridAction.ShowMenu))
            runCurrent()

            val expected = NovelReaderSettings.gridFromPreset(TapZones.Edges).toMutableList()
            expected[TapGridArea.MiddleCenter.ordinal] = TapGridAction.NextPage
            assertEquals(expected, preferences.current.novels.customTapGrid)
            assertTrue((viewModel.row("customTapGrid") as SettingRow.TapGrid).custom)
        }

    @Test
    fun `the novel menu clears resets and returns to the presets`() =
        settingsRig(
            kind = ReadingSettingsKind.Novels,
            initial = ReaderSettings(novels = NovelReaderSettings(tapZones = TapZones.LShaped)),
        ) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.ClearTapGrid)
            runCurrent()
            assertEquals(List(9) { TapGridAction.None }, preferences.current.novels.customTapGrid)

            viewModel.onEvent(ReadingSettingsEvent.ResetTapGrid)
            runCurrent()
            assertEquals(NovelReaderSettings.gridFromPreset(TapZones.LShaped), preferences.current.novels.customTapGrid)

            viewModel.onEvent(ReadingSettingsEvent.UseTapPreset)
            runCurrent()
            assertNull(preferences.current.novels.customTapGrid)
            assertFalse((viewModel.row("customTapGrid") as SettingRow.TapGrid).custom)
        }

    @Test
    fun `picks keep their order and a second pick removes`() =
        settingsRig { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.SharePage))
            viewModel.onEvent(ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.ReaderSettings))
            runCurrent()
            assertEquals(
                listOf(ReaderFloatingButton.SharePage, ReaderFloatingButton.ReaderSettings),
                preferences.current.comics.floatingButtons,
            )
            val row = viewModel.row("floatingButtons") as SettingRow.FloatingButtons
            assertEquals(preferences.current.comics.floatingButtons, row.picks)
            assertEquals(4, row.max)

            viewModel.onEvent(ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.SharePage))
            runCurrent()
            assertEquals(listOf(ReaderFloatingButton.ReaderSettings), preferences.current.comics.floatingButtons)
        }

    @Test
    fun `a fifth pick is refused and an unpick still works at the cap`() {
        val four =
            listOf(
                ReaderFloatingButton.RotateScreen,
                ReaderFloatingButton.AutoScroll,
                ReaderFloatingButton.SharePage,
                ReaderFloatingButton.DownloadChapter,
            )
        settingsRig(initial = ReaderSettings(comics = ComicReaderSettings(floatingButtons = four))) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.JumpToPage))
            runCurrent()
            assertEquals(four, preferences.current.comics.floatingButtons)
            assertEquals(0, preferences.writes)

            viewModel.onEvent(ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.AutoScroll))
            runCurrent()
            assertEquals(3, preferences.current.comics.floatingButtons.size)
        }
    }

    @Test
    fun `Rotate Screen is not pickable where the window cannot lock`() {
        val stored = ReaderSettings(comics = ComicReaderSettings(floatingButtons = listOf(ReaderFloatingButton.RotateScreen)))
        settingsRig(device = TestDevice(rotationLockIgnored = true), initial = stored) { viewModel, preferences ->
            assertEquals(emptyList(), (viewModel.row("floatingButtons") as SettingRow.FloatingButtons).picks)
            viewModel.onEvent(ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.RotateScreen))
            runCurrent()
            assertEquals(0, preferences.writes)
        }
    }

    @Test
    fun `the novel page has no pinned buttons to toggle`() =
        settingsRig(kind = ReadingSettingsKind.Novels) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.SharePage))
            runCurrent()
            assertEquals(0, preferences.writes)
        }

    @Test
    fun `the layout and direction rows keep the last paged direction`() =
        settingsRig(kind = ReadingSettingsKind.Novels) { viewModel, preferences ->
            assertEquals("scroll", (viewModel.row("readingMode") as SettingRow.Choice).selected)
            assertNull(viewModel.row("pageDirection"))

            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "paged"))
            runCurrent()
            assertEquals(NovelReadingMode.PagedLtr, preferences.current.novels.readingMode)
            assertEquals("ltr", (viewModel.row("pageDirection") as SettingRow.Choice).selected)

            viewModel.onEvent(ReadingSettingsEvent.SetChoice("pageDirection", "rtl"))
            runCurrent()
            assertEquals(NovelReadingMode.PagedRtl, preferences.current.novels.readingMode)
            assertTrue(preferences.current.novels.lastPagedRtl)

            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "scroll"))
            runCurrent()
            assertEquals(NovelReadingMode.Scroll, preferences.current.novels.readingMode)
            assertNull(viewModel.row("pageDirection"))

            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "paged"))
            runCurrent()
            assertEquals(NovelReadingMode.PagedRtl, preferences.current.novels.readingMode)
        }

    @Test
    fun `the quick sheet and the page write the novel layout the same way`() =
        settingsRig(kind = ReadingSettingsKind.Novels, surface = SHEET) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "paged"))
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("pageDirection", "rtl"))
            runCurrent()

            assertEquals(NovelReaderSettings(readingMode = NovelReadingMode.PagedRtl, lastPagedRtl = true), preferences.current.novels)
        }

    @Test
    fun `the dark page row appears with auto dark page and offers only dark pages`() =
        settingsRig(kind = ReadingSettingsKind.Novels) { viewModel, preferences ->
            assertNull(viewModel.row("darkPage"))

            viewModel.onEvent(ReadingSettingsEvent.SetToggle("autoDarkPage", true))
            runCurrent()
            val row = viewModel.row("darkPage") as SettingRow.Choice
            assertEquals(TextBackground.simpleDarkChoices.size, row.options.size)

            viewModel.onEvent(ReadingSettingsEvent.SetChoice("darkPage", "black"))
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("darkPage", "white"))
            runCurrent()
            assertEquals(TextBackground.Black, preferences.current.novels.darkPage)
        }

    @Test
    fun `reset puts back the appearance and keeps how pages turn`() {
        val moved =
            NovelReaderSettings(
                font = NovelFont.Serif,
                fontSize = 130.0,
                lineSpacing = 1.4,
                paragraphSpacing = 20.0,
                margins = 120.0,
                justify = true,
                textBackground = TextBackground.Sepia,
                dimmerEnabled = true,
                dimmerOpacity = 60.0,
                dimmerColor = DimmerColor.Warm,
                marginsVertical = 80.0,
                firstLineIndent = true,
                autoDarkPage = true,
                darkPage = TextBackground.Black,
                readingMode = NovelReadingMode.PagedRtl,
                lastPagedRtl = true,
                tapZones = TapZones.Edges,
                invertTapZones = true,
                showReadingStatus = true,
                skipChaptersMarkedRead = true,
            )
        val initial =
            ReaderSettings(
                comics = ComicReaderSettings(fullScreen = false),
                novels = moved,
                readingModeOverrides = mapOf(SRC to ComicReadingMode.PagedRtl),
            )
        settingsRig(kind = ReadingSettingsKind.Novels, initial = initial) { viewModel, preferences ->
            val row = viewModel.row(NovelSpecGroups.RESET_ID) as SettingRow.Action
            assertTrue(row.destructive)

            viewModel.onEvent(ReadingSettingsEvent.Run(NovelSpecGroups.RESET_ID))
            runCurrent()

            assertEquals(NovelReaderSettings.RESET_KEYS, changedKeys(initial, preferences.current, "novels"))
            assertEquals(moved.resetAppearance(), preferences.current.novels)
            assertEquals(initial.comics, preferences.current.comics)
            assertEquals(initial.readingModeOverrides, preferences.current.readingModeOverrides)
        }
    }

    @Test
    fun `the reset button belongs to the novel page and the comic page ignores it`() =
        settingsRig { viewModel, preferences ->
            assertNull(viewModel.row(NovelSpecGroups.RESET_ID))
            viewModel.onEvent(ReadingSettingsEvent.Run(NovelSpecGroups.RESET_ID))
            runCurrent()
            assertEquals(0, preferences.writes)
        }

    @Test
    fun `the page of the novels puts reset last in its actions`() =
        settingsRig(kind = ReadingSettingsKind.Novels) { viewModel, _ ->
            val actions =
                viewModel.state.value.sections
                    .last()
            assertEquals("actions", actions.id)
            assertEquals(listOf("markColor", "markStyle", NovelSpecGroups.RESET_ID), actions.rows.map { it.id })
        }

    @Test
    fun `the auto page turn slider starts off and a step to one reads as off`() =
        settingsRig { viewModel, preferences ->
            assertEquals(0.0, (viewModel.row("autoPageTurnSeconds") as SettingRow.Slider).value)

            viewModel.onEvent(ReadingSettingsEvent.SetNumber("autoPageTurnSeconds", 15.0))
            runCurrent()
            assertEquals(15, preferences.current.comics.autoPageTurnSeconds)

            viewModel.onEvent(ReadingSettingsEvent.SetNumber("autoPageTurnSeconds", 1.0))
            runCurrent()
            assertEquals(0, preferences.current.comics.autoPageTurnSeconds)

            viewModel.onEvent(ReadingSettingsEvent.SetNumber("autoPageTurnSeconds", 400.0))
            runCurrent()
            assertEquals(60, preferences.current.comics.autoPageTurnSeconds)
        }

    @Test
    fun `a write for a row the device never offers is dropped and one the settings hide is not`() =
        settingsRig(device = TestDevice(rotationLockIgnored = true)) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("rotationLock", "landscape"))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("einkMode", true))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("dualPageOnFoldable", true))
            runCurrent()
            assertEquals(0, preferences.writes)

            // Pull Sensitivity is hidden while Buttons is chosen, but nothing about the device forbids it.
            assertNull(viewModel.row("pullSensitivity"))
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("pullSensitivity", "firm"))
            runCurrent()
            assertEquals(PullSensitivity.Firm, preferences.current.comics.chapterNavigation.pullSensitivity)
            assertEquals(1, preferences.writes)
        }
}
