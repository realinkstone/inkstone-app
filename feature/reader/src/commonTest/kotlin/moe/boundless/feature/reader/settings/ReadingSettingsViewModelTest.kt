package moe.boundless.feature.reader.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeReaderPreferences
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The settings pages as data: rows reflect the fields, events change exactly their field, a platform drops what it cannot do. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingSettingsViewModelTest {
    private fun rig(
        kind: ReadingSettingsKind = ReadingSettingsKind.Comics,
        device: ReaderDevice = TestDevice(),
        surface: ReadingSettingsSurface = ReadingSettingsSurface.Page,
        incognito: FakeIncognitoSession = FakeIncognitoSession(),
        sources: FakeInstalledSourceRepository = FakeInstalledSourceRepository(listOf(testInstalled(SRC))),
        block: suspend TestScope.(ReadingSettingsViewModel, FakeReaderPreferences) -> Unit,
    ) = settingsRig(kind, device, surface, incognito, sources, block = block)

    private val sheet = SHEET

    @Test
    fun `the page lists its sections with a row per setting`() =
        rig { viewModel, _ ->
            val state = viewModel.state.value

            assertTrue(state.isLoaded)
            assertEquals(ComicSpecs.sections.map { it.first }, state.sections.map { it.id })
            val mode = viewModel.row("readingMode") as SettingRow.Choice
            assertEquals("longStrip", mode.selected)
            assertEquals(ComicReadingMode.entries.map { it.name.replaceFirstChar { c -> c.lowercaseChar() } }, mode.options.map { it.id })
        }

    @Test
    fun `a choice a toggle and a slider change exactly their own field`() =
        rig { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "pagedRtl"))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("keepScreenOn", true))
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("pageSpacing", 12.0))
            testScheduler.runCurrent()

            val expected = ComicReaderSettings(readingMode = ComicReadingMode.PagedRtl, keepScreenOn = true, pageSpacing = 12.0)
            assertEquals(expected, preferences.current.comics)
            assertEquals(NovelReaderSettings(), preferences.current.novels)
        }

    @Test
    fun `the volume key rows are offered only where the device can take the keys`() {
        rig(device = TestDevice(supportsVolumeKeys = false)) { viewModel, _ ->
            assertNull(viewModel.row("volumeKeysPageTurn"))
            assertNull(viewModel.row("volumeKeyScrollPercent"))
        }
        rig(device = TestDevice(supportsVolumeKeys = true)) { viewModel, _ ->
            assertEquals(false, (viewModel.row("volumeKeysPageTurn") as SettingRow.Toggle).value)
            assertEquals(90.0, (viewModel.row("volumeKeyScrollPercent") as SettingRow.Slider).value)
        }
    }

    @Test
    fun `show content in cutout is offered only where pages can be kept out of the cutout`() {
        rig(device = TestDevice(supportsCutoutChoice = false)) { viewModel, _ ->
            assertNull(viewModel.row("showContentInCutout"))
        }
        rig(device = TestDevice(supportsCutoutChoice = true)) { viewModel, _ ->
            assertEquals(true, (viewModel.row("showContentInCutout") as SettingRow.Toggle).value)
        }
    }

    @Test
    fun `the novel page offers its volume key switch on the same terms`() {
        rig(kind = ReadingSettingsKind.Novels, device = TestDevice(supportsVolumeKeys = false)) { viewModel, _ ->
            assertNull(viewModel.row("volumeKeysPageTurn"))
        }
        rig(kind = ReadingSettingsKind.Novels, device = TestDevice(supportsVolumeKeys = true)) { viewModel, preferences ->
            assertEquals(false, (viewModel.row("volumeKeysPageTurn") as SettingRow.Toggle).value)

            viewModel.onEvent(ReadingSettingsEvent.SetToggle("volumeKeysPageTurn", true))
            testScheduler.runCurrent()

            assertTrue(preferences.current.novels.volumeKeysPageTurn)
            assertEquals(ComicReaderSettings(), preferences.current.comics)
        }
    }

    @Test
    fun `the volume key switch and distance change exactly their own field`() =
        rig(device = TestDevice(supportsVolumeKeys = true)) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("volumeKeysPageTurn", true))
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("volumeKeyScrollPercent", 55.0))
            testScheduler.runCurrent()
            assertEquals(ComicReaderSettings(volumeKeysPageTurn = true, volumeKeyScrollPercent = 55), preferences.current.comics)

            viewModel.onEvent(ReadingSettingsEvent.SetNumber("volumeKeyScrollPercent", 3.0))
            testScheduler.runCurrent()
            assertEquals(10, preferences.current.comics.volumeKeyScrollPercent)
        }

    @Test
    fun `a write for a row the device does not offer is ignored`() =
        rig(device = TestDevice(supportsVolumeKeys = false)) { viewModel, preferences ->
            assertNull(viewModel.row("volumeKeysPageTurn"))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("volumeKeysPageTurn", true))
            testScheduler.runCurrent()

            assertEquals(0, preferences.writes)
            assertEquals(false, preferences.current.comics.volumeKeysPageTurn)
        }

    @Test
    fun `the rows follow a change made elsewhere`() =
        rig { viewModel, preferences ->
            preferences.update { it.copy(comics = it.comics.copy(fullScreen = false)) }
            testScheduler.runCurrent()

            assertEquals(false, (viewModel.row("fullScreen") as SettingRow.Toggle).value)
        }

    @Test
    fun `a slider value is held to the range of its row`() =
        rig { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("brightness", 900.0))
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("pageSpacing", -5.0))
            testScheduler.runCurrent()

            assertEquals(150.0, preferences.current.comics.brightness)
            assertEquals(0.0, preferences.current.comics.pageSpacing)
        }

    @Test
    fun `an unknown id and a value of the wrong kind change nothing`() =
        rig { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("nonsense", true))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("readingMode", true))
            viewModel.onEvent(ReadingSettingsEvent.SetChoice("readingMode", "sideways"))
            testScheduler.runCurrent()

            assertEquals(0, preferences.writes)
        }

    @Test
    fun `a refused write shows a message and the page keeps working`() =
        rig { viewModel, preferences ->
            preferences.failWith = IllegalStateException("disk full")
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("keepScreenOn", true))
            testScheduler.runCurrent()

            val message = checkNotNull(viewModel.state.value.message)
            assertEquals(ReadingSettingsViewModel.WRITE_FAILED, message.text)
            assertTrue(message.isError)

            preferences.failWith = null
            viewModel.onEvent(ReadingSettingsEvent.MessageShown(message.id))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("keepScreenOn", true))
            testScheduler.runCurrent()

            assertNull(viewModel.state.value.message)
            assertTrue(preferences.current.comics.keepScreenOn)
        }

    @Test
    fun `the page is the default surface and the sheet carries its title`() {
        rig { viewModel, _ ->
            assertEquals(ReadingSettingsSurface.Page, viewModel.state.value.surface)
        }
        val sheet = ReadingSettingsSurface.QuickSheet(SeriesRef("src", "m1"))
        rig(surface = sheet) { viewModel, _ ->
            assertEquals(sheet, viewModel.state.value.surface)
        }
    }

    @Test
    fun `a window that cannot lock rotation has no rotation row`() =
        rig(device = TestDevice(rotationLockIgnored = true)) { viewModel, _ ->
            assertNull(viewModel.row("rotationLock"))
            assertNotNull(viewModel.row("fullScreen"))
        }

    @Test
    fun `the novel page edits the novel settings`() =
        rig(kind = ReadingSettingsKind.Novels) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetNumber("fontSize", 130.0))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("justify", true))
            testScheduler.runCurrent()

            assertEquals(NovelReaderSettings(fontSize = 130.0, justify = true), preferences.current.novels)
            assertEquals(ComicReaderSettings(), preferences.current.comics)
        }

    @Test
    fun `every spec of both tables answers a row for the settings it edits`() {
        // A device that can do everything and settings that hide nothing; the rows a device hides have their own tests.
        val device = everythingDevice()
        // Specs whose engine is not built are not offered, so they answer no row.
        for (spec in ComicSpecs.all.filter { it.offered(device) }) assertNotNull(spec.row(openComics(), device), spec.id)
        for (spec in NovelSpecs.all.filter { it.offered(device) }) {
            assertTrue(spec.row(openPagedNovels(), device) != null || spec.row(NovelReaderSettings(), device) != null, spec.id)
        }
        assertEquals(
            ComicSpecs.all.size,
            ComicSpecs.all
                .map { it.id }
                .toSet()
                .size,
        )
    }

    @Test
    fun `the quick sheet opens with rotation and then privacy before the tables`() =
        rig(surface = sheet) { viewModel, _ ->
            val ids =
                viewModel.state.value.sections
                    .map { it.id }

            assertEquals(listOf("rotation", "privacy") + PHONE_QUICK_COMIC, ids)
            assertEquals(
                listOf("rotationLock"),
                viewModel.state.value.sections[0]
                    .rows
                    .map { it.id },
            )
            assertEquals(
                listOf("incognito"),
                viewModel.state.value.sections[1]
                    .rows
                    .map { it.id },
            )
        }

    @Test
    fun `the lock is in the rotation section only and not again among the display rows`() =
        rig(surface = sheet) { viewModel, _ ->
            val locks =
                viewModel.state.value.sections
                    .flatMap { it.rows }
                    .filter { it.id == "rotationLock" }

            assertEquals(1, locks.size)
            assertTrue(
                viewModel.state.value.sections
                    .first { it.id == "display" }
                    .rows
                    .none { it.id == "rotationLock" },
            )
        }

    @Test
    fun `the page of more has no rotation section and no privacy section`() =
        rig { viewModel, _ ->
            val ids =
                viewModel.state.value.sections
                    .map { it.id }

            assertEquals(ComicSpecs.sections.map { it.first }, ids)
            assertNull(viewModel.row("incognito"))
            assertNotNull(viewModel.row("rotationLock"))
        }

    @Test
    fun `a window that cannot lock rotation keeps privacy first on the sheet`() =
        rig(device = TestDevice(rotationLockIgnored = true), surface = sheet) { viewModel, _ ->
            assertEquals(
                listOf("privacy") + PHONE_QUICK_COMIC,
                viewModel.state.value.sections
                    .map { it.id },
            )
        }

    @Test
    fun `the incognito row is off and editable and uses the session hint at first`() =
        rig(surface = sheet) { viewModel, _ ->
            val row = viewModel.row("incognito") as SettingRow.Toggle

            assertFalse(row.value)
            assertTrue(row.enabled)
            assertNull(row.hintId)
        }

    @Test
    fun `switching incognito on writes the session and not the reading settings`() {
        val session = FakeIncognitoSession()
        rig(surface = sheet, incognito = session) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("incognito", true))
            testScheduler.runCurrent()

            assertTrue(session.active.value)
            assertEquals(0, preferences.writes)
            assertEquals(true, (viewModel.row("incognito") as SettingRow.Toggle).value)

            viewModel.onEvent(ReadingSettingsEvent.SetToggle("incognito", false))
            testScheduler.runCurrent()

            assertFalse(session.active.value)
            assertEquals(false, (viewModel.row("incognito") as SettingRow.Toggle).value)
        }
    }

    @Test
    fun `the row follows the session switch when the banner or another screen flips it`() {
        val session = FakeIncognitoSession()
        rig(surface = sheet, incognito = session) { viewModel, _ ->
            session.set(true)
            testScheduler.runCurrent()

            assertEquals(true, (viewModel.row("incognito") as SettingRow.Toggle).value)
        }
    }

    @Test
    fun `a source that is always incognito shows the row on and locked with its own hint`() {
        val sources = FakeInstalledSourceRepository(listOf(testInstalled(SRC).copy(alwaysIncognito = true)))
        val session = FakeIncognitoSession()
        rig(surface = sheet, incognito = session, sources = sources) { viewModel, preferences ->
            val row = viewModel.row("incognito") as SettingRow.Toggle

            assertTrue(row.value)
            assertFalse(row.enabled)
            assertEquals("incognito_always_summary", row.hintId)

            viewModel.onEvent(ReadingSettingsEvent.SetToggle("incognito", false))
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("incognito", true))
            testScheduler.runCurrent()

            assertFalse(session.active.value)
            assertEquals(0, preferences.writes)
        }
    }

    @Test
    fun `the row notices the source being made always incognito while the sheet is open`() {
        val sources = FakeInstalledSourceRepository(listOf(testInstalled(SRC), testInstalled("other")))
        rig(surface = sheet, sources = sources) { viewModel, _ ->
            assertFalse((viewModel.row("incognito") as SettingRow.Toggle).value)

            sources.setAlwaysIncognito("other", true)
            testScheduler.runCurrent()
            assertFalse((viewModel.row("incognito") as SettingRow.Toggle).value)

            sources.setAlwaysIncognito(SRC, true)
            testScheduler.runCurrent()
            val row = viewModel.row("incognito") as SettingRow.Toggle
            assertTrue(row.value && !row.enabled)
        }
    }

    @Test
    fun `the page of more ignores the incognito id and leaves the session alone`() {
        val session = FakeIncognitoSession()
        rig(incognito = session) { viewModel, preferences ->
            viewModel.onEvent(ReadingSettingsEvent.SetToggle("incognito", true))
            testScheduler.runCurrent()

            assertFalse(session.active.value)
            assertEquals(0, preferences.writes)
        }
    }

    @Test
    fun `the novel sheet has the same two sections first and keeps its own rows after them`() {
        rig(kind = ReadingSettingsKind.Novels, surface = sheet) { viewModel, _ ->
            val ids =
                viewModel.state.value.sections
                    .map { it.id }

            assertTrue(ids.indexOf("privacy") in 0 until ids.indexOf("readingMode"))
            assertTrue("rotation" !in ids || ids.indexOf("rotation") < ids.indexOf("privacy"))
            assertNotNull(viewModel.row("incognito"))
        }
    }

    private companion object {
        // The quick sheet's comic sections on a phone: Dual Page Spread and its spine rows are every device's, the first page and the
        // page fit are a large window's.
        val PHONE_QUICK_COMIC =
            listOf(
                "readingMode",
                "display",
                "colorFilter",
                "dualPage",
                "pageSpacing",
                "autoScrollSpeed",
                "chapterNavigation",
                "imageBackground",
                "imageDimmer",
            )
    }
}
