package moe.boundless.feature.reader.settings

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.TapZones
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.preferences.reader.ReaderSettingsJson
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The novel table: each section's specs edit their own stored key, the rules that hide or disable a row, and the order. */
class NovelSpecsTest {
    private val everything = everythingDevice()

    // The layout and direction rows write the mode and the last paged direction together.
    private val extraKeys: Map<String, Set<String>> =
        mapOf(
            "readingMode" to linkedSetOf("readingMode", "lastPagedRtl"),
            "pageDirection" to linkedSetOf("readingMode", "lastPagedRtl"),
        )

    private fun group(section: String): List<SettingSpec<NovelReaderSettings>> = NovelSpecs.sections.first { it.first == section }.second

    private fun checkSection(section: String) {
        val checked =
            assertGroupEditsOwnKeys(
                group(section),
                // Paged shows the direction and the spine rows; Scroll shows the auto scroll speed.
                listOf(openPagedNovels(), NovelReaderSettings(autoDarkPage = true)),
                everything,
                "novels",
                { ReaderSettings(novels = it) },
                extraKeys,
            )
        assertTrue(checked > 0, section)
    }

    private fun row(
        id: String,
        settings: NovelReaderSettings = NovelReaderSettings(),
        device: ReaderDevice = everything,
    ): SettingRow? = NovelSpecs.byId.getValue(id).row(settings, device)

    @Test
    fun `a desktop is not offered the rows it cannot draw`() {
        val desktop = TestDevice(isDesktop = true)
        for (id in listOf("dimmerEnabled", "spine", "animatePageTransitions", "flashOnPageChange")) {
            assertFalse(NovelSpecs.byId.getValue(id).offered(desktop), id)
        }
    }

    @Test
    fun `the reading mode specs edit their own keys`() = checkSection("readingMode")

    @Test
    fun `the typography specs edit their own keys`() = checkSection("typography")

    @Test
    fun `the background specs edit their own keys`() = checkSection("background")

    @Test
    fun `the page specs edit their own keys`() = checkSection("page")

    @Test
    fun `the input and chapters specs edit their own keys`() = checkSection("inputAndChapters")

    @Test
    fun `the display specs edit their own keys`() = checkSection("display")

    @Test
    fun `the e-ink specs edit their own keys`() = checkSection("eink")

    @Test
    fun `the actions specs edit their own keys`() = checkSection("actions")

    @Test
    fun `every key of the novel settings that has a Flutter control has a spec`() {
        // lastPagedRtl follows the layout and direction rows, markSelectionOffered is the reader's own bookkeeping, and the
        // custom grid is edited through the grid events.
        val noRow = setOf("lastPagedRtl", "markSelectionOffered")
        val stored = storedEntries(ReaderSettingsJson.encode(ReaderSettings()), "novels").keys
        val covered = NovelSpecs.all.map { it.id }.toSet() + setOf("customTapGrid")
        assertEquals(emptySet(), stored - covered - noRow)
    }

    @Test
    fun `the page sections come in the order of the design table`() {
        val expected = listOf("readingMode", "typography", "background", "page", "inputAndChapters", "display", "eink", "actions")
        assertEquals(expected, NovelSpecs.sections.map { it.first })
    }

    @Test
    fun `the quick sections come in the order of the Flutter sheet`() {
        val expected =
            listOf(
                "readingMode",
                "font",
                "spacing",
                "autoScrollSpeed",
                "textBackground",
                "darkPage",
                "readingStatus",
                "navigation",
                "eink",
                "dimmer",
                "highlights",
                "reset",
            )
        assertEquals(expected, NovelSpecs.quickSections.map { it.first })
        val page = NovelSpecs.all.map { it.id }.toSet()
        assertTrue(page.containsAll(NovelSpecs.quickSections.flatMap { it.second }.map { it.id }))
        assertFalse("rotationLock" in NovelSpecs.quickSections.flatMap { it.second }.map { it.id })
        assertEquals(
            "resetNovelReaderSettings",
            NovelSpecs.quickSections
                .last()
                .second
                .single()
                .id,
        )
    }

    @Test
    fun `a slider holds its value to the range of its row`() {
        val size = NovelSpecs.byId.getValue("fontSize")
        assertEquals(160.0, size.apply(NovelReaderSettings(), SettingValue.Number(900.0)).fontSize)
        assertEquals(80.0, size.apply(NovelReaderSettings(), SettingValue.Number(1.0)).fontSize)
        val line = NovelSpecs.byId.getValue("lineSpacing")
        assertEquals(2.0, line.apply(NovelReaderSettings(), SettingValue.Number(9.0)).lineSpacing)
        assertEquals(0.8, line.apply(NovelReaderSettings(), SettingValue.Number(0.0)).lineSpacing)
        val flash = NovelSpecs.byId.getValue("flashDurationMs")
        assertEquals(50, flash.apply(NovelReaderSettings(), SettingValue.Number(10.0)).flashDurationMs)
        assertEquals(1000, flash.apply(NovelReaderSettings(), SettingValue.Number(5000.0)).flashDurationMs)
    }

    @Test
    fun `layout and direction keep the last paged direction as the top bar does`() {
        val layout = NovelSpecs.byId.getValue("readingMode")
        val direction = NovelSpecs.byId.getValue("pageDirection")
        var s = NovelReaderSettings()

        s = layout.apply(s, SettingValue.Option("paged"))
        assertEquals(NovelReadingMode.PagedLtr, s.readingMode)

        s = direction.apply(s, SettingValue.Option("rtl"))
        assertEquals(NovelReadingMode.PagedRtl, s.readingMode)
        assertTrue(s.lastPagedRtl)

        // Dropping to Scroll and coming back lands on the direction the reader left.
        s = layout.apply(s, SettingValue.Option("scroll"))
        assertEquals(NovelReadingMode.Scroll, s.readingMode)
        assertTrue(s.lastPagedRtl)
        s = layout.apply(s, SettingValue.Option("paged"))
        assertEquals(NovelReadingMode.PagedRtl, s.readingMode)

        s = direction.apply(s, SettingValue.Option("ltr"))
        assertEquals(NovelReadingMode.PagedLtr, s.readingMode)
        assertFalse(s.lastPagedRtl)
    }

    @Test
    fun `the direction row is there only while paged and a pick of the layout in force changes nothing`() {
        assertNull(row("pageDirection"))
        val paged = NovelReaderSettings(readingMode = NovelReadingMode.PagedRtl, lastPagedRtl = true)
        assertEquals("rtl", (row("pageDirection", paged) as SettingRow.Choice).selected)
        assertEquals("paged", (row("readingMode", paged) as SettingRow.Choice).selected)
        val layout = NovelSpecs.byId.getValue("readingMode")
        assertEquals(paged, layout.apply(paged, SettingValue.Option("paged")))
        assertEquals(paged, layout.apply(paged, SettingValue.Option("sideways")))
        val direction = NovelSpecs.byId.getValue("pageDirection")
        assertEquals(NovelReaderSettings(), direction.apply(NovelReaderSettings(), SettingValue.Option("rtl")))
    }

    @Test
    fun `the dark page is Dark or AMOLED and only while auto dark page is on`() {
        assertNull(row("darkPage"))
        val choice = row("darkPage", NovelReaderSettings(autoDarkPage = true)) as SettingRow.Choice
        assertEquals(listOf("dark", "black"), choice.options.map { it.id })
        assertEquals(
            TextBackground.simpleDarkChoices.map {
                it.name.replaceFirstChar { c ->
                    c.lowercaseChar()
                }
            },
            choice.options.map { it.id },
        )
        assertEquals("dark", choice.selected)
        val spec = NovelSpecs.byId.getValue("darkPage")
        assertEquals(TextBackground.Black, spec.apply(NovelReaderSettings(), SettingValue.Option("black")).darkPage)
        // A light page is not a dark page.
        assertEquals(NovelReaderSettings(), spec.apply(NovelReaderSettings(), SettingValue.Option("white")))
    }

    @Test
    fun `the auto scroll speed leaves paged mode and the spread rows wait for a big paged window`() {
        assertNotNull(row("autoScrollSpeed"))
        assertNull(row("autoScrollSpeed", openPagedNovels()))
        val tablet = TestDevice(isLargeWindow = true)
        assertNull(row("dualPage", NovelReaderSettings(), tablet))
        assertNotNull(row("dualPage", openPagedNovels(), tablet))
        assertNull(row("dualPage", openPagedNovels(), TestDevice()))
        assertNull(row("spine", NovelReaderSettings(), tablet))
        assertNotNull(row("spine", openPagedNovels().copy(spine = SpineStyle.Soft), tablet))
        assertNull(row("spineWidth", openPagedNovels().copy(spine = SpineStyle.Soft), tablet))
        assertNotNull(row("spineWidth", openPagedNovels(), tablet))
        assertNull(row("spine", openPagedNovels().copy(dualPage = false), tablet))
    }

    @Test
    fun `the rows a device cannot honour are not offered`() {
        assertNull(row("rotationLock", device = TestDevice(rotationLockIgnored = true)))
        assertNotNull(row("rotationLock", device = TestDevice()))
        assertNull(row("einkMode", device = TestDevice()))
        assertNull(row("volumeKeysPageTurn", device = TestDevice()))
        assertNotNull(row("volumeKeysPageTurn", device = TestDevice(supportsVolumeKeys = true)))
        assertFalse(NovelSpecs.byId.getValue("volumeKeysPageTurn").offered(TestDevice()))
    }

    @Test
    fun `the flash tuning and the dimmer go dead with their switch`() {
        fun enabled(
            id: String,
            settings: NovelReaderSettings,
            device: ReaderDevice = everything,
        ) = when (val r = row(id, settings, device)) {
            is SettingRow.Slider -> r.enabled
            is SettingRow.Choice -> r.enabled
            else -> error(id)
        }
        assertFalse(enabled("flashEveryPages", NovelReaderSettings()))
        assertTrue(enabled("flashEveryPages", NovelReaderSettings(flashOnPageChange = true)))
        assertTrue(enabled("flashColor", NovelReaderSettings(einkMode = true)))
        assertFalse(enabled("flashColor", NovelReaderSettings(einkMode = true), TestDevice()))
        assertFalse(enabled("dimmerOpacity", NovelReaderSettings()))
        assertTrue(enabled("dimmerColor", NovelReaderSettings(dimmerEnabled = true)))
    }

    @Test
    fun `the custom grid row says whether a grid replaces the preset and invert waits for a zone or a grid`() {
        val preset = row("customTapGrid") as SettingRow.TapGrid
        assertFalse(preset.custom)
        assertNotNull(preset.grid)
        val own = row("customTapGrid", NovelReaderSettings(customTapGrid = NovelReaderSettings.gridFromPreset(TapZones.Edges)))
        assertTrue((own as SettingRow.TapGrid).custom)

        fun invert(settings: NovelReaderSettings) = (row("invertTapZones", settings) as SettingRow.Toggle).enabled
        assertFalse(invert(NovelReaderSettings(tapZones = TapZones.Disabled)))
        assertTrue(
            invert(NovelReaderSettings(tapZones = TapZones.Disabled, customTapGrid = NovelReaderSettings.gridFromPreset(TapZones.Edges))),
        )
    }
}
