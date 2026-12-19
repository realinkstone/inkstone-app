package moe.boundless.feature.reader.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** General holds what comics and novels both have as the same plain control, and writes it to both. */
class GeneralSettingsTest {
    private val device = everythingDevice()

    @Test
    fun `general lists only plain rows that both readers have`() =
        settingsRig(kind = ReadingSettingsKind.General, device = device) { viewModel, _ ->
            val rows =
                viewModel.state.value.sections
                    .flatMap { it.rows }

            assertTrue(rows.isNotEmpty())
            assertTrue(rows.all { it is SettingRow.Toggle || it is SettingRow.Slider || it is SettingRow.Choice })
            assertNotNull(viewModel.row("keepScreenOn"))
            assertNotNull(viewModel.row("einkMode"))
            // The tap grid editor has a different shape in each reader, so it is not here; the preset picker is the same in both.
            assertNotNull(viewModel.row("tapZones"))
            assertNull(viewModel.row("customTapGrid"))
            // The reading mode has the same id with other modes in each reader, so it is not one control.
            assertNull(viewModel.row("readingMode"))
        }

    @Test
    fun `general holds the chapter rows and the auto scroll that the novel reader obeys too`() =
        settingsRig(kind = ReadingSettingsKind.General, device = device) { viewModel, _ ->
            for (id in listOf(
                "chapterNavigation",
                "preloadNextChapter",
                "chapterOrder",
                "skipFilteredChapters",
                "skipDuplicatedChapters",
                "skipSubChapters",
            )) {
                assertNotNull(viewModel.row(id), id)
            }
            assertNotNull(viewModel.row("chapterTitleCard"))
            assertNotNull(viewModel.row("menuHideSensitivity"))
            assertNotNull(viewModel.row("autoScrollSpeed"))
            assertNotNull(viewModel.row("flashDurationMs"))
        }

    @Test
    fun `a chapter row on general reaches the comics settings the novel reader reads`() =
        settingsRig(kind = ReadingSettingsKind.General, device = device) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("chapterNavigation", "infiniteScroll"))
            testScheduler.runCurrent()

            assertTrue(preferences.current.comics.chapterNavigation.advancesByItself)
        }

    @Test
    fun `auto scroll speed and flash duration are one control for both readers`() =
        settingsRig(kind = ReadingSettingsKind.General, device = device) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("autoScrollSpeed", 150.0))
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("flashDurationMs", 60.0))
            testScheduler.runCurrent()

            assertEquals(150.0, preferences.current.comics.autoScrollSpeed)
            assertEquals(150.0, preferences.current.novels.autoScrollSpeed)
            assertEquals(60, preferences.current.comics.flashDurationMs)
            assertEquals(60, preferences.current.novels.flashDurationMs)
        }

    @Test
    fun `with the split on the comics page no longer lists the rows general holds`() =
        settingsRig(kind = ReadingSettingsKind.Comics, device = device, splitGeneral = true) { viewModel, _ ->
            for (id in listOf(
                "chapterNavigation",
                "chapterOrder",
                "chapterTitleCard",
                "menuHideSensitivity",
                "autoScrollSpeed",
                "flashDurationMs",
            )) {
                assertNull(viewModel.row(id), id)
            }
            assertNotNull(viewModel.row("readingMode"))
        }

    @Test
    fun `a change on general is written to comics and to novels`() =
        settingsRig(kind = ReadingSettingsKind.General, device = device) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("keepScreenOn", true))
            testScheduler.runCurrent()

            assertTrue(preferences.current.comics.keepScreenOn)
            assertTrue(preferences.current.novels.keepScreenOn)
        }

    @Test
    fun `with the split on the rows general holds leave the comics and novels pages`() {
        settingsRig(kind = ReadingSettingsKind.Comics, device = device, splitGeneral = true) { viewModel, _ ->
            assertNull(viewModel.row("keepScreenOn"))
            assertNotNull(viewModel.row("readingMode"))
        }
        settingsRig(kind = ReadingSettingsKind.Novels, device = device, splitGeneral = true) { viewModel, _ ->
            assertNull(viewModel.row("keepScreenOn"))
        }
    }

    @Test
    fun `without the split the pages keep every row`() {
        settingsRig(kind = ReadingSettingsKind.Comics, device = device) { viewModel, _ -> assertNotNull(viewModel.row("keepScreenOn")) }
    }

    @Test
    fun `the quick sheet of a reader keeps its rows even with the split on`() {
        settingsRig(kind = ReadingSettingsKind.Comics, device = device, surface = SHEET, splitGeneral = true) { viewModel, _ ->
            assertEquals(
                false,
                viewModel.state.value.sections
                    .isEmpty(),
            )
        }
    }
}
