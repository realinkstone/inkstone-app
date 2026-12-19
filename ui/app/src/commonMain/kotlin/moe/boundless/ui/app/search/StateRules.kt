package moe.boundless.ui.app.search

import androidx.compose.runtime.Immutable
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchFailure
import moe.boundless.feature.search.SearchUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_empty_no_results_body
import moe.boundless.ui.app.resources.search_empty_no_results_title
import moe.boundless.ui.app.resources.search_empty_no_sources_action
import moe.boundless.ui.app.resources.search_empty_no_sources_body
import moe.boundless.ui.app.resources.search_empty_no_sources_title
import moe.boundless.ui.app.resources.search_empty_nothing_to_search_action
import moe.boundless.ui.app.resources.search_empty_nothing_to_search_body
import moe.boundless.ui.app.resources.search_empty_nothing_to_search_title
import moe.boundless.ui.app.resources.search_failed_body
import moe.boundless.ui.app.resources.search_failed_title_many
import moe.boundless.ui.app.resources.search_failed_title_one
import moe.boundless.ui.app.resources.search_invitation_title
import moe.boundless.ui.app.resources.search_retry

/** What a button under a full screen state does. The view maps it to a callback. */
internal enum class ButtonKind {
    /** Sends `OpenSources`. */
    GoToSources,

    /** Opens the options sheet, which is the view's. */
    OpenOptions,

    /** Sends `Submit` of the query that was searched. */
    Retry,
}

/** A button under a state: what it does and what it says. */
@Immutable
internal data class StateButton(
    val kind: ButtonKind,
    val label: SearchLabel,
)

/** The headline, the note and the button of one full screen state. */
@Immutable
internal data class StateSpec(
    val title: SearchLabel,
    val body: SearchLabel?,
    val button: StateButton?,
)

/** Which words and which button a [SearchEmptyReason] gets. */
internal object StateRules {
    /**
     * The state for [reason]. [names] are the sources a search asks, for the sentence that names them, and [failures] are the
     * sources that failed, for the note of a total failure.
     */
    fun of(
        reason: SearchEmptyReason,
        names: List<String>,
        failures: List<SearchFailure>,
    ): StateSpec =
        when (reason) {
            SearchEmptyReason.NoSourcesInstalled -> {
                StateSpec(
                    title = SearchLabel.Text(Res.string.search_empty_no_sources_title),
                    body = SearchLabel.Text(Res.string.search_empty_no_sources_body),
                    button = StateButton(ButtonKind.GoToSources, SearchLabel.Text(Res.string.search_empty_no_sources_action)),
                )
            }

            SearchEmptyReason.NoSourcesToSearch -> {
                StateSpec(
                    title = SearchLabel.Text(Res.string.search_empty_nothing_to_search_title),
                    body = SearchLabel.Text(Res.string.search_empty_nothing_to_search_body),
                    button = StateButton(ButtonKind.OpenOptions, SearchLabel.Text(Res.string.search_empty_nothing_to_search_action)),
                )
            }

            SearchEmptyReason.NoResults -> {
                StateSpec(
                    title = SearchLabel.Text(Res.string.search_empty_no_results_title),
                    body = SearchLabel.Text(Res.string.search_empty_no_results_body, listOf(LabelRules.sourceList(names))),
                    button = null,
                )
            }

            SearchEmptyReason.AllSourcesFailed -> {
                val title = if (failures.size > 1) Res.string.search_failed_title_many else Res.string.search_failed_title_one
                StateSpec(
                    title = SearchLabel.Text(title),
                    body = failureNote(failures),
                    button = StateButton(ButtonKind.Retry, SearchLabel.Text(Res.string.search_retry)),
                )
            }
        }

    /** The idle tab with sources to ask: an invitation and no button. */
    fun invitation(names: List<String>): StateSpec =
        StateSpec(
            title = SearchLabel.Text(Res.string.search_invitation_title),
            body = LabelRules.invitationBody(names),
            button = null,
        )

    /** What the first source said, as it said it, or a plain nudge when it said nothing. */
    private fun failureNote(failures: List<SearchFailure>): SearchLabel {
        val detail =
            failures
                .firstOrNull()
                ?.message
                ?.trim()
                .orEmpty()
        return if (detail.isEmpty()) SearchLabel.Text(Res.string.search_failed_body) else SearchLabel.Plain(detail)
    }

    /** The event a button sends, or null for the one that opens the sheet. */
    fun eventFor(
        kind: ButtonKind,
        state: SearchUiState,
    ): SearchEvent? =
        when (kind) {
            ButtonKind.GoToSources -> SearchEvent.OpenSources
            ButtonKind.OpenOptions -> null
            ButtonKind.Retry -> SearchEvent.Submit(state.searchedQuery)
        }
}
