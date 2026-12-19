package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.library.tabs.UpdatesDestination
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.feature.library.tabs.UpdatesViewModel
import moe.boundless.ui.app.updates.UpdatesScreen as MintUpdatesScreen

/**
 * The Updates page: the shared Mint screen, with a right click menu on each title and F5 to check the library now. As a tab it follows
 * the library while it is the page in front; pushed over the window ([pushed]) it does while it shows. A title opens as a page over
 * this one, so Back returns to the same place in the list.
 */
@Composable
internal fun UpdatesScreen(
    modifier: Modifier = Modifier,
    pushed: Boolean = false,
) {
    val holder = rememberHolder<UpdatesViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: UpdatesEvent -> holder.onEvent(event) } }
    val pages = LocalNavigator.current
    val scroll = rememberTabScroll(pushed)
    val active = pushed || pages.top == null

    DisposableEffect(holder, active) {
        if (active) send(UpdatesEvent.ScreenStarted)
        onDispose { if (active) send(UpdatesEvent.ScreenStopped) }
    }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is UpdatesDestination.OpenSeries -> pages.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
        }
        send(UpdatesEvent.NavHandled(request.id))
    }
    UpdatesContent(state, send, active, modifier, onBack = if (pushed) ({ pages.pop() }) else null, listState = scroll.updates)
}

/** The Updates page for a given [state], without a state holder, so a test draws it from a fixture. [onBack] is given when it is pushed. */
@Composable
internal fun UpdatesContent(
    state: UpdatesUiState,
    send: (UpdatesEvent) -> Unit,
    active: Boolean,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    // Escape leaves a pushed page, as it does on every other pushed page.
    if (onBack != null) BackHandler(onBack = onBack)
    val sendNow by rememberUpdatedState(send)
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts, active) {
        if (!active) return@LaunchedEffect
        shortcuts.events.collect { if (it == Shortcut.Refresh) sendNow(UpdatesEvent.CheckNow) }
    }
    MintHost {
        MintUpdatesScreen(
            state = state,
            onEvent = send,
            onBack = onBack,
            modifier = modifier,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            animate = !LocalReduceMotion.current,
            listState = listState,
        )
    }
}
