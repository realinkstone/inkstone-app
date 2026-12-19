package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryPaging
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.feature.library.LibraryUiState

/** What fills the area under the rail and the chips. */
@Immutable
internal sealed interface LibraryBody {
    /** The list is on its way: a progress indicator, never a blank. */
    data object Loading : LibraryBody

    /** The first page failed and nothing is kept: the error with Retry. */
    data class Failed(
        val error: ScreenError,
    ) : LibraryBody

    /** A last page was read and held nothing: the reason, with the action of design section 13. */
    data class Empty(
        val reason: LibraryEmptyReason,
    ) : LibraryBody

    /** The cards. */
    data object Cards : LibraryBody
}

/** What the last item of the list says. */
@Immutable
internal sealed interface LibraryFooter {
    /** The end of the list. */
    data object None : LibraryFooter

    /** The next page is in flight. */
    data object Loading : LibraryFooter

    /** A later page failed: its message with Retry, below the cards that were kept. */
    data class Failed(
        val error: ScreenError,
    ) : LibraryFooter
}

/** Which body and footer the state asks for (design sections 5.1 and 13). */
internal object BodyRules {
    /**
     * Cards win whenever there are some. Without cards an error shows Retry, a decided empty reason shows its state, and anything
     * else is undecided: the holder is still reading, or asking again past hidden titles, so the view shows progress.
     */
    fun bodyOf(state: LibraryUiState): LibraryBody {
        val error = state.error
        val reason = state.emptyReason
        return when {
            state.cards.isNotEmpty() -> LibraryBody.Cards
            error != null -> LibraryBody.Failed(error)
            reason != null -> LibraryBody.Empty(reason)
            else -> LibraryBody.Loading
        }
    }

    /** A failed later page outranks the spinner of the next one. */
    fun footerOf(paging: LibraryPaging): LibraryFooter {
        val error = paging.error
        return when {
            error != null -> LibraryFooter.Failed(error)
            paging.isLoadingMore -> LibraryFooter.Loading
            else -> LibraryFooter.None
        }
    }

    /** The rail shows while the filter chips are on and some shelf is shown, so it has a tab besides All. */
    fun railVisible(state: LibraryUiState): Boolean = state.look.showFilterChips && state.tabs.any { it.kind != LibraryTabKind.All }

    /** The Continue row shows with the cards, when the holder offered it, and not while the reader is picking titles. */
    fun continueVisible(state: LibraryUiState): Boolean = state.continueReading.isNotEmpty() && !state.selection.active
}
