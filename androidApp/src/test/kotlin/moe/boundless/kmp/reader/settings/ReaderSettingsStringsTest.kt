package moe.boundless.kmp.reader.settings

import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingRow
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The strings file must hold every name a page or the quick sheet of the real holder can ask for. */
class ReaderSettingsStringsTest {
    private val xml: String = File("src/main/res/values/strings_reader_settings.xml").readText()
    private val names: List<String> = Regex("""<(?:string|plurals) name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()
    private val known: Set<String> = names.toSet()

    private fun requiredBy(state: ReadingSettingsUiState): List<String> =
        buildList {
            for (section in state.sections) {
                add(SettingsNames.section(section.id))
                for (row in section.rows) {
                    add(SettingsNames.title(row.id))
                    add(SettingsNames.hint(row))
                    if (row is SettingRow.Choice) row.options.forEach { add(SettingsNames.option(row.id, it.id)) }
                    if (row is SettingRow.Action && row.destructive) {
                        add(SettingsNames.confirmTitle(row.id))
                        add(SettingsNames.confirmMessage(row.id))
                        add(SettingsNames.confirmAction(row.id))
                    }
                }
            }
        }

    private val devices: List<ReaderDevice> =
        listOf(everythingDevice(), FixtureDevice(), FixtureDevice(rotationLockIgnored = true), FixtureDevice(isLargeWindow = true))

    private fun variants(kind: ReadingSettingsKind): List<ReaderSettings> =
        when (kind) {
            ReadingSettingsKind.General -> {
                listOf(ReaderSettings(), ReaderSettings(comics = openComics()), ReaderSettings(novels = openPagedNovels()))
            }

            ReadingSettingsKind.Comics -> {
                listOf(
                    ReaderSettings(),
                    ReaderSettings(comics = openComics()),
                    withTitleFilter(),
                    withTitleFilter(ReaderSettings(comics = openComics())),
                )
            }

            ReadingSettingsKind.Novels -> {
                listOf(ReaderSettings(), ReaderSettings(novels = openPagedNovels()))
            }
        }

    private fun everyState(): List<Triple<String, ReadingSettingsUiState, ReadingSettingsSurface>> =
        buildList {
            for (kind in ReadingSettingsKind.entries) {
                for (surface in listOf(ReadingSettingsSurface.Page, SHEET)) {
                    for (device in devices) {
                        for (settings in variants(kind)) {
                            add(Triple("$kind on ${surface::class.simpleName}", settingsState(kind, surface, device, settings), surface))
                        }
                    }
                }
            }
        }

    @Test
    fun `every title hint option and heading of every page and sheet has its string`() {
        val missing = mutableSetOf<String>()
        val ids = mutableSetOf<String>()
        for ((where, state, _) in everyState()) {
            assertTrue(state.isLoaded, "the holder did not publish a state for $where")
            requiredBy(state).filterNot { it in known }.forEach { missing += it }
            state.sections.forEach { section -> section.rows.forEach { ids += it.id } }
        }

        assertEquals(emptySet(), missing, "names the strings file lacks")
        // The walk must reach the editors, the buttons and the sheet's own rows, or it proves nothing.
        listOf(
            "tapGrid",
            "customTapGrid",
            "floatingButtons",
            "clearTitleFilters",
            "resetTitleColorFilter",
            "resetNovelReaderSettings",
            "incognito",
            "rotationLock",
            "brightness",
            "font",
        ).forEach { assertTrue(it in ids, "the walk never met $it") }
        assertTrue(ids.size > 100, "the walk met only ${ids.size} rows")
    }

    @Test
    fun `the incognito row has both its hints`() {
        assertTrue(SettingsNames.PREFIX + "incognito_summary" in known)
        assertTrue(SettingsNames.PREFIX + "incognito_always_summary" in known)
        assertTrue(SettingsNames.PREFIX + "showActionsOnLongTap_grid_summary" in known)
    }

    @Test
    fun `the first two sections of the quick sheet are rotation and privacy`() {
        // General has no quick sheet: the sheet is the one of the reader that is open.
        for (kind in ReadingSettingsKind.entries.filter { it != ReadingSettingsKind.General }) {
            val state = settingsState(kind, SHEET, FixtureDevice())
            assertEquals(listOf("rotation", "privacy"), state.sections.take(2).map { it.id }, "the sheet of $kind")
        }
    }

    @Test
    fun `the page has neither rotation nor privacy sections`() {
        for (kind in ReadingSettingsKind.entries) {
            val ids = settingsState(kind, ReadingSettingsSurface.Page, FixtureDevice()).sections.map { it.id }
            assertTrue("rotation" !in ids && "privacy" !in ids, "the page of $kind lists $ids")
        }
    }

    @Test
    fun `a device that ignores the lock leaves rotation out of the sheet`() {
        val state = settingsState(ReadingSettingsKind.Comics, SHEET, FixtureDevice(rotationLockIgnored = true))

        assertEquals("privacy", state.sections.first().id)
    }

    @Test
    fun `every row key of a state is unique`() {
        for ((where, state, _) in everyState()) {
            val keys = entriesOf(state).map { it.key }
            assertEquals(keys.size, keys.toSet().size, "a repeated key on $where")
        }
    }

    @Test
    fun `the strings file uses the prefix and has no dash punctuation`() {
        assertTrue(names.isNotEmpty())
        assertTrue(
            names.all {
                it.startsWith(SettingsNames.PREFIX)
            },
            "a name without the prefix: ${names.filterNot { it.startsWith(SettingsNames.PREFIX) }}",
        )
        assertEquals(names.size, known.size, "a repeated name: ${names.groupBy { it }.filterValues { it.size > 1 }.keys}")
        val body = xml.substringAfter("<resources>")
        assertTrue(Char(EN_DASH) !in xml && Char(EM_DASH) !in xml && "--" !in body)
    }

    @Test
    fun `every fixed name of the screens has its string`() {
        val fixed =
            TapGridArea.entries.map { it.fixedName("ui_area_") } +
                TapGridAction.entries.filter { it != TapGridAction.ShowMenu }.map { it.fixedName("ui_action_") } +
                listOf("ui_action_showMenu_comics", "ui_action_showMenu_novels")
        val missing = fixed.map { SettingsNames.PREFIX + it }.filterNot { it in known }

        assertEquals(emptyList(), missing)
    }

    @Test
    fun `the fixed strings are each distinct`() {
        val areas = TapGridArea.entries.map { SettingsStrings.of(it) }
        assertEquals(areas.size, areas.toSet().size)
        for (kind in ReadingSettingsKind.entries) {
            val actions = TapGridAction.entries.map { SettingsStrings.of(it, kind) }
            assertEquals(actions.size, actions.toSet().size, "the actions of $kind")
        }
        val kinds = ReadingSettingsKind.entries.map { SettingsStrings.of(it) }
        assertEquals(kinds.size, kinds.toSet().size)
        val captions = GridCaption.entries.map { SettingsStrings.of(it) }
        assertEquals(captions.size, captions.toSet().size)
        val formats = ValueKind.entries.mapNotNull { SettingsStrings.of(it) }
        assertEquals(formats.size, formats.toSet().size)
        assertEquals(listOf(ValueKind.Plain), ValueKind.entries.filter { SettingsStrings.of(it) == null })
    }

    @Test
    fun `the alerts of the editor exist for the items that ask`() {
        for (item in GridMenuItem.entries) {
            val asks = SettingsStrings.confirmTitle(item) != null
            assertEquals(asks, SettingsStrings.confirmAction(item) != null, "action of $item")
            for (kind in ReadingSettingsKind.entries) {
                assertEquals(asks, SettingsStrings.confirmMessage(item, kind) != null, "message of $item")
            }
        }
        assertEquals(listOf(GridMenuItem.ClearAll), GridMenuItem.entries.filter { SettingsStrings.confirmTitle(it) == null })
    }

    private fun Enum<*>.fixedName(prefix: String): String = prefix + name.replaceFirstChar { it.lowercaseChar() }

    private companion object {
        const val EN_DASH = 0x2013
        const val EM_DASH = 0x2014
    }
}
