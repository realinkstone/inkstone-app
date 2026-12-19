package moe.boundless.ui.app.search

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchOptionsState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_kind_comics
import moe.boundless.ui.app.resources.search_kind_novels
import moe.boundless.ui.app.resources.search_sheet_clear_history
import moe.boundless.ui.app.resources.search_sheet_done
import moe.boundless.ui.app.resources.search_sheet_hide_empty
import moe.boundless.ui.app.resources.search_sheet_history
import moe.boundless.ui.app.resources.search_sheet_match_in
import moe.boundless.ui.app.resources.search_sheet_save_history
import moe.boundless.ui.app.resources.search_sheet_sources
import moe.boundless.ui.app.resources.search_sheet_sources_none
import moe.boundless.ui.app.resources.search_sheet_sources_note
import moe.boundless.ui.app.resources.search_sheet_title
import moe.boundless.ui.app.resources.search_sheet_type
import moe.boundless.ui.app.resources.search_sheet_type_note
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/**
 * The Search Options sheet: history, Match In, Type, Hide Sources With No Results and a switch for each source. Every control sends its
 * event at once; the holder writes the preference and asks again when the change widens or narrows the search, so the results behind
 * the sheet follow what the reader does.
 */
@Composable
internal fun SearchOptionsSheet(
    options: SearchOptionsState,
    onEvent: (SearchEvent) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    val settings = options.settings
    val rows = remember(options.sources) { options.sources.map(OptionsRules::rowOf) }
    val scopeWords = OptionsRules.scopes.associateWith { stringResource(OptionsRules.scopeLabel(it)) }
    val kindWords = OptionsRules.kinds.associateWith { stringResource(OptionsRules.kindLabel(it)) }
    val offersType = OptionsRules.offersType(stringResource(Res.string.search_kind_comics), stringResource(Res.string.search_kind_novels))
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(SearchTags.SHEET),
        title = stringResource(Res.string.search_sheet_title),
        animate = animate,
        headerActions = {
            MintTextAction(
                stringResource(Res.string.search_sheet_done),
                onDismiss,
                Modifier.testTag(SearchTags.SHEET_DONE),
                tone = MintTone.Accent,
            )
        },
    ) {
        SectionLabel(stringResource(Res.string.search_sheet_history))
        MintToggleRow(
            title = stringResource(Res.string.search_sheet_save_history),
            checked = settings.saveHistory,
            onChange = { onEvent(SearchEvent.SetSaveHistory(it)) },
            modifier = Modifier.testTag(SearchTags.SHEET_SAVE_HISTORY),
            note = OptionsRules.historyNote(settings).text(),
        )
        MintActionRow(
            text = stringResource(Res.string.search_sheet_clear_history),
            onClick = { onEvent(SearchEvent.ClearRecent) },
            modifier = Modifier.testTag(SearchTags.SHEET_CLEAR_HISTORY),
            enabled = OptionsRules.canClearHistory(options.savedSearchCount),
            note = LabelRules.savedCount(options.savedSearchCount).text(),
        )
        SectionLabel(stringResource(Res.string.search_sheet_match_in))
        Note(OptionsRules.scopeNote(settings).text())
        MintChoices(
            options = OptionsRules.scopes,
            selected = settings.matchScope,
            label = { scopeWords.getValue(it) },
            onSelect = { onEvent(OptionsRules.scopePicked(it)) },
            optionModifier = { Modifier.testTag(SearchTags.scope(it)) },
        )
        if (offersType) {
            SectionLabel(stringResource(Res.string.search_sheet_type))
            Note(stringResource(Res.string.search_sheet_type_note))
            MintChoices(
                options = OptionsRules.kinds,
                selected = settings.contentKind,
                label = { kindWords.getValue(it) },
                onSelect = { onEvent(OptionsRules.kindPicked(it)) },
                optionModifier = { Modifier.testTag(SearchTags.kind(it)) },
            )
        }
        MintToggleRow(
            title = stringResource(Res.string.search_sheet_hide_empty),
            checked = settings.hideEmptySources,
            onChange = { onEvent(SearchEvent.SetHideEmptySources(it)) },
            modifier = Modifier.padding(top = 18.dp).testTag(SearchTags.SHEET_HIDE_EMPTY),
            note = OptionsRules.hideEmptyNote(settings).text(),
        )
        SectionLabel(stringResource(Res.string.search_sheet_sources))
        if (rows.isEmpty()) {
            Note(stringResource(Res.string.search_sheet_sources_none))
        } else {
            rows.forEach { row ->
                key(row.sourceId) {
                    MintToggleRow(
                        title = row.name,
                        checked = row.checked,
                        onChange = { on -> onEvent(OptionsRules.sourceSwitched(row.sourceId, on)) },
                        modifier = Modifier.testTag(SearchTags.source(row.sourceId)),
                        note = row.note?.text(),
                    )
                }
            }
            Note(stringResource(Res.string.search_sheet_sources_note))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    MonoLabel(text, Modifier.padding(top = 22.dp, bottom = 4.dp).semantics { heading() })
}

@Composable
private fun Note(text: String) {
    BasicText(
        text,
        Modifier.padding(top = 4.dp, bottom = 8.dp),
        style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 18.sp),
    )
}
