package moe.boundless.ui.app.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.NearEnd
import moe.boundless.feature.library.LibraryEvent

/**
 * What the list shows at one moment: the index of the last card on screen and how many cards the state holds. Both are in the
 * window on purpose (see [NearEnd]): the index can stay put while the count moves, and a check keyed on the index alone would
 * never ask again and leave the list short of the screen.
 */
internal data class LibraryWindow(
    val lastVisibleIndex: Int,
    val cardCount: Int,
)

/** The glue from the list to the pager: every window that [NearEnd.isNearEnd] accepts asks for the next page. */
internal fun loadMoreRequests(windows: Flow<LibraryWindow>): Flow<LibraryEvent.LoadMore> =
    windows
        .filter { NearEnd.isNearEnd(it.lastVisibleIndex, it.cardCount) }
        .map { LibraryEvent.LoadMore }

/**
 * The index among the cards of the last visible lazy item, which counts the items that come before the first card (the Continue
 * row). The footer, one past the last card, counts as the last card, so a failed or loading footer in view still asks.
 */
internal fun lastCardIndex(
    lastVisibleItemIndex: Int,
    leadingItems: Int,
): Int = lastVisibleItemIndex - leadingItems

/**
 * Sends [onLoadMore] for each distinct (last visible card, card count) window of a lazy list. [lastVisibleItemIndex] reads the
 * list state, so the snapshot flow sees the scroll; the count and the leading items are read through states for the same reason.
 */
@Composable
internal fun LoadMoreEffect(
    cardCount: Int,
    leadingItems: Int,
    lastVisibleItemIndex: () -> Int,
    onLoadMore: () -> Unit,
) {
    val count by rememberUpdatedState(cardCount)
    val leading by rememberUpdatedState(leadingItems)
    val lastVisible by rememberUpdatedState(lastVisibleItemIndex)
    val send by rememberUpdatedState(onLoadMore)
    LaunchedEffect(Unit) {
        val windows = snapshotFlow { LibraryWindow(lastCardIndex(lastVisible(), leading), count) }
        loadMoreRequests(windows).collect { send() }
    }
}
