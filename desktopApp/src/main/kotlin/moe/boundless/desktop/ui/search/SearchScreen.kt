package moe.boundless.desktop.ui.search

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import moe.boundless.core.images.ImageRef
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.search.SearchDestination
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchUiState
import moe.boundless.feature.search.SearchViewModel
import moe.boundless.ui.app.search.SearchGrids
import moe.boundless.ui.app.search.SearchLibraryActions
import moe.boundless.ui.app.search.SearchScreen as MintSearchScreen

/** Keeps the place in the results of each recent search for as long as the window lives, so a tab that is left finds them as they were. */
internal class SearchGridsHolder : ViewModel() {
    val grids = SearchGrids()
}

/**
 * The Search tab: the shared Mint screen over the state holder, which asks every installed source one query and groups the answers per
 * source. A title and a source open as pages pushed over the tab, so Back returns to the same results in the same place. The text of
 * the field, the options sheet and the place in the results belong to the view; the holder keeps the rest.
 */
@Composable
internal fun SearchScreen(modifier: Modifier = Modifier) {
    val holder = rememberHolder<SearchViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SearchEvent -> holder.onEvent(event) } }
    val pages = LocalNavigator.current
    val holders = LocalHolders.current
    val grids = remember(holders) { holders.of(SearchGridsHolder::class, "search-grids") { SearchGridsHolder() }.grids }

    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is SearchDestination.OpenSeries -> pages.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            is SearchDestination.OpenSource -> pages.push(Route.SourceBrowse(destination.sourceId))
            SearchDestination.OpenSources -> pages.push(Route.Sources())
        }
        send(SearchEvent.NavHandled(request.id))
    }
    SearchContent(
        state = state,
        send = send,
        active = pages.top == null,
        grids = grids,
        icons = rememberSourceIcons(),
        library = rememberSearchLibrary(),
        modifier = modifier,
    )
}

/** The icons of the installed sources by id, for the rows that have no block of results to take one from. */
@Composable
private fun rememberSourceIcons(): Map<String, ImageRef> {
    val koin = LocalKoin.current
    val icons by produceState(emptyMap<String, ImageRef>(), koin) {
        koin.get<InstalledSourceRepository>().installed.collect { sources ->
            value =
                sources
                    .mapNotNull { source -> source.iconUrl?.takeIf { it.isNotBlank() }?.let { source.id to ImageRef(it, source.id) } }
                    .toMap()
        }
    }
    return icons
}

/**
 * The Search tab for a given [state], without a state holder, so a test draws it from a fixture. [active] is false while a page covers
 * the tab, so a key meant for that page is not taken here: Ctrl+F puts the cursor in the field and F5 asks every source again.
 */
@Composable
internal fun SearchContent(
    state: SearchUiState,
    send: (SearchEvent) -> Unit,
    active: Boolean,
    grids: SearchGrids,
    modifier: Modifier = Modifier,
    icons: Map<String, ImageRef> = emptyMap(),
    library: SearchLibraryActions? = null,
) {
    var findRequest by remember { mutableIntStateOf(0) }
    val sendNow by rememberUpdatedState(send)
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts, active) {
        if (!active) return@LaunchedEffect
        shortcuts.events.collect {
            when (it) {
                Shortcut.Find -> findRequest++
                Shortcut.Refresh -> sendNow(SearchEvent.Refresh)
                else -> Unit
            }
        }
    }
    MintHost {
        MintSearchScreen(
            state = state,
            onEvent = send,
            modifier = modifier,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            animate = !LocalReduceMotion.current,
            pullToRefresh = false,
            closeKeyboardOnScroll = false,
            autofocus = true,
            active = active,
            findRequest = findRequest,
            grids = grids,
            icons = icons,
            library = library,
        )
    }
}
