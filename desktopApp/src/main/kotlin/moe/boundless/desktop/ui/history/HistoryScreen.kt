package moe.boundless.desktop.ui.history

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryViewModel
import moe.boundless.ui.app.history.HistoryScreen as MintHistoryScreen

/**
 * The History tab: connects the state holder to the Mint History every platform shares. A title and a chapter open as pages pushed
 * over the tab, so Back returns to the same list in the same place. While a page covers the tab the holder is told it is stopped.
 */
@Composable
internal fun HistoryScreen(modifier: Modifier = Modifier) {
    val holder = rememberHolder<HistoryViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: HistoryEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val holders = LocalHolders.current
    val scroll = remember(holders) { holders.of(HistoryScroll::class, "history-scroll") { HistoryScroll() } }
    val active = navigator.top == null

    DisposableEffect(holder, active) {
        if (active) send(HistoryEvent.ScreenStarted)
        onDispose { if (active) send(HistoryEvent.ScreenStopped) }
    }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        navigator.push(request.destination.toRoute())
        send(HistoryEvent.NavHandled(request.id))
    }
    HistoryContent(state, send, scroll.list, modifier)
}

/** The History tab for a given [state]: no state holder, so a test draws it from a fixture. */
@Composable
internal fun HistoryContent(
    state: HistoryUiState,
    send: (HistoryEvent) -> Unit,
    list: LazyListState,
    modifier: Modifier = Modifier,
) {
    MintHost {
        MintHistoryScreen(
            state = state,
            onEvent = send,
            onBack = null,
            modifier = modifier,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            animate = !LocalReduceMotion.current,
            listState = list,
        )
    }
}
