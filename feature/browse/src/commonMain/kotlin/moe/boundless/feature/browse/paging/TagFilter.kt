package moe.boundless.feature.browse.paging

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SearchTag
import moe.boundless.feature.browse.TagFilterState
import moe.boundless.feature.browse.TagStatus

/**
 * Where the genre filter of a source stands: what it offers and what the reader chose. The tags are asked for once per
 * screen. A source that declares none is remembered as having none, and a failed call is not remembered, so asking again
 * after a failure is allowed (design section 5.5).
 */
internal class TagFilter {
    /** What the screen shows. */
    var state: TagFilterState = TagFilterState()
        private set

    /** The chosen tag ids in the order they were chosen. */
    val selectedIds: List<String> get() = state.selectedIds

    /** The tag ids to leave out, in the order they were chosen. */
    val excludedIds: List<String> get() = state.excludedIds

    /** The lower case labels of the tags to leave out, for matching what a title lists. */
    fun excludedLabels(): Set<String> =
        state.available
            .filter { it.id in state.excludedIds }
            .map { it.label.lowercase() }
            .toSet()

    /** Whether a call for the tags is due: they were never asked for, or the last call failed. */
    val canAsk: Boolean get() = state.status == TagStatus.NotLoaded || state.status == TagStatus.Failed

    /** A call for the tags started. */
    fun asking() {
        state = state.copy(status = TagStatus.Loading)
    }

    /** The call ended. A tag id the source repeats keeps its first entry only. */
    fun answered(outcome: Outcome<List<SearchTag>>) {
        state =
            when (outcome) {
                is Outcome.Success -> {
                    val available = outcome.value.distinctBy { it.id }
                    state.copy(status = if (available.isEmpty()) TagStatus.Unavailable else TagStatus.Ready, available = available)
                }

                is Outcome.Failure -> {
                    state.copy(status = TagStatus.Failed)
                }
            }
    }

    /** The call was cancelled, so it is due again. */
    fun cancelled() {
        if (state.status == TagStatus.Loading) state = state.copy(status = TagStatus.NotLoaded)
    }

    /** Chooses [tagId], or unchooses it when it is chosen. A tag chosen is no longer left out. */
    fun toggle(tagId: String) {
        val chosen = selectedIds
        state =
            state.copy(
                selectedIds = if (tagId in chosen) chosen - tagId else chosen + tagId,
                excludedIds = excludedIds - tagId,
            )
    }

    /** Leaves [tagId] out, or takes it back in when it is left out. A tag left out is no longer chosen. */
    fun exclude(tagId: String) {
        val left = excludedIds
        state =
            state.copy(
                excludedIds = if (tagId in left) left - tagId else left + tagId,
                selectedIds = selectedIds - tagId,
            )
    }

    /** One tap steps a tag round: off, chosen, left out, off. */
    fun cycle(tagId: String) {
        when {
            tagId in selectedIds -> exclude(tagId)
            tagId in excludedIds -> exclude(tagId)
            else -> toggle(tagId)
        }
    }

    /** Unchooses every tag and takes every one left out back in. */
    fun clear() {
        state = state.copy(selectedIds = emptyList(), excludedIds = emptyList())
    }
}
