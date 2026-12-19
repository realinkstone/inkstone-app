package moe.boundless.desktop.ui.sources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.ViewModel
import moe.boundless.core.model.navigation.AppLink
import moe.boundless.core.model.navigation.AppLinkParser
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.nav.rememberShowTab
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.catalog.RepoCatalogViewModel
import moe.boundless.feature.sources.home.SourcesDestination
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeViewModel
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceSettingsDestination
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import moe.boundless.feature.sources.settings.SourceSettingsViewModel
import moe.boundless.ui.app.sources.RepoCatalogScreen
import moe.boundless.ui.app.sources.SourceSettingsScreen
import moe.boundless.ui.app.sources.SourcesScreen
import org.koin.core.parameter.parametersOf

/** The link address already asked for, kept for the window so coming back to the page does not ask again for one that was used. */
internal class PrefillMemory : ViewModel() {
    var asked: String? = null
}

/** The address a link carries: the text itself, or for a `boundless://addrepo?url=` link the address inside it. */
internal fun repoAddressOf(typed: String): String = (AppLinkParser.parse(typed) as? AppLink.AddRepository)?.url ?: typed

/** The events that put the address of a link in the add field and ask to add it. Null for a page opened without one. */
internal fun prefillEventsFor(prefillRepoUrl: String?): List<SourcesHomeEvent>? =
    prefillRepoUrl
        ?.takeIf { it.isNotBlank() }
        ?.let { listOf(SourcesHomeEvent.AddRepoUrlChanged(repoAddressOf(it)), SourcesHomeEvent.AddRepo) }

/** The Sources page: connects the shared holder to the Mint Sources every platform shares. F5 checks for updates. */
@Composable
internal fun SourcesScreen(route: Route.Sources) {
    val holder = rememberHolder<SourcesHomeViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SourcesHomeEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is SourcesDestination.RepoCatalog -> navigator.push(Route.RepoCatalog(destination.repoUrl))
            is SourcesDestination.SourceSettings -> navigator.push(Route.SourceSettings(destination.sourceId))
        }
        send(SourcesHomeEvent.NavHandled(request.id))
    }
    val holders = LocalHolders.current
    val memory = remember(holders) { holders.of(PrefillMemory::class, "sources.prefill") { PrefillMemory() } }
    LaunchedEffect(route.prefillRepoUrl) {
        val events = prefillEventsFor(route.prefillRepoUrl) ?: return@LaunchedEffect
        val address = repoAddressOf(route.prefillRepoUrl.orEmpty())
        if (memory.asked == address) return@LaunchedEffect
        memory.asked = address
        events.forEach(send)
    }
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts) {
        shortcuts.events.collect { if (it == Shortcut.Refresh && navigator.top is Route.Sources) send(SourcesHomeEvent.CheckForUpdates) }
    }
    MintPushed { padding, animate ->
        SourcesScreen(state = state, onEvent = send, onBack = { navigator.pop() }, contentPadding = padding, animate = animate)
    }
}

/** One repository's catalog: connects the shared holder to the Mint catalog. F5 asks the repository again and Ctrl+F focuses the search field. */
@Composable
internal fun CatalogScreen(route: Route.RepoCatalog) {
    val holder = rememberHolder<RepoCatalogViewModel>(key = "catalog:${route.url}", parameters = { parametersOf(route.url) })
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: RepoCatalogEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val showTab = rememberShowTab()
    val shortcuts = LocalShortcuts.current
    val search = remember { FocusRequester() }
    LaunchedEffect(shortcuts) {
        shortcuts.events.collect {
            if (navigator.top != route) return@collect
            when (it) {
                Shortcut.Refresh -> send(RepoCatalogEvent.Refresh)
                Shortcut.Find -> runCatching { search.requestFocus() }
                else -> Unit
            }
        }
    }
    MintPushed { padding, animate ->
        RepoCatalogScreen(
            state = state,
            onEvent = send,
            onBack = { navigator.pop() },
            onOpenSettings = {
                navigator.clear()
                showTab(AppTab.More)
            },
            contentPadding = padding,
            animate = animate,
            searchFocus = search,
        )
    }
}

/** One source's settings. A source removed here or elsewhere closes the page once. */
@Composable
internal fun SourceSettingsScreen(route: Route.SourceSettings) {
    val holder =
        rememberHolder<SourceSettingsViewModel>(key = "source-settings:${route.sourceId}", parameters = { parametersOf(route.sourceId) })
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SourceSettingsEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    // A remove ends the page twice over, by the phase and by the request, and leaving twice would pop the page below as well.
    val left = remember(route) { booleanArrayOf(false) }
    val leave by rememberUpdatedState {
        if (!left[0]) {
            left[0] = true
            navigator.pop()
        }
    }
    LaunchedEffect(state.phase) { if (state.phase == SettingsPhase.Removed) leave() }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (request.destination) {
            SourceSettingsDestination.Close -> leave()
        }
        send(SourceSettingsEvent.NavHandled(request.id))
    }
    MintPushed { padding, animate ->
        SourceSettingsScreen(state = state, onEvent = send, onBack = { navigator.pop() }, contentPadding = padding, animate = animate)
    }
}
