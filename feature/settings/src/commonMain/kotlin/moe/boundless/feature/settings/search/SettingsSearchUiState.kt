package moe.boundless.feature.settings.search

import moe.boundless.core.common.NavRequest
import moe.boundless.feature.settings.SettingsDestination

/** One row of the results: what to show, and the [id] the view sends back to open it. */
public data class SearchResultRow(
    val id: Int,
    val label: LabelRuns,
    val section: String,
    val subtitle: String?,
)

/** The label of a result as runs, a class of its own so a view can compare two results cheaply. */
public data class LabelRuns(
    val runs: List<LabelRun>,
) {
    /** The label as plain text. */
    val text: String get() = runs.joinToString("") { it.text }
}

/** Everything the Search Settings page shows. */
public data class SettingsSearchUiState(
    val query: String = "",
    /** The results, best first. Empty for a blank query and for one nothing matches; [hasWords] tells which. */
    val results: List<SearchResultRow> = emptyList(),
    /** Whether the query has a word to look for. */
    val hasWords: Boolean = false,
    val navRequest: NavRequest<SettingsDestination>? = null,
)

/** What the reader can do on the Search Settings page. */
public sealed interface SettingsSearchEvent {
    /** The reader typed [text]. */
    public data class SetQuery(
        val text: String,
    ) : SettingsSearchEvent

    /** Empties the field. */
    public data object ClearQuery : SettingsSearchEvent

    /** The reader tapped the result with [id]. */
    public data class Open(
        val id: Int,
    ) : SettingsSearchEvent

    /** The view performed the request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : SettingsSearchEvent
}
