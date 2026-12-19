package moe.boundless.desktop.ui.browse

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import moe.boundless.feature.browse.SourceBrowseDestination
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.SourceBrowseViewModel
import moe.boundless.ui.app.browse.SourceBrowseActions
import moe.boundless.ui.app.browse.SourceBrowseScreen
import org.koin.core.parameter.parametersOf

/**
 * One source's catalog as a page of its own, pushed over the tabs. It has its own holder, so a search typed here does not move the tab's.
 */
@Composable
internal fun SourceBrowsePage(route: Route.SourceBrowse) {
    val holder = rememberHolder<SourceBrowseViewModel>("browse-page:${route.sourceId}") { parametersOf(route.sourceId) }
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SourceBrowseEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is SourceBrowseDestination.OpenSeries -> navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
        }
        send(SourceBrowseEvent.NavHandled(request.id))
    }
    SourceBrowseContent(
        state = state,
        send = send,
        actions = rememberBrowseActions(route.sourceId) { state },
        active = navigator.top == route,
        onBack = { navigator.pop() },
    )
}

/** A source's page for a given [state], without a holder. Ctrl+F opens the search, F5 asks again, Escape leaves. */
@Composable
internal fun SourceBrowseContent(
    state: SourceBrowseUiState,
    send: (SourceBrowseEvent) -> Unit,
    actions: SourceBrowseActions,
    active: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var findRequest by remember { mutableIntStateOf(0) }
    val sendNow by rememberUpdatedState(send)
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts, active) {
        if (!active) return@LaunchedEffect
        shortcuts.events.collect {
            when (it) {
                Shortcut.Find -> findRequest++
                Shortcut.Refresh -> sendNow(SourceBrowseEvent.Refresh)
                else -> Unit
            }
        }
    }
    BackHandler(enabled = active, onBack = onBack)
    MintHost {
        SourceBrowseScreen(
            state = state,
            onEvent = send,
            onBack = onBack,
            actions = actions,
            modifier = modifier,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            pullToRefresh = false,
            animate = !LocalReduceMotion.current,
            findRequest = findRequest,
        )
    }
}
