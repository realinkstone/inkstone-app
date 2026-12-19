package moe.boundless.ui.app.search

import androidx.compose.runtime.Immutable
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchSourceOption
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_kind_all
import moe.boundless.ui.app.resources.search_kind_comics
import moe.boundless.ui.app.resources.search_kind_novels
import moe.boundless.ui.app.resources.search_scope_all
import moe.boundless.ui.app.resources.search_scope_author
import moe.boundless.ui.app.resources.search_scope_tag
import moe.boundless.ui.app.resources.search_scope_title
import moe.boundless.ui.app.resources.search_sheet_hide_empty_off
import moe.boundless.ui.app.resources.search_sheet_hide_empty_on
import moe.boundless.ui.app.resources.search_sheet_match_note
import moe.boundless.ui.app.resources.search_sheet_match_tag_note
import moe.boundless.ui.app.resources.search_sheet_save_history_off
import moe.boundless.ui.app.resources.search_sheet_save_history_on
import moe.boundless.ui.app.resources.search_sheet_skipped_by_type
import org.jetbrains.compose.resources.StringResource

/** What the options sheet draws for one source: whether its switch is on and the line under its name. */
@Immutable
internal data class SourceRow(
    val sourceId: String,
    val name: String,
    val checked: Boolean,
    /** "Skipped by Type" while the Type option leaves the source out, whatever its switch says. */
    val note: SearchLabel?,
)

/** The rows of the Search Options sheet and the events they send. */
internal object OptionsRules {
    /** The Match In choices, in the order of the sheet. */
    val scopes: List<SearchMatchScope> = SearchMatchScope.entries

    /** The Type choices, in the order of the sheet. */
    val kinds: List<SearchContentKind> = SearchContentKind.entries

    /** The event for the Match In choice [scope]. */
    fun scopePicked(scope: SearchMatchScope): SearchEvent = SearchEvent.SetMatchScope(scope)

    /** The event for the Type choice [kind]. */
    fun kindPicked(kind: SearchContentKind): SearchEvent = SearchEvent.SetContentKind(kind)

    /** The word on a Match In choice. */
    fun scopeLabel(scope: SearchMatchScope): StringResource =
        when (scope) {
            SearchMatchScope.All -> Res.string.search_scope_all
            SearchMatchScope.Title -> Res.string.search_scope_title
            SearchMatchScope.Author -> Res.string.search_scope_author
            SearchMatchScope.Tag -> Res.string.search_scope_tag
        }

    /** The word on a Type choice. */
    fun kindLabel(kind: SearchContentKind): StringResource =
        when (kind) {
            SearchContentKind.All -> Res.string.search_kind_all
            SearchContentKind.Comics -> Res.string.search_kind_comics
            SearchContentKind.Novels -> Res.string.search_kind_novels
        }

    /**
     * Whether the sheet offers Type: only while a comic and a novel have different words. In the Player both are "Series", and a
     * choice between two names for one thing is no choice.
     */
    fun offersType(
        comics: String,
        novels: String,
    ): Boolean = comics != novels

    /** The line under Match In: Tag explains its ordering, the others say what a result needs. */
    fun scopeNote(settings: SearchSettings): SearchLabel =
        SearchLabel.Text(
            if (settings.matchScope == SearchMatchScope.Tag) Res.string.search_sheet_match_tag_note else Res.string.search_sheet_match_note,
        )

    /** The line under Save Search History. */
    fun historyNote(settings: SearchSettings): SearchLabel =
        SearchLabel.Text(
            if (settings.saveHistory) Res.string.search_sheet_save_history_on else Res.string.search_sheet_save_history_off,
        )

    /** The line under Hide Sources With No Results. */
    fun hideEmptyNote(settings: SearchSettings): SearchLabel =
        SearchLabel.Text(
            if (settings.hideEmptySources) Res.string.search_sheet_hide_empty_on else Res.string.search_sheet_hide_empty_off,
        )

    /** Whether Clear Search History does anything: not when nothing is saved. */
    fun canClearHistory(savedCount: Int): Boolean = savedCount > 0

    /** The row of one source. */
    fun rowOf(option: SearchSourceOption): SourceRow =
        SourceRow(
            sourceId = option.sourceId,
            name = option.name,
            checked = option.enabledForSearch,
            note = if (option.skippedByType) SearchLabel.Text(Res.string.search_sheet_skipped_by_type) else null,
        )

    /** A source's switch was moved: on means searched, so the holder is told the opposite, that it is excluded. */
    fun sourceSwitched(
        sourceId: String,
        on: Boolean,
    ): SearchEvent = SearchEvent.SetSourceExcluded(sourceId, excluded = !on)
}
