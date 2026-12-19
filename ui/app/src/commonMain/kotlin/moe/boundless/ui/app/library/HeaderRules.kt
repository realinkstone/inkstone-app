package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryUiState

/** The line under the Library title (design section 5.1). */
@Immutable
internal sealed interface HeaderText {
    /** Nothing narrows the list: "N titles". */
    data class Titles(
        val count: Int,
    ) : HeaderText

    /** Something narrows it: "M of N". [shownText] has a plus after M while another page exists, because only the last page knows. */
    data class Narrowed(
        val shown: Int,
        val total: Int,
        val hasMore: Boolean,
    ) : HeaderText {
        /** M, with a "+" after it while more pages exist. */
        val shownText: String get() = if (hasMore) "$shown+" else shown.toString()
    }

    /** A check runs: "Checking D of T". */
    data class Checking(
        val done: Int,
        val total: Int,
    ) : HeaderText
}

/** The header of the Library tab, from the state alone. */
internal object HeaderRules {
    /**
     * The header to show, or null while the screen has read nothing: still loading, or the first page failed with no tab known
     * (a "0 titles" above the error screen would be a lie).
     */
    fun of(state: LibraryUiState): HeaderText? {
        val update = state.update
        if (update.running && update.total > 0) return HeaderText.Checking(update.done, update.total)
        if (state.phase != LibraryPhase.Ready && state.tabs.isEmpty() && state.cards.isEmpty()) return null
        val total = state.tabs.firstOrNull { it.id == state.selectedTabId }?.titleCount ?: state.totalTitles
        return if (state.narrowing.isNarrowing) {
            HeaderText.Narrowed(state.cards.size, total, state.paging.hasMore)
        } else {
            HeaderText.Titles(total)
        }
    }
}
