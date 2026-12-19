package moe.boundless.ui.app.search

import androidx.compose.runtime.Immutable
import moe.boundless.feature.search.SearchUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_rail_searching
import moe.boundless.ui.app.resources.search_rail_unavailable

/** From this width the sources that answered are a list down the side of the results. */
internal const val RAIL_FROM_DP: Int = 860

/** The width of that list. */
internal const val RAIL_WIDTH_DP: Int = 232

/** How far a source has got, for its row in the list beside the results. */
@Immutable
internal sealed interface RailStatus {
    /** The source has not answered yet. */
    data object Searching : RailStatus

    /** The source failed or timed out; [message] is safe to show. */
    data class Failed(
        val message: String,
    ) : RailStatus

    /** The source answered with [count] results. */
    data class Results(
        val count: Int,
    ) : RailStatus
}

/** One source in the list beside the results. */
@Immutable
internal data class RailRow(
    val sourceId: String,
    val name: String,
    val iconUrl: String?,
    val status: RailStatus,
)

/** The sources down the side of the results. */
internal object RailRules {
    /** Whether a window [widthDp] wide has room for the list beside the results. */
    fun fits(widthDp: Float): Boolean = widthDp >= RAIL_FROM_DP

    /**
     * The sources of the list, in the order the Sources page lists them: those with a block of results (or a "No results" line),
     * those that failed, and those still out. A source the holder hides because it found nothing is not listed.
     */
    fun rowsOf(state: SearchUiState): List<RailRow> {
        val rows = ArrayList<RailRow>(state.sections.size + state.failures.size + state.pendingSourceNames.size)
        val seen = HashSet<String>()
        for (section in state.sections) {
            if (seen.add(section.sourceId)) {
                rows += RailRow(section.sourceId, section.sourceName, section.iconUrl, RailStatus.Results(section.resultCount))
            }
        }
        for (failure in state.failures) {
            if (seen.add(failure.sourceId)) rows += RailRow(failure.sourceId, failure.sourceName, null, RailStatus.Failed(failure.message))
        }
        val waiting = state.pendingSourceNames.toHashSet()
        for (option in state.options.sources) {
            if (option.name in waiting && option.enabledForSearch && !option.skippedByType && seen.add(option.sourceId)) {
                rows += RailRow(option.sourceId, option.name, null, RailStatus.Searching)
            }
        }
        val order = HashMap<String, Int>(state.options.sources.size * 2)
        state.options.sources.forEachIndexed { index, option -> order[option.sourceId] = index }
        return rows.sortedBy { order[it.sourceId] ?: Int.MAX_VALUE }
    }

    /** The line under the name of a source in the list. */
    fun lineOf(status: RailStatus): SearchLabel =
        when (status) {
            RailStatus.Searching -> SearchLabel.Text(Res.string.search_rail_searching)
            is RailStatus.Failed -> SearchLabel.Text(Res.string.search_rail_unavailable)
            is RailStatus.Results -> LabelRules.resultCount(status.count)
        }

    /** What a tap on the row does: jump to the block of a source with results, else open the source. */
    fun jumps(status: RailStatus): Boolean = status is RailStatus.Results

    /** Whether the row answers a tap: a source still out has nothing to open yet. */
    fun enabled(status: RailStatus): Boolean = status != RailStatus.Searching
}
