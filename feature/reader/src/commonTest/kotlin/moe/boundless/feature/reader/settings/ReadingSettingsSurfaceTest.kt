package moe.boundless.feature.reader.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.TitleColorFilter
import moe.boundless.feature.reader.SRC
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The surface decides the sections and where the reading mode and the colour filter are written. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingSettingsSurfaceTest {
    private val titleKey = ReaderSettings.titleKey(SRC, "m1")

    @Test
    fun `the page edits the global reading mode and leaves the overrides alone`() =
        settingsRig { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "pagedRtl"))
            runCurrent()

            assertEquals(ComicReadingMode.PagedRtl, preferences.current.comics.readingMode)
            assertEquals(emptyMap(), preferences.current.readingModeOverrides)
            assertEquals(emptyMap(), preferences.current.titleReadingModeOverrides)
        }

    @Test
    fun `the sheet writes the source mode and clears the title mode and shows the mode the title reads`() {
        val initial =
            ReaderSettings(
                titleReadingModeOverrides = mapOf(titleKey to ComicReadingMode.LongStripWithGaps),
                readingModeOverrides = mapOf("other" to ComicReadingMode.PagedLtr),
            )
        settingsRig(surface = SHEET, initial = initial) { viewModel, preferences ->
            assertEquals("longStripWithGaps", (viewModel.row("readingMode") as SettingRow.Choice).selected)

            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "pagedRtl"))
            runCurrent()

            assertEquals(
                mapOf(SRC to ComicReadingMode.PagedRtl, "other" to ComicReadingMode.PagedLtr),
                preferences.current.readingModeOverrides,
            )
            assertEquals(emptyMap(), preferences.current.titleReadingModeOverrides)
            assertEquals(ComicReadingMode.LongStrip, preferences.current.comics.readingMode)
            assertEquals("pagedRtl", (viewModel.row("readingMode") as SettingRow.Choice).selected)
        }
    }

    @Test
    fun `the sheet ignores a mode that does not exist`() =
        settingsRig(surface = SHEET) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "sideways"))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("readingMode", true))
            runCurrent()

            assertEquals(0, preferences.writes)
        }

    @Test
    fun `the page filter rows edit the global colours and no title`() =
        settingsRig { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("brightness", 120.0))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("paperEffect", true))
            runCurrent()

            assertEquals(120.0, preferences.current.comics.brightness)
            assertTrue(preferences.current.comics.paperEffect)
            assertEquals(emptyMap(), preferences.current.titleColorFilters)
        }

    @Test
    fun `the sheet filter rows write the title's own filter starting from the colours it shows`() {
        val initial = ReaderSettings(comics = ComicReaderSettings(contrast = 90.0, saturation = 70.0))
        settingsRig(surface = SHEET, initial = initial) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("brightness", 120.0))
            runCurrent()

            val first = checkNotNull(preferences.current.titleColorFilters[titleKey])
            assertEquals(TitleColorFilter(brightness = 120.0, contrast = 90.0, saturation = 70.0), first)
            assertEquals(initial.comics, preferences.current.comics)

            viewModel.onEvent(ReadingSettingsEvent.SetToggle("grayscale", true))
            runCurrent()
            assertEquals(first.copy(grayscale = true), preferences.current.titleColorFilters[titleKey])
            assertEquals(initial.comics, preferences.current.comics)
            assertEquals(120.0, (viewModel.row("brightness") as SettingRow.Slider).value)
            assertEquals(true, (viewModel.row("grayscale") as SettingRow.Toggle).value)
        }
    }

    @Test
    fun `a filter row set to the value it already shows creates no title filter`() =
        settingsRig(surface = SHEET) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("brightness", 100.0))
            runCurrent()

            assertEquals(0, preferences.writes)
        }

    @Test
    fun `another title keeps the global colours`() {
        val initial =
            ReaderSettings(
                comics = ComicReaderSettings(brightness = 110.0),
                titleColorFilters = mapOf(ReaderSettings.titleKey(SRC, "m2") to TitleColorFilter(brightness = 60.0)),
            )
        settingsRig(surface = SHEET, initial = initial) { viewModel, _ ->
            assertEquals(110.0, (viewModel.row("brightness") as SettingRow.Slider).value)
        }
    }

    @Test
    fun `the sheet's reset removes only the open title's filter and shows only while it has one`() {
        val other = ReaderSettings.titleKey(SRC, "m2")
        val initial =
            ReaderSettings(
                titleColorFilters = mapOf(titleKey to TitleColorFilter(brightness = 80.0), other to TitleColorFilter(brightness = 60.0)),
            )
        settingsRig(surface = SHEET, initial = initial) { viewModel, preferences ->
            val reset = viewModel.row("resetTitleColorFilter") as SettingRow.Action
            assertTrue(reset.destructive)
            val colors =
                viewModel.state.value.sections
                    .first { it.id == "colorFilter" }
                    .rows
                    .map { it.id }
            assertEquals(
                listOf("brightness", "contrast", "saturation", "grayscale", "invert", "paperEffect", "resetTitleColorFilter"),
                colors,
            )

            viewModel.onEvent(ReadingSettingsEvent.Run("resetTitleColorFilter"))
            runCurrent()

            assertEquals(mapOf(other to TitleColorFilter(brightness = 60.0)), preferences.current.titleColorFilters)
            assertNull(viewModel.row("resetTitleColorFilter"))
        }
    }

    @Test
    fun `Clear All Title Filters shows with a count and leaves the globals and drops every filter`() {
        val initial =
            ReaderSettings(
                comics = ComicReaderSettings(brightness = 130.0, readingMode = ComicReadingMode.PagedRtl),
                readingModeOverrides = mapOf(SRC to ComicReadingMode.LongStrip),
                titleColorFilters =
                    mapOf(
                        titleKey to TitleColorFilter(brightness = 80.0),
                        ReaderSettings.titleKey(SRC, "m2") to TitleColorFilter(contrast = 60.0),
                    ),
            )
        settingsRig(initial = initial) { viewModel, preferences ->
            assertEquals(2, viewModel.state.value.titleFilterCount)
            val clear = viewModel.row("clearTitleFilters") as SettingRow.Action
            assertTrue(clear.destructive)
            val colors =
                viewModel.state.value.sections
                    .first { it.id == "colorFilter" }
                    .rows
                    .map { it.id }
            assertEquals("clearTitleFilters", colors[colors.indexOf("paperEffect") + 1])

            viewModel.onEvent(ReadingSettingsEvent.Run("clearTitleFilters"))
            runCurrent()

            assertEquals(emptyMap(), preferences.current.titleColorFilters)
            assertEquals(initial.comics, preferences.current.comics)
            assertEquals(initial.readingModeOverrides, preferences.current.readingModeOverrides)
            assertEquals(0, viewModel.state.value.titleFilterCount)
            assertNull(viewModel.row("clearTitleFilters"))
        }
    }

    @Test
    fun `no title filters means no Clear row`() =
        settingsRig { viewModel, preferences ->
            assertNull(viewModel.row("clearTitleFilters"))
            viewModel.onEvent(ReadingSettingsEvent.Run("clearTitleFilters"))
            runCurrent()
            assertEquals(0, preferences.writes)
        }

    @Test
    fun `the sheet takes the Flutter sections of the comic reader and the page takes the whole table`() {
        settingsRig(surface = SHEET, device = everythingDevice(), initial = ReaderSettings(comics = openComics())) { viewModel, _ ->
            assertEquals(
                listOf(
                    "rotation",
                    "privacy",
                    "readingMode",
                    "display",
                    "colorFilter",
                    "dualPage",
                    "pageSpacing",
                    "autoScrollSpeed",
                    "chapterNavigation",
                    "imageBackground",
                    "imageDimmer",
                ),
                viewModel.sectionIds(),
            )
            val dual =
                viewModel.state.value.sections
                    .first { it.id == "dualPage" }
                    .rows
                    .map { it.id }
            assertEquals(
                listOf("dualPageSpread", "dualPageOnFoldable", "spine", "spineWidth", "pageEdges", "separateFirstPage", "scaleType"),
                dual,
            )
            assertEquals(
                listOf("pageSpacing", "longStripSidePadding"),
                viewModel.state.value.sections
                    .first { it.id == "pageSpacing" }
                    .rows
                    .map { it.id },
            )
        }
        settingsRig(device = everythingDevice(), initial = ReaderSettings(comics = openComics())) { viewModel, _ ->
            assertEquals(ComicSpecs.sections.map { it.first }, viewModel.sectionIds())
        }
    }

    @Test
    fun `the sheet leaves spreads and page fit to the page on a phone`() =
        settingsRig(surface = SHEET, initial = ReaderSettings(comics = openComics())) { viewModel, _ ->
            assertNull(viewModel.row("scaleType"))
            assertNull(viewModel.row("separateFirstPage"))
            assertNull(viewModel.row("longStripSidePadding"))
            // Dual Page Spread is every device's row: a phone in landscape pairs too. Its foldable row is Android's.
            assertNotNull(viewModel.row("dualPageSpread"))
            assertNull(viewModel.row("dualPageOnFoldable"))
            // A spread chosen elsewhere still makes the spine rows meaningful here.
            assertNotNull(viewModel.row("spine"))
        }

    @Test
    fun `the novel sheet follows the Flutter sections and its reset stays at the foot`() {
        settingsRig(kind = ReadingSettingsKind.Novels, surface = SHEET) { viewModel, _ ->
            assertEquals(
                listOf(
                    "rotation",
                    "privacy",
                    "readingMode",
                    "font",
                    "spacing",
                    "autoScrollSpeed",
                    "textBackground",
                    "readingStatus",
                    "navigation",
                    "chapterNavigation",
                    "eink",
                    "dimmer",
                    "highlights",
                    "reset",
                ),
                viewModel.sectionIds(),
            )
        }
        val paged = ReaderSettings(novels = openPagedNovels())
        settingsRig(kind = ReadingSettingsKind.Novels, surface = SHEET, device = everythingDevice(), initial = paged) { viewModel, _ ->
            val ids = viewModel.sectionIds()
            assertFalse("autoScrollSpeed" in ids)
            assertTrue(ids.indexOf("textBackground") < ids.indexOf("darkPage"))
            assertEquals("reset", ids.last())
            assertEquals(
                listOf("readingMode", "pageDirection", "pageCurl", "dualPage", "spine", "spineWidth", "pageEdges"),
                viewModel.state.value.sections
                    .first { it.id == "readingMode" }
                    .rows
                    .map { it.id },
            )
        }
    }

    @Test
    fun `the novel page follows the design table`() =
        settingsRig(kind = ReadingSettingsKind.Novels) { viewModel, _ ->
            assertEquals(NovelSpecs.sections.map { it.first }, viewModel.sectionIds())
        }

    @Test
    fun `the novel sheet offers Chapter Navigation and writes it where the shared reader reads it`() =
        settingsRig(kind = ReadingSettingsKind.Novels, surface = SHEET) { viewModel, preferences ->
            val row = viewModel.row("chapterNavigation") as SettingRow.Choice
            assertEquals("buttons", row.selected)

            viewModel.onEvent(ReadingSettingsEvent.SetChoice("chapterNavigation", "autoAdvance"))
            runCurrent()

            assertEquals(ChapterNavigationMode.AutoAdvance, preferences.current.comics.chapterNavigation.mode)
            assertEquals(NovelReaderSettings(), preferences.current.novels)
        }

    @Test
    fun `the novel page leaves Chapter Navigation to General`() =
        settingsRig(kind = ReadingSettingsKind.Novels, splitGeneral = true) { viewModel, _ ->
            assertNull(viewModel.row("chapterNavigation"))
        }
}
