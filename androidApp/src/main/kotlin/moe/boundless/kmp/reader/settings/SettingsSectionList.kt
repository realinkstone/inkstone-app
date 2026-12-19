package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.reader.settings.SettingsSection
import moe.boundless.kmp.R
import moe.boundless.kmp.reader.common.ReaderStrings
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import moe.boundless.kmp.ui.panel.SectionEyebrow
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import org.koin.mp.KoinPlatform

/**
 * The sections and rows of a Reading settings holder, for the page of More and for the quick settings sheet of the reader
 * (`state.surface` tells them apart: the sheet takes the shorter titles). It draws what the holder lists and sends what the reader
 * does, and decides nothing else: every id, option and hint comes from the holder, and the text from `reader_settings_` resources.
 * A row that needs a sheet, an alert or an editor asks for it by id; the one open is kept here, outside the lazy list, so
 * scrolling its row away does not close it.
 */
@Composable
internal fun SettingsSectionList(
    state: ReadingSettingsUiState,
    onEvent: (ReadingSettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
    replace: ReplaceExtras? = null,
) {
    val sections = remember(state.sections) { state.sections.filter { it.rows.isNotEmpty() } }
    val onSheet = state.surface is ReadingSettingsSurface.QuickSheet
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val onOpen: (String) -> Unit = remember { { id -> openId = id } }
    val onClose: () -> Unit = remember { { openId = null } }
    val novels = state.kind == ReadingSettingsKind.Novels && sections.isNotEmpty()
    val dark = isSystemInDarkTheme()
    // Which page the sample draws while Auto Dark Page is on, or null to follow the system. Looking at the other page saves nothing.
    var previewDark by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val showsDark = previewDark ?: dark
    val device = remember { KoinPlatform.getKoin().get<ReaderDevice>() }
    val largeWindow = device.isLargeWindow
    val preview = remember(state.sections, showsDark, largeWindow) { NovelPreviewStyle.of(state, showsDark, largeWindow) }
    // Choosing a page shows that page: the Page row turns the sample light, the Dark page row dark.
    val seenPages = remember { arrayOf<TextBackground?>(null, null) }
    LaunchedEffect(preview.lightPage) {
        if (seenPages[0] != null && seenPages[0] != preview.lightPage) previewDark = false
        seenPages[0] = preview.lightPage
    }
    LaunchedEffect(preview.darkPage) {
        if (seenPages[1] != null && seenPages[1] != preview.darkPage) previewDark = true
        seenPages[1] = preview.darkPage
    }
    Column(modifier = modifier.fillMaxWidth()) {
        // The sample page stays above the rows, so a slider is judged against the page it changes.
        if (novels) {
            NovelPreviewCard(
                style = preview,
                modifier = Modifier.padding(horizontal = Dimens.screenGutter, vertical = Dimens.spaceS),
                chooseDark = { previewDark = it },
            )
        }
        SettingsLazyList(
            state = state,
            sections = sections,
            onSheet = onSheet,
            novels = novels,
            preview = preview,
            onEvent = onEvent,
            onOpen = onOpen,
            replace = replace,
            modifier = Modifier.weight(1f),
        )
    }
    OpenRow(openId = openId, state = state, onSheet = onSheet, onEvent = onEvent, onClose = onClose)
}

@Composable
private fun SettingsLazyList(
    state: ReadingSettingsUiState,
    sections: List<SettingsSection>,
    onSheet: Boolean,
    novels: Boolean,
    preview: NovelPreviewStyle,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onOpen: (String) -> Unit,
    replace: ReplaceExtras?,
    modifier: Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth().tag(ReaderSettingsTags.LIST),
        contentPadding =
            PaddingValues(
                start = Dimens.screenGutter,
                end = Dimens.screenGutter,
                top = Dimens.spaceS,
                bottom = Dimens.spaceXl,
            ),
        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
    ) {
        if (novels) item(key = "presets", contentType = "presets") { NovelPresetStrip(style = preview, onEvent = onEvent) }
        for (section in sections) {
            // The text replacement rules sit before the section that ends the page: Reset on the sheet, Highlights and Reset on the page.
            if (novels && replace != null && section.id == (if (onSheet) RESET_SECTION else ACTIONS_SECTION) &&
                (!onSheet || replace.sheet?.available == true)
            ) {
                item(key = "textReplace", contentType = "textReplace") {
                    TextReplaceSettingsSection(extras = replace, summary = state.textReplace)
                }
            }
            item(key = "section:${section.id}", contentType = SECTION_CONTENT_TYPE) {
                SectionBlock(
                    section = section,
                    onSheet = onSheet,
                    filterCount = state.titleFilterCount,
                    previewPage = preview.page,
                    onEvent = onEvent,
                    onOpen = onOpen,
                )
            }
        }
    }
}

private const val RESET_SECTION = "reset"
private const val ACTIONS_SECTION = "actions"

/** The content type of a section's item: its eyebrow and the group of its rows. */
private const val SECTION_CONTENT_TYPE: String = "section"

/** One section: the caps eyebrow over a group of its rows. */
@Composable
private fun SectionBlock(
    section: SettingsSection,
    onSheet: Boolean,
    filterCount: Int,
    previewPage: TextBackground,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onOpen: (String) -> Unit,
) {
    val text = rememberSettingText(SettingsNames.section(section.id)) ?: section.id
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionEyebrow(label = text, modifier = Modifier.tag(ReaderSettingsTags.header(section.id)))
        SettingsGroup {
            section.rows.forEachIndexed { index, row ->
                key(row.id) {
                    SettingItem(
                        row = row,
                        isLast = index == section.rows.lastIndex,
                        onSheet = onSheet,
                        filterCount = filterCount,
                        previewPage = previewPage,
                        onEvent = onEvent,
                        onOpen = onOpen,
                    )
                }
            }
        }
    }
}

/** The row for [row], by its kind. The four plain kinds draw themselves; the two editors are rows that open one. */
@Composable
private fun SettingItem(
    row: SettingRow,
    isLast: Boolean,
    onSheet: Boolean,
    filterCount: Int,
    previewPage: TextBackground,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onOpen: (String) -> Unit,
) {
    val title = rowTitle(row.id, onSheet)
    val summary = rowSummary(row)
    val rowTag = Modifier.tag(ReaderSettingsTags.row(row.id))
    when (row) {
        is SettingRow.Toggle -> {
            ToggleSettingRow(
                title = title,
                summary = summary,
                checked = row.value,
                enabled = row.enabled,
                onCheckedChange = { onEvent(ReadingSettingsEvent.SetToggle(row.id, it)) },
                isLast = isLast,
                modifier = rowTag,
            )
        }

        is SettingRow.Slider -> {
            SliderItem(row = row, title = title, summary = summary, isLast = isLast, onEvent = onEvent, modifier = rowTag)
        }

        is SettingRow.Choice -> {
            when (row.id) {
                FONT_ROW -> {
                    FontGalleryRow(
                        row = row,
                        title = title,
                        summary = summary,
                        page = previewPage,
                        onEvent = onEvent,
                        isLast = isLast,
                        modifier = rowTag,
                    )
                }

                in PAGE_ROWS -> {
                    PageSwatchRow(row = row, title = title, summary = summary, onEvent = onEvent, isLast = isLast, modifier = rowTag)
                }

                else -> {
                    ChoiceItem(
                        row = row,
                        title = title,
                        summary = summary,
                        isLast = isLast,
                        onEvent = onEvent,
                        onOpen = onOpen,
                        modifier = rowTag,
                    )
                }
            }
        }

        is SettingRow.Action -> {
            val hint =
                if (row.id == CLEAR_TITLE_FILTERS && filterCount > 0) {
                    pluralStringResource(R.plurals.reader_settings_clearTitleFilters_count, filterCount, filterCount)
                } else {
                    summary
                }
            ButtonSettingRow(
                title = title,
                summary = hint,
                destructive = row.destructive,
                enabled = row.enabled,
                onClick = { if (row.destructive) onOpen(row.id) else onEvent(ReadingSettingsEvent.Run(row.id)) },
                isLast = isLast,
                modifier = rowTag,
            )
        }

        is SettingRow.TapGrid -> {
            EditorSettingRow(
                title = title,
                summary = summary,
                enabled = row.enabled,
                onClick = { onOpen(row.id) },
                isLast = isLast,
                modifier = rowTag,
            )
        }

        is SettingRow.FloatingButtons -> {
            EditorSettingRow(
                title = title,
                summary = floatingSummary(row),
                enabled = row.enabled,
                onClick = { onOpen(row.id) },
                isLast = isLast,
                modifier = rowTag,
            )
        }
    }
}

/** The novel rows that are strips of cards and swatches, not menus: the face and the two pages. */
private const val FONT_ROW: String = "font"
private val PAGE_ROWS: Set<String> = setOf("textBackground", "darkPage")

/** The id of the button that drops every title's own filter; its hint counts the titles. */
private const val CLEAR_TITLE_FILTERS: String = "clearTitleFilters"

/** The names of the picked floating buttons in pick order, or the hint of the row when none is. */
@Composable
private fun floatingSummary(row: SettingRow.FloatingButtons): String {
    val hint = rowSummary(row)
    if (row.picks.isEmpty()) return hint
    // map is inline, so the lookups stay in the composition; joinToString's transform is not.
    return row.picks.map { stringResource(ReaderStrings.of(it)) }.joinToString(separator = ", ")
}

@Composable
private fun SliderItem(
    row: SettingRow.Slider,
    title: String,
    summary: String,
    isLast: Boolean,
    onEvent: (ReadingSettingsEvent) -> Unit,
    modifier: Modifier,
) {
    val top = SliderRules.gridMax(row.min, row.max, row.step)
    // While the thumb is held the value is the reader's, snapped; the holder's value is read again once it is let go.
    var dragged by remember(row.id) { mutableStateOf<Double?>(null) }
    val shown = dragged ?: row.value.coerceIn(row.min, top)
    val label = SliderRules.label(row.id, shown)
    val format = SettingsStrings.of(label.kind)
    val valueText = if (format == null) label.number else stringResource(format, label.number)
    SliderSettingRow(
        title = title,
        summary = summary,
        valueText = valueText,
        value = shown.toFloat(),
        min = row.min.toFloat(),
        max = top.toFloat(),
        steps = SliderRules.steps(row.min, top, row.step),
        enabled = row.enabled,
        onValueChange = { dragged = SliderRules.snap(it.toDouble(), row.min, row.max, row.step) },
        onValueChangeFinished = {
            dragged?.let { onEvent(ReadingSettingsEvent.SetNumber(row.id, it)) }
            dragged = null
        },
        isLast = isLast,
        modifier = modifier,
    )
}

@Composable
private fun ChoiceItem(
    row: SettingRow.Choice,
    title: String,
    summary: String,
    isLast: Boolean,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier,
) {
    val style = PickerRules.style(row.options.size)
    var expanded by remember(row.id) { mutableStateOf(false) }
    ChoiceSettingRow(
        title = title,
        summary = summary,
        selected = optionName(row.id, row.selected),
        enabled = row.enabled,
        onClick = { if (style == PickerStyle.Menu) expanded = true else onOpen(row.id) },
        isLast = isLast,
        modifier = modifier,
    ) {
        if (style == PickerStyle.Menu) {
            PanelDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                for (option in row.options) {
                    ChoiceMenuItem(
                        text = optionName(row.id, option.id),
                        chosen = option.id == row.selected,
                        onClick = {
                            expanded = false
                            onEvent(ReadingSettingsEvent.SetChoice(row.id, option.id))
                        },
                        modifier = Modifier.tag(ReaderSettingsTags.option(row.id, option.id)),
                    )
                }
            }
        }
    }
}

/** The sheet, alert or editor of the row whose id is [openId]; nothing while none is open, and it closes if the row is gone. */
@Composable
private fun OpenRow(
    openId: String?,
    state: ReadingSettingsUiState,
    onSheet: Boolean,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onClose: () -> Unit,
) {
    if (openId == null) return
    val row = state.sections.firstNotNullOfOrNull { section -> section.rows.firstOrNull { it.id == openId } }
    when (row) {
        is SettingRow.Choice -> ChoiceSheet(row = row, onSheet = onSheet, onEvent = onEvent, onDismiss = onClose)
        is SettingRow.Action -> ConfirmAlert(row = row, onEvent = onEvent, onDismiss = onClose)
        is SettingRow.TapGrid -> TapGridEditor(row = row, kind = state.kind, onEvent = onEvent, onClose = onClose)
        is SettingRow.FloatingButtons -> FloatingButtonsSheet(row = row, onEvent = onEvent, onDismiss = onClose)
        else -> LaunchedEffect(openId) { onClose() }
    }
}
