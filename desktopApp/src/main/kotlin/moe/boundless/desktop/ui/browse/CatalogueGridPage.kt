package moe.boundless.desktop.ui.browse

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.feature.browse.catalog.CatalogueDestination
import moe.boundless.feature.browse.catalog.CatalogueGridEvent
import moe.boundless.feature.browse.catalog.CatalogueGridRequest
import moe.boundless.feature.browse.catalog.CatalogueGridUiState
import moe.boundless.feature.browse.catalog.CatalogueGridViewModel
import moe.boundless.ui.app.browse.CatalogueGridScreen
import org.koin.core.parameter.parametersOf

/** The full grid of the merged catalogue as a page of its own, pushed from a See all. Its holder lives as long as the page. */
@Composable
internal fun CatalogueGridPage(route: Route.CatalogueGrid) {
    val order = remember(route) { CatalogOrder.entries.firstOrNull { it.name == route.order } ?: CatalogOrder.Latest }
    val holder =
        rememberScopedHolder<CatalogueGridViewModel>("catalogue-grid:${route.order}:${route.tag}") {
            parametersOf(CatalogueGridRequest(order, route.tag))
        }
    val state by holder.state.collectAsState()
    val navigator = LocalNavigator.current
    val send = remember(holder) { { event: CatalogueGridEvent -> holder.onEvent(event) } }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is CatalogueDestination.OpenSeries -> {
                navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            }

            // The grid is a See all already.
            is CatalogueDestination.OpenGrid -> {}
        }
        send(CatalogueGridEvent.NavHandled)
    }
    CatalogueGridContent(state, send, active = navigator.top == route, onBack = { navigator.pop() })
}

/** The grid for a given [state], without a holder. Ctrl+F opens the search; Escape closes it, then leaves. */
@Composable
internal fun CatalogueGridContent(
    state: CatalogueGridUiState,
    send: (CatalogueGridEvent) -> Unit,
    active: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var findRequest by remember { mutableIntStateOf(0) }
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts, active) {
        if (!active) return@LaunchedEffect
        shortcuts.events.collect { if (it == Shortcut.Find) findRequest++ }
    }
    BackHandler(enabled = active, onBack = onBack)
    MintHost {
        CatalogueGridScreen(
            state = state,
            onEvent = send,
            onBack = onBack,
            modifier = modifier,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            animate = !LocalReduceMotion.current,
            findRequest = findRequest,
        )
    }
}
