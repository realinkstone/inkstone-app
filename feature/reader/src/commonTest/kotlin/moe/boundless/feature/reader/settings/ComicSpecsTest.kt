package moe.boundless.feature.reader.settings

import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.TapZones
import moe.boundless.core.preferences.reader.ReaderSettingsJson
import moe.boundless.feature.reader.platform.PageUpscaling
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The comic table: each section's specs edit their own stored key, the rules that hide or disable a row, and the order. */
class ComicSpecsTest {
    private val everything = everythingDevice()

    // Keys a spec may move besides its own: the old chapter keys derived from the navigation, the grid a switch seeds.
    private val extraKeys: Map<String, Set<String>> =
        mapOf(
            "chapterNavigation" to linkedSetOf("chapterNavigation", "chapterTransitionMode", "longStripPullToChangeChapter"),
            "pullSensitivity" to linkedSetOf("chapterNavigation"),
            "pullHaptics" to linkedSetOf("chapterNavigation"),
            "preloadNextChapter" to linkedSetOf("chapterNavigation"),
            "skipChaptersMarkedRead" to linkedSetOf("chapterNavigation", "skipChaptersMarkedRead"),
            "customTapGridEnabled" to linkedSetOf("customTapGridEnabled", "tapGrid"),
            "cropBorders" to linkedSetOf("cropBorders", "cropBordersLongStrip"),
            "dualPageSpread" to linkedSetOf("dualPageSpread", "dualPageSpreadChosen"),
        )

    private fun group(section: String): List<SettingSpec<ComicReaderSettings>> = ComicSpecs.sections.first { it.first == section }.second

    private fun checkSection(section: String) {
        val checked =
            assertGroupEditsOwnKeys(
                group(section),
                listOf(openComics()),
                everything,
                "comics",
                { ReaderSettings(comics = it) },
                extraKeys,
            )
        assertTrue(checked > 0, section)
    }

    private fun row(
        id: String,
        settings: ComicReaderSettings = ComicReaderSettings(),
        device: ReaderDevice = everything,
    ): SettingRow? = ComicSpecs.byId.getValue(id).row(settings, device)

    @Test
    fun `the chapters specs edit their own keys`() = checkSection("chapters")

    @Test
    fun `the chapter navigation specs edit their own keys`() = checkSection("chapterNavigation")

    @Test
    fun `the display specs edit their own keys`() = checkSection("display")

    @Test
    fun `the page turning specs edit their own keys`() = checkSection("pageTurning")

    @Test
    fun `the controls specs edit their own keys`() = checkSection("controls")

    @Test
    fun `the loading and storage specs edit their own keys`() = checkSection("loadingAndStorage")

    @Test
    fun `the e-ink specs edit their own keys`() = checkSection("eink")

    @Test
    fun `the reading mode specs edit their own keys`() = checkSection("readingMode")

    @Test
    fun `the color filter specs edit their own keys`() = checkSection("colorFilter")

    @Test
    fun `the background specs edit their own keys`() = checkSection("background")

    @Test
    fun `the reading behavior specs edit their own keys`() = checkSection("readingBehavior")

    @Test
    fun `the paged specs edit their own keys`() = checkSection("paged")

    @Test
    fun `the navigation specs edit their own keys`() = checkSection("navigation")

    @Test
    fun `the actions specs edit their own keys`() = checkSection("actions")

    @Test
    fun `every key of the comic settings that has a Flutter control has a spec`() {
        // The keys with no control: the navigator list the reader writes, the grid and buttons that have editors of their own. The
        // legacy and derived keys are written from the navigation, so they have no spec of their own.
        val noRow = setOf("verticalNavigatorModes", "chapterTransitionMode", "longStripPullToChangeChapter")
        val stored = storedEntries(ReaderSettingsJson.encode(ReaderSettings()), "comics").keys
        val specIds = ComicSpecs.all.map { it.id }.toSet()
        val covered = specIds + setOf("tapGrid", "dualPageSpreadChosen", "chapterNavigation", "floatingButtons")
        assertEquals(emptySet(), stored - covered - noRow)
    }

    @Test
    fun `the page sections come in the order of the design table`() {
        val expected =
            listOf(
                "chapters",
                "chapterNavigation",
                "display",
                "pageTurning",
                "controls",
                "loadingAndStorage",
                "eink",
                "readingMode",
                "colorFilter",
                "background",
                "readingBehavior",
                "paged",
                "navigation",
                "actions",
            )
        assertEquals(expected, ComicSpecs.sections.map { it.first })
    }

    @Test
    fun `the quick sections come in the order of the Flutter sheet`() {
        val expected =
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
        assertEquals(expected, ComicSpecs.quickSections.map { it.first })
    }

    @Test
    fun `every quick spec is one of the page specs and the lock is not among them`() {
        val page = ComicSpecs.all.map { it.id }.toSet()
        val quick = ComicSpecs.quickSections.flatMap { it.second }.map { it.id }
        assertTrue(page.containsAll(quick))
        assertFalse("rotationLock" in quick)
        assertEquals(
            ComicSpecs.all.size,
            ComicSpecs.all
                .map { it.id }
                .toSet()
                .size,
        )
    }

    @Test
    fun `a slider holds its value to the range of its row`() {
        val spec = ComicSpecs.byId.getValue("brightness")
        assertEquals(150.0, spec.apply(ComicReaderSettings(), SettingValue.Number(900.0)).brightness)
        assertEquals(50.0, spec.apply(ComicReaderSettings(), SettingValue.Number(-3.0)).brightness)
        val scroll = ComicSpecs.byId.getValue("volumeKeyScrollPercent")
        assertEquals(10, scroll.apply(ComicReaderSettings(), SettingValue.Number(2.0)).volumeKeyScrollPercent)
        assertEquals(100, scroll.apply(ComicReaderSettings(), SettingValue.Number(400.0)).volumeKeyScrollPercent)
        val padding = ComicSpecs.byId.getValue("longStripSidePadding")
        assertEquals(800.0, padding.apply(ComicReaderSettings(), SettingValue.Number(5000.0)).longStripSidePadding)
    }

    @Test
    fun `crop amount waits for a crop switch`() {
        assertFalse((row("cropAmount") as SettingRow.Slider).enabled)
        assertFalse((row("autoDetectCropAmount") as SettingRow.Toggle).enabled)
        assertTrue((row("cropAmount", ComicReaderSettings(cropBorders = true)) as SettingRow.Slider).enabled)
        assertTrue((row("cropAmount", ComicReaderSettings(cropBordersLongStrip = true)) as SettingRow.Slider).enabled)
    }

    @Test
    fun `an old save that crops both turns the paged crop off without losing the strip`() {
        val old = ComicReaderSettings(cropBorders = true)
        assertNull(old.cropBordersLongStrip)
        val off = ComicSpecs.byId.getValue("cropBorders").apply(old, SettingValue.Flag(false))
        assertFalse(off.cropBorders)
        assertTrue(off.cropLongStrip)
        assertTrue((row("cropBordersLongStrip", old) as SettingRow.Toggle).value)
    }

    @Test
    fun `the flash tuning follows the flash or e-ink mode on a device that has it`() {
        fun tuning(
            settings: ComicReaderSettings,
            device: ReaderDevice,
        ) = listOf("flashEveryPages", "flashDurationMs", "flashColor").map { id ->
            when (val r = row(id, settings, device)) {
                is SettingRow.Slider -> r.enabled
                is SettingRow.Choice -> r.enabled
                else -> error(id)
            }
        }
        assertEquals(listOf(false, false, false), tuning(ComicReaderSettings(), everything))
        assertEquals(listOf(true, true, true), tuning(ComicReaderSettings(flashOnPageChange = true), TestDevice()))
        assertEquals(listOf(true, true, true), tuning(ComicReaderSettings(einkMode = true), everything))
        // A synced E-Ink Mode stays inert off Android.
        assertEquals(listOf(false, false, false), tuning(ComicReaderSettings(einkMode = true), TestDevice()))
    }

    @Test
    fun `the rows a device cannot honour are not offered`() {
        val ipad = TestDevice(rotationLockIgnored = true, isLargeWindow = true)
        assertNull(row("rotationLock", device = ipad))
        assertNotNull(row("rotationLock", device = TestDevice()))
        assertNull(row("einkMode", device = TestDevice()))
        assertNotNull(row("einkMode", device = TestDevice(supportsEink = true)))
        assertNull(row("sharperPages", device = TestDevice(tier = PerformanceTier.Light)))
        assertNotNull(row("sharperPages", device = TestDevice()))
        assertNull(row("volumeKeysPageTurn", device = TestDevice()))
        assertNull(row("volumeKeyScrollPercent", device = TestDevice()))
        // The foldable row and the mouse wheel are Android's, which is the device with volume keys here.
        for (id in listOf("smoothWheelScroll", "dualPageOnFoldable")) {
            assertNull(row(id, device = TestDevice()), id)
            assertNotNull(row(id, device = everything), id)
        }
        // Spreads and split pages are every device's.
        for (id in listOf("dualPageSpread", "splitDoublePages", "separateFirstPage")) {
            assertNotNull(row(id, device = TestDevice()), id)
        }
        // The page curl is offered where a shader can bend the page.
        assertNull(row("pageCurl", device = TestDevice()), "pageCurl")
        assertNotNull(row("pageCurl", device = TestDevice(supportsPageCurl = true)), "pageCurl")
        assertFalse(ComicSpecs.byId.getValue("sharperPages").offered(TestDevice(tier = PerformanceTier.Light)))
    }

    @Test
    fun `page upscaling is offered once the device is measured and usable only where a page keeps up with reading`() {
        assertNull(row("upscaleWebtoonPages", device = TestDevice()))
        val checking = row("upscaleWebtoonPages", device = TestDevice(pageUpscaling = PageUpscaling.Checking)) as SettingRow.Toggle
        assertFalse(checking.enabled)
        assertEquals("upscaleWebtoonPages_checking", checking.hintId)
        val ready = row("upscaleWebtoonPages", device = TestDevice(pageUpscaling = PageUpscaling.Ready)) as SettingRow.Toggle
        assertTrue(ready.enabled)
        assertNull(ready.hintId)
        assertTrue(
            ComicSpecs.byId
                .getValue("upscaleWebtoonPages")
                .apply(ComicReaderSettings(), SettingValue.Flag(true))
                .upscaleWebtoonPages,
        )
    }

    @Test
    fun `the spread spec still stores what it is given`() {
        val chosen = ComicSpecs.byId.getValue("dualPageSpread").apply(ComicReaderSettings(), SettingValue.Option("always"))
        assertEquals(DualPageSpread.Always, chosen.dualPageSpread)
    }

    @Test
    fun `the spine rows wait for a paged mode with a spread and a prominent spine`() {
        val tablet = TestDevice(isLargeWindow = true)
        assertNull(row("spine", ComicReaderSettings(), tablet))
        val paged = ComicReaderSettings(readingMode = ComicReadingMode.PagedRtl)
        assertNotNull(row("spine", paged, tablet))
        assertNull(row("spine", paged, TestDevice()))
        assertNull(row("spine", paged.copy(dualPageSpread = DualPageSpread.Off), tablet))
        assertNotNull(row("spine", paged.copy(dualPageSpread = DualPageSpread.Always), TestDevice()))
        assertNull(row("spineWidth", paged, tablet))
        assertNull(row("pageEdges", paged, tablet))
        assertNotNull(row("spineWidth", paged.copy(spine = SpineStyle.Prominent), tablet))
        assertNotNull(row("pageEdges", paged.copy(spine = SpineStyle.Prominent), tablet))
    }

    @Test
    fun `the pull rows belong to Pull and preload next leaves Infinite Scroll`() {
        fun nav(mode: ChapterNavigationMode) = ComicReaderSettings(chapterNavigation = ChapterNavigationSettings(mode = mode))
        assertNull(row("pullSensitivity", nav(ChapterNavigationMode.Buttons)))
        assertNull(row("pullHaptics", nav(ChapterNavigationMode.AutoAdvance)))
        assertNotNull(row("pullSensitivity", nav(ChapterNavigationMode.Pull)))
        assertNotNull(row("pullHaptics", nav(ChapterNavigationMode.Pull)))
        assertNotNull(row("preloadNextChapter", nav(ChapterNavigationMode.AutoAdvance)))
        assertNull(row("preloadNextChapter", nav(ChapterNavigationMode.InfiniteScroll)))
    }

    @Test
    fun `an old Manual with Pull on reads as the Pull choice`() {
        val pull = ComicReaderSettings(chapterNavigation = ChapterNavigationSettings(mode = ChapterNavigationMode.Pull))
        assertEquals("pull", (row("chapterNavigation", pull) as SettingRow.Choice).selected)
        val picked = ComicSpecs.byId.getValue("chapterNavigation").apply(pull, SettingValue.Option("buttons"))
        assertEquals(ChapterNavigationMode.Buttons, picked.chapterNavigation.mode)
    }

    @Test
    fun `the dependents of a switch stay on the page and go dead with it`() {
        fun enabled(
            id: String,
            settings: ComicReaderSettings,
        ) = when (val r = row(id, settings)) {
            is SettingRow.Toggle -> r.enabled
            is SettingRow.Slider -> r.enabled
            is SettingRow.Choice -> r.enabled
            else -> error(id)
        }
        assertFalse(enabled("infoBarShowClock", ComicReaderSettings()))
        assertFalse(enabled("infoBarLayout", ComicReaderSettings()))
        assertTrue(enabled("infoBarShowClock", ComicReaderSettings(infoBarEnabled = true)))
        assertFalse(enabled("dimmerOpacity", ComicReaderSettings()))
        assertTrue(enabled("dimmerColor", ComicReaderSettings(dimmerEnabled = true)))
        assertFalse(enabled("volumeKeyScrollPercent", ComicReaderSettings()))
        assertTrue(enabled("volumeKeyScrollPercent", ComicReaderSettings(volumeKeysPageTurn = true)))
        assertFalse(enabled("invertTapZones", ComicReaderSettings(tapZones = TapZones.Disabled)))
        assertTrue(enabled("invertTapZones", ComicReaderSettings(tapZones = TapZones.Disabled, customTapGridEnabled = true)))
    }

    @Test
    fun `switching the custom grid on seeds it from the preset in force and the hint says it replaces long taps`() {
        val spec = ComicSpecs.byId.getValue("customTapGridEnabled")
        val on = spec.apply(ComicReaderSettings(tapZones = TapZones.LShaped, showActionsOnLongTap = true), SettingValue.Flag(true))
        assertTrue(on.customTapGridEnabled)
        assertEquals(
            ReaderTapGrid.fromPreset(TapZones.LShaped, longTapMenu = true),
            on.tapGrid,
        )
        assertNull((row("showActionsOnLongTap") as SettingRow.Toggle).hintId)
        assertEquals("showActionsOnLongTap_grid_summary", (row("showActionsOnLongTap", on) as SettingRow.Toggle).hintId)
    }
}
