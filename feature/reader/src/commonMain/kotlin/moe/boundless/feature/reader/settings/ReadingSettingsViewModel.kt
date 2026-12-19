package moe.boundless.feature.reader.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import moe.boundless.core.model.reader.TitleColorFilter
import moe.boundless.core.model.reader.storedName
import moe.boundless.core.model.reader.toggledFloatingButtons
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.updateComics
import moe.boundless.core.preferences.reader.updateNovels
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.settings.specs.NovelSpecGroups
import moe.boundless.feature.reader.settings.specs.pickedFloatingButtons

/**
 * The Reading settings page of More and the quick settings sheet of the reader, for one kind of reader. The rows come from the
 * spec tables as data; a change writes the one document the readers watch, so the open reader reflects it at once. On the
 * [ReadingSettingsSurface.QuickSheet] the sections are the Flutter sheet's, after two of its own: Rotation, and Privacy with the
 * Incognito Mode switch. The reading mode there writes the source's override and clears the title's, and the colour filter rows
 * read and write the title's own filter; on the [ReadingSettingsSurface.Page] every row edits the global settings.
 *
 * Besides the generic rows the holder runs what they cannot express: the custom tap grid, the pinned buttons, Reset Novel Reader
 * Settings and the per title colour filters. A write for a row the device never offers is dropped, whatever a stale view sends.
 *
 * Incognito Mode is not a reading setting. It is the session switch ([IncognitoSession]), written through it and never through
 * [ReaderPreferences], and it is forced on and not editable while the source has Always Incognito. The Flutter row also names a
 * safety lease ("On for this title because ..."); that state belongs to the safety slice, which will add it to [IncognitoSession]
 * and a hint variant here. Until then the hint is one of two.
 */
public class ReadingSettingsViewModel internal constructor(
    private val kind: ReadingSettingsKind,
    private val preferences: ReaderPreferences,
    private val device: ReaderDevice,
    private val incognito: IncognitoSession,
    private val sources: InstalledSourceRepository,
    /** The page of More (the default) or the quick settings sheet of a reader, which carries the title it was opened from. */
    private val surface: ReadingSettingsSurface = ReadingSettingsSurface.Page,
    /** True on a page that offers General: the rows General holds then leave the Comics and Novels pages. */
    private val splitGeneral: Boolean = false,
    /** The text replacement rules, for the count on the Novels page; null where a graph has none. */
    private val replaceRules: TextReplaceRules? = null,
) : ScreenViewModel<ReadingSettingsUiState, ReadingSettingsEvent>() {
    private val ids = IdSequence()
    private val mutableState = MutableStateFlow(ReadingSettingsUiState(kind = kind, surface = surface))
    override val state: StateFlow<ReadingSettingsUiState> = mutableState.asStateFlow()

    // Used on the main dispatcher only, with the collector below.
    private var alwaysIncognito = false

    init {
        viewModelScope.launch {
            // The upscaling flow only makes the rows built again when the measurement of the device ends.
            combine(
                preferences.settings,
                incognito.active,
                alwaysIncognitoOfSource(),
                (device.pageUpscalingFeed?.changes ?: emptyFlow()).onStart { emit(device.pageUpscaling) },
            ) { settings, session, always, _ ->
                alwaysIncognito = always
                build(settings, session, always)
            }.collect { next -> mutableState.value = next.copy(textReplace = mutableState.value.textReplace) }
        }
        if (replaceRules != null && kind == ReadingSettingsKind.Novels && surface is ReadingSettingsSurface.Page) {
            viewModelScope.launch {
                replaceRules.document
                    .map { document -> TextReplaceSummary(document.rules.size, document.rules.count { it.active }) }
                    .distinctUntilChanged()
                    .collect { summary -> mutableState.value = mutableState.value.copy(textReplace = summary) }
            }
        }
        if (kind != ReadingSettingsKind.Novels) device.checkPageUpscaling()
    }

    override fun onEvent(event: ReadingSettingsEvent) {
        viewModelScope.launch { handle(event) }
    }

    private suspend fun handle(event: ReadingSettingsEvent) {
        when (event) {
            is ReadingSettingsEvent.SetToggle -> {
                if (event.id == INCOGNITO_ID) setIncognito(event.value) else apply(event.id, SettingValue.Flag(event.value))
            }

            is ReadingSettingsEvent.SetNumber -> {
                apply(event.id, SettingValue.Number(event.value))
            }

            is ReadingSettingsEvent.SetChoice -> {
                apply(event.id, SettingValue.Option(event.option))
            }

            is ReadingSettingsEvent.ApplyNovelPreset -> {
                if (kind == ReadingSettingsKind.Novels) preferences.updateNovels { event.preset.applyTo(it) }
            }

            is ReadingSettingsEvent.Run -> {
                run(event.id)
            }

            is ReadingSettingsEvent.SetTapGridCell -> {
                setTapGridCell(event.area, event.tap, event.longTap)
            }

            ReadingSettingsEvent.UseTapPreset -> {
                useTapPreset()
            }

            ReadingSettingsEvent.ClearTapGrid -> {
                clearTapGrid()
            }

            ReadingSettingsEvent.ResetTapGrid -> {
                resetTapGrid()
            }

            is ReadingSettingsEvent.ToggleFloatingButton -> {
                toggleFloatingButton(event.button)
            }

            is ReadingSettingsEvent.MessageShown -> {
                if (mutableState.value.message?.id == event.id) mutableState.value = mutableState.value.copy(message = null)
            }
        }
    }

    // Only the sheet has the row, and a source that forces incognito cannot be switched off from here.
    private fun setIncognito(on: Boolean) {
        if (surface !is ReadingSettingsSurface.QuickSheet || alwaysIncognito) return
        incognito.set(on)
    }

    // DataStore throws when the disk refuses a write; a detached coroutine that throws ends the process.
    private suspend fun write(block: suspend () -> Unit) {
        runDetached(onFailure = { writeFailed() }, block = block)
    }

    private suspend fun apply(
        id: String,
        value: SettingValue,
    ) {
        write {
            when (kind) {
                ReadingSettingsKind.General -> {
                    applyComic(id, value)
                    applyNovel(id, value)
                }

                ReadingSettingsKind.Comics -> {
                    applyComic(id, value)
                }

                // What the shared reader reads for novels from the comic settings is held there, so a novel page or sheet writes it there.
                ReadingSettingsKind.Novels -> {
                    if (id in SharedFromComics.ids) applyComic(id, value) else applyNovel(id, value)
                }
            }
        }
    }

    private suspend fun applyComic(
        id: String,
        value: SettingValue,
    ) {
        val spec = ComicSpecs.byId[id] ?: return
        // A row the device does not offer is not written, whatever a stale view sends.
        if (!spec.offered(device)) return
        val sheet = surface as? ReadingSettingsSurface.QuickSheet
        when {
            sheet != null && id == READING_MODE_ID -> {
                val mode =
                    (value as? SettingValue.Option)?.let { pick ->
                        ComicReadingMode.entries.firstOrNull { it.storedName == pick.id }
                    }
                if (mode != null) setSourceMode(sheet, mode)
            }

            sheet != null && id in TITLE_FILTER_IDS -> {
                editTitleFilter(sheet) { seen -> spec.apply(seen, value) }
            }

            else -> {
                preferences.updateComics { spec.apply(it, value) }
            }
        }
    }

    private suspend fun applyNovel(
        id: String,
        value: SettingValue,
    ) {
        val spec = NovelSpecs.byId[id] ?: return
        if (!spec.offered(device)) return
        preferences.updateNovels { spec.apply(it, value) }
    }

    // The sheet's one tap on the mode means this source from now on, and the title's own pick no longer outranks it.
    private suspend fun setSourceMode(
        sheet: ReadingSettingsSurface.QuickSheet,
        mode: ComicReadingMode,
    ) {
        val series = sheet.series
        preferences.update {
            it.withTitleReadingModeOverride(series.sourceId, series.mangaId, null).withReadingModeOverride(series.sourceId, mode)
        }
    }

    // The title's filter starts from the one it shows now, so the first edit leaves the global colours alone.
    private suspend fun editTitleFilter(
        sheet: ReadingSettingsSurface.QuickSheet,
        edit: (ComicReaderSettings) -> ComicReaderSettings,
    ) {
        val series = sheet.series
        preferences.update { current ->
            val seen = current.comicsFor(series.sourceId, series.mangaId)
            val edited = edit(seen)
            if (edited ==
                seen
            ) {
                current
            } else {
                current.withTitleColorFilter(series.sourceId, series.mangaId, TitleColorFilter.fromSettings(edited))
            }
        }
    }

    private suspend fun run(id: String) {
        val sheet = surface as? ReadingSettingsSurface.QuickSheet
        when {
            kind == ReadingSettingsKind.Novels && id == NovelSpecGroups.RESET_ID -> {
                write { preferences.updateNovels { it.resetAppearance() } }
            }

            kind == ReadingSettingsKind.Comics && id == CLEAR_TITLE_FILTERS_ID -> {
                write { preferences.update { it.copy(titleColorFilters = emptyMap()) } }
            }

            kind == ReadingSettingsKind.Comics && id == RESET_TITLE_FILTER_ID && sheet != null -> {
                write { preferences.update { it.withTitleColorFilter(sheet.series.sourceId, sheet.series.mangaId, null) } }
            }
        }
    }

    // The first edit of a grid starts from the preset in force, so the other eight cells keep doing what they did.
    private suspend fun setTapGridCell(
        area: TapGridArea,
        tap: TapGridAction,
        longTap: TapGridAction,
    ) {
        write {
            when (kind) {
                // The tap grid has a different shape in comics and novels, so General has none.
                ReadingSettingsKind.General -> {}

                ReadingSettingsKind.Comics -> {
                    preferences.updateComics { it.copy(tapGrid = it.effectiveTapGrid.withCell(area, TapGridCell(tap, longTap))) }
                }

                // A novel grid has no long taps, and having a grid is what turns it on.
                ReadingSettingsKind.Novels -> {
                    preferences.updateNovels { s ->
                        val cells = (s.customTapGrid ?: NovelReaderSettings.gridFromPreset(s.tapZones)).toMutableList()
                        cells[area.ordinal] = tap
                        s.copy(customTapGrid = cells)
                    }
                }
            }
        }
    }

    // The comic grid stays saved with its switch off; the novel grid is dropped, as the Flutter pages do.
    private suspend fun useTapPreset() {
        write {
            when (kind) {
                // The tap grid has a different shape in comics and novels, so General has none.
                ReadingSettingsKind.General -> {}

                ReadingSettingsKind.Comics -> {
                    preferences.updateComics { it.copy(customTapGridEnabled = false) }
                }

                ReadingSettingsKind.Novels -> {
                    preferences.updateNovels { it.copy(customTapGrid = null) }
                }
            }
        }
    }

    private suspend fun clearTapGrid() {
        write {
            when (kind) {
                // The tap grid has a different shape in comics and novels, so General has none.
                ReadingSettingsKind.General -> {}

                ReadingSettingsKind.Comics -> {
                    preferences.updateComics { it.copy(tapGrid = ReaderTapGrid.Cleared) }
                }

                ReadingSettingsKind.Novels -> {
                    preferences.updateNovels { it.copy(customTapGrid = List(TapGridArea.entries.size) { TapGridAction.None }) }
                }
            }
        }
    }

    // Back to the seed of the Tap Zones preset in force (and, for a comic, of Show Actions on Long Tap).
    private suspend fun resetTapGrid() {
        write {
            when (kind) {
                // The tap grid has a different shape in comics and novels, so General has none.
                ReadingSettingsKind.General -> {}

                ReadingSettingsKind.Comics -> {
                    preferences.updateComics {
                        it.copy(tapGrid = ReaderTapGrid.fromPreset(it.tapZones, longTapMenu = it.showActionsOnLongTap))
                    }
                }

                ReadingSettingsKind.Novels -> {
                    preferences.updateNovels { it.copy(customTapGrid = NovelReaderSettings.gridFromPreset(it.tapZones)) }
                }
            }
        }
    }

    // At most four, in pick order. Rotate Screen means nothing where the window cannot lock, so it is not pickable there.
    private suspend fun toggleFloatingButton(button: ReaderFloatingButton) {
        if (kind != ReadingSettingsKind.Comics) return
        if (button == ReaderFloatingButton.RotateScreen && device.rotationLockIgnored) return
        write {
            preferences.updateComics { it.copy(floatingButtons = toggledFloatingButtons(it.pickedFloatingButtons(device), button)) }
        }
    }

    private fun writeFailed() {
        mutableState.value = mutableState.value.copy(message = UserMessage(ids.next(), WRITE_FAILED, isError = true))
    }

    // Whether the source the sheet was opened from forces incognito. The page of More has no source.
    private fun alwaysIncognitoOfSource(): Flow<Boolean> =
        when (surface) {
            ReadingSettingsSurface.Page -> {
                flowOf(false)
            }

            is ReadingSettingsSurface.QuickSheet -> {
                sources.installed
                    .map { list ->
                        list.firstOrNull { it.id == surface.series.sourceId }?.alwaysIncognito == true
                    }.distinctUntilChanged()
            }
        }

    private fun build(
        settings: ReaderSettings,
        session: Boolean,
        always: Boolean,
    ): ReadingSettingsUiState {
        val sheet = surface as? ReadingSettingsSurface.QuickSheet
        val tables =
            when (kind) {
                ReadingSettingsKind.General -> {
                    generalSections(settings)
                }

                ReadingSettingsKind.Comics -> {
                    without(comicSections(settings, sheet), sheet, settings)
                }

                ReadingSettingsKind.Novels -> {
                    without(
                        withSharedQuick(
                            rowsOf(
                                if (sheet !=
                                    null
                                ) {
                                    NovelSpecs.quickSections
                                } else {
                                    NovelSpecs.sections
                                },
                                settings.novels,
                            ),
                            sheet,
                            settings,
                        ),
                        sheet,
                        settings,
                    )
                }
            }
        val sections = if (sheet != null) quickPrologue(settings, session, always) + tables else tables
        return mutableState.value.copy(sections = sections, titleFilterCount = settings.titleColorFilters.size, isLoaded = true)
    }

    // The quick sheet of a novel offers Chapter Navigation, which the comic settings hold, after the novel's input rows, as the comic
    // sheet does. The page has it in General.
    private fun withSharedQuick(
        sections: List<SettingsSection>,
        sheet: ReadingSettingsSurface.QuickSheet?,
        settings: ReaderSettings,
    ): List<SettingsSection> {
        if (sheet == null) return sections
        val row = ComicSpecs.byId[CHAPTER_NAVIGATION_ID]?.row(settings.comics, device) ?: return sections
        val shared = SettingsSection(CHAPTER_NAVIGATION_SECTION, listOf(row))
        val after = sections.indexOfFirst { it.id == NAVIGATION_SECTION }
        return if (after < 0) sections + shared else sections.take(after + 1) + shared + sections.drop(after + 1)
    }

    // A row is universal when comics and novels both have it as the same kind of plain control. Computed from the specs, so a setting
    // added to both readers moves to General by itself; a custom editor (the tap grid) has a different shape in each and stays.
    private fun universalRows(settings: ReaderSettings): Map<String, SettingRow> =
        ComicSpecs.all
            .mapNotNull { spec ->
                val comic = spec.row(settings.comics, device) ?: return@mapNotNull null
                // Held in the comics settings and read by both readers: there is no novel counterpart to compare with.
                if (spec.id in SharedFromComics.ids) return@mapNotNull spec.id to comic
                val novel = NovelSpecs.byId[spec.id]?.row(settings.novels, device) ?: return@mapNotNull null
                if (sameControl(comic, novel)) spec.id to comic else null
            }.toMap()

    // The same plain control: a switch, a slider over the same range, or a picker over the same options. `readingMode` has the id in
    // both readers and different modes in each, so it is not one control.
    private fun sameControl(
        comic: SettingRow,
        novel: SettingRow,
    ): Boolean =
        when (comic) {
            is SettingRow.Toggle -> {
                novel is SettingRow.Toggle
            }

            is SettingRow.Slider -> {
                novel is SettingRow.Slider && comic.min == novel.min && comic.max == novel.max &&
                    comic.step == novel.step
            }

            is SettingRow.Choice -> {
                novel is SettingRow.Choice && comic.options == novel.options
            }

            else -> {
                false
            }
        }

    private fun generalSections(settings: ReaderSettings): List<SettingsSection> {
        val universal = universalRows(settings)
        return ComicSpecs.sections
            .map { (section, list) -> SettingsSection(section, list.mapNotNull { universal[it.id] }) }
            .filter { it.rows.isNotEmpty() }
    }

    // On the page, what General holds leaves the Comics and Novels pages. The quick sheet of an open reader keeps every row.
    private fun without(
        sections: List<SettingsSection>,
        sheet: ReadingSettingsSurface.QuickSheet?,
        settings: ReaderSettings,
    ): List<SettingsSection> {
        if (sheet != null || !splitGeneral) return sections
        val universal = universalRows(settings).keys
        return sections.map { it.copy(rows = it.rows.filter { row -> row.id !in universal }) }.filter { it.rows.isNotEmpty() }
    }

    // The page lists Clear All Title Filters once a title has a filter; the sheet offers Reset for the title it is open on. The sheet
    // reads the colours and the mode the title shows, which is the global settings with the title's overrides on top.
    private fun comicSections(
        settings: ReaderSettings,
        sheet: ReadingSettingsSurface.QuickSheet?,
    ): List<SettingsSection> {
        if (sheet == null) {
            val sections = rowsOf(ComicSpecs.sections, settings.comics)
            if (settings.titleColorFilters.isEmpty()) return sections
            return withRowAfter(sections, FILTER_SECTION, FILTER_ANCHOR, SettingRow.Action(CLEAR_TITLE_FILTERS_ID, destructive = true))
        }
        val series = sheet.series
        val sections = rowsOf(ComicSpecs.quickSections, settings.comicsFor(series.sourceId, series.mangaId))
        if (settings.titleColorFilter(series.sourceId, series.mangaId) == null) return sections
        return withRowAfter(sections, FILTER_SECTION, FILTER_ANCHOR, SettingRow.Action(RESET_TITLE_FILTER_ID, destructive = true))
    }

    private fun withRowAfter(
        sections: List<SettingsSection>,
        sectionId: String,
        afterId: String,
        row: SettingRow,
    ): List<SettingsSection> =
        sections.map { section ->
            if (section.id != sectionId) {
                section
            } else {
                val at = section.rows.indexOfFirst { it.id == afterId }
                val index = if (at < 0) section.rows.size else at + 1
                section.copy(rows = section.rows.take(index) + row + section.rows.drop(index))
            }
        }

    // The sheet's own first two sections, in the Flutter order: Rotation (where a lock means something), then Privacy.
    private fun quickPrologue(
        settings: ReaderSettings,
        session: Boolean,
        always: Boolean,
    ): List<SettingsSection> {
        val rotation =
            when (kind) {
                ReadingSettingsKind.General -> null
                ReadingSettingsKind.Comics -> ComicSpecs.byId[ROTATION_ID]?.row(settings.comics, device)
                ReadingSettingsKind.Novels -> NovelSpecs.byId[ROTATION_ID]?.row(settings.novels, device)
            }
        val privacy =
            SettingRow.Toggle(
                id = INCOGNITO_ID,
                value = always || session,
                enabled = !always,
                hintId = if (always) INCOGNITO_ALWAYS_HINT else null,
            )
        return listOfNotNull(
            rotation?.let { SettingsSection(ROTATION_SECTION, listOf(it)) },
            SettingsSection(PRIVACY_SECTION, listOf(privacy)),
        )
    }

    private fun <S> rowsOf(
        specs: List<SpecSection<S>>,
        settings: S,
    ): List<SettingsSection> =
        specs
            .map { (section, list) ->
                SettingsSection(section, list.mapNotNull { it.row(settings, device) })
            }.filter { it.rows.isNotEmpty() }

    /** Which comic and novel defaults a fresh page starts from, and the ids the sheet's own sections and buttons use. */
    internal companion object {
        const val WRITE_FAILED = "Couldn't save your reading settings."
        const val ROTATION_ID = "rotationLock"
        const val ROTATION_SECTION = "rotation"
        const val PRIVACY_SECTION = "privacy"
        const val INCOGNITO_ID = "incognito"

        /** The hint of the Incognito Mode row while the source forces it, in place of `incognito_summary`. */
        const val INCOGNITO_ALWAYS_HINT = "incognito_always_summary"

        /** The Clear All Title Filters button of the page. */
        const val CLEAR_TITLE_FILTERS_ID = "clearTitleFilters"

        /** The sheet's Reset button: the open title follows the global colour filter again. */
        const val RESET_TITLE_FILTER_ID = "resetTitleColorFilter"
        const val READING_MODE_ID = "readingMode"
        private const val FILTER_SECTION = "colorFilter"
        private const val FILTER_ANCHOR = "paperEffect"
        private const val CHAPTER_NAVIGATION_ID = "chapterNavigation"
        private const val CHAPTER_NAVIGATION_SECTION = "chapterNavigation"
        private const val NAVIGATION_SECTION = "navigation"

        /** The rows of the sheet that edit the title's own colour filter instead of the global colours. */
        val TITLE_FILTER_IDS: Set<String> = setOf("brightness", "contrast", "saturation", "grayscale", "invert", "paperEffect")
        val ComicDefaults: ComicReaderSettings = ComicReaderSettings()
        val NovelDefaults: NovelReaderSettings = NovelReaderSettings()
    }
}
