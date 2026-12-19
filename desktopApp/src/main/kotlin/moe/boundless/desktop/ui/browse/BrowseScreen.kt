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
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.browse.BrowseHomeDestination
import moe.boundless.feature.browse.BrowseHomeEvent
import moe.boundless.feature.browse.BrowseHomeUiState
import moe.boundless.feature.browse.BrowseHomeViewModel
import moe.boundless.feature.browse.SourceBrowseDestination
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.SourceBrowseViewModel
import moe.boundless.feature.browse.catalog.CatalogueDestination
import moe.boundless.feature.browse.catalog.MergedCatalogueEvent
import moe.boundless.feature.browse.catalog.MergedCatalogueUiState
import moe.boundless.feature.browse.catalog.MergedCatalogueViewModel
import moe.boundless.ui.app.browse.AllSourcesPage
import moe.boundless.ui.app.browse.SourceBrowseActions
import moe.boundless.ui.app.browse.SourcePage
import moe.boundless.ui.app.browse.shownSourceId
import moe.boundless.ui.app.browse.showsAllSources
import moe.boundless.ui.app.browse.tabAfter
import org.koin.core.parameter.parametersOf
import moe.boundless.ui.app.browse.BrowseScreen as MintBrowseScreen

/**
 * The Browse tab: the shared Mint screen over the holder of the installed sources and, for the tab chosen, the holder of its catalog or
 * of the merged catalogue. A title or a source's own page is pushed over the tab, so Back returns to the same place.
 */
@Composable
internal fun BrowseScreen(modifier: Modifier = Modifier) {
    val home = rememberHolder<BrowseHomeViewModel>()
    val state by home.state.collectAsState()
    val send = remember(home) { { event: BrowseHomeEvent -> home.onEvent(event) } }
    val navigator = LocalNavigator.current
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is BrowseHomeDestination.OpenSource -> navigator.push(Route.SourceBrowse(destination.sourceId))
        }
        send(BrowseHomeEvent.NavHandled(request.id))
    }
    // A holder is made when its page first shows, so a window that only shows Sources never asks a source for anything.
    val sourceId = state.shownSourceId()
    val sourceHolder =
        if (sourceId != null) rememberHolder<SourceBrowseViewModel>("browse-tab:$sourceId") { parametersOf(sourceId) } else null
    val sourceState = sourceHolder?.state?.collectAsState()?.value
    val sendSource = remember(sourceHolder) { { event: SourceBrowseEvent -> sourceHolder?.onEvent(event) ?: Unit } }
    val mergedHolder = if (state.showsAllSources()) rememberHolder<MergedCatalogueViewModel>() else null
    val mergedState = mergedHolder?.state?.collectAsState()?.value
    val sendMerged = remember(mergedHolder) { { event: MergedCatalogueEvent -> mergedHolder?.onEvent(event) ?: Unit } }
    LaunchedEffect(sourceState?.navRequest?.id) {
        val request = sourceState?.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is SourceBrowseDestination.OpenSeries -> navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
        }
        sendSource(SourceBrowseEvent.NavHandled(request.id))
    }
    LaunchedEffect(mergedState?.navRequest?.id) {
        val request = mergedState?.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is CatalogueDestination.OpenSeries -> navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            is CatalogueDestination.OpenGrid -> navigator.push(Route.CatalogueGrid(destination.sort.name, destination.tag))
        }
        sendMerged(MergedCatalogueEvent.NavHandled)
    }
    BrowseContent(
        state = state,
        send = send,
        sourceState = sourceState,
        sendSource = sendSource,
        mergedState = mergedState,
        sendMerged = sendMerged,
        actions = rememberBrowseActions(sourceId) { sourceState },
        active = navigator.top == null,
        onOpenSources = { navigator.push(Route.Sources()) },
        modifier = modifier,
    )
}

/**
 * The Browse tab for given states, without holders, so a test draws it from fixtures. [active] is false while a page covers the tab:
 * Ctrl+F opens the source's search, F5 asks again and Ctrl+PageDown and Ctrl+PageUp page through the tabs.
 */
@Composable
internal fun BrowseContent(
    state: BrowseHomeUiState,
    send: (BrowseHomeEvent) -> Unit,
    sourceState: SourceBrowseUiState?,
    sendSource: (SourceBrowseEvent) -> Unit,
    mergedState: MergedCatalogueUiState?,
    sendMerged: (MergedCatalogueEvent) -> Unit,
    actions: SourceBrowseActions,
    active: Boolean,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var findRequest by remember { mutableIntStateOf(0) }
    val homeNow by rememberUpdatedState(state)
    val sendNow by rememberUpdatedState(send)
    val sendSourceNow by rememberUpdatedState(sendSource)
    val sendMergedNow by rememberUpdatedState(sendMerged)
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts, active) {
        if (!active) return@LaunchedEffect
        shortcuts.events.collect { shortcut ->
            when (shortcut) {
                Shortcut.Find -> {
                    findRequest++
                }

                Shortcut.Refresh -> {
                    if (homeNow.showsAllSources()) sendMergedNow(MergedCatalogueEvent.Refresh) else sendSourceNow(SourceBrowseEvent.Refresh)
                }

                is Shortcut.Page -> {
                    homeNow.tabAfter(shortcut.step)?.let { sendNow(BrowseHomeEvent.SelectPill(it)) }
                }

                else -> {}
            }
        }
    }
    MintHost {
        MintBrowseScreen(
            state = state,
            onEvent = send,
            onOpenSources = onOpenSources,
            sourceState = sourceState,
            onSourceEvent = sendSource,
            allSourcesPage = { frame ->
                if (mergedState != null) AllSourcesPage(mergedState, sendMerged, frame, pullToRefresh = false)
            },
            sourcePage = { _, frame ->
                if (sourceState != null) SourcePage(sourceState, sendSource, frame, actions, pullToRefresh = false)
            },
            modifier = modifier,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            animate = !LocalReduceMotion.current,
            findRequest = findRequest,
            kind = mergedState?.kind,
            onKind = { sendMerged(MergedCatalogueEvent.SetKind(it)) },
        )
    }
}
