package moe.boundless.kmp.search

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.search.SearchDestination
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.search.SearchGrids
import moe.boundless.ui.app.search.SearchScreen
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Keeps the place in the results of each recent search while the tab scaffold lives, so a tab that is left finds them as they were. */
internal class SearchGridsHolder : ViewModel() {
    val grids = SearchGrids()
}

/**
 * The Search tab: connects the shared [SearchViewModel] to the Mint [SearchScreen] every platform shares. Opening a title, a source's
 * browse screen and the Sources page are the shell's to perform, so the screen asks through [onOpenSeries], [onOpenSource] and
 * [onOpenSources] and then acknowledges the request.
 */
@Composable
fun SearchRoute(
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenSource: (String) -> Unit,
    onOpenSources: () -> Unit,
) {
    val viewModel = koinViewModel<SearchViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SearchEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val grids = viewModel<SearchGridsHolder>(factory = viewModelFactory { initializer { SearchGridsHolder() } }).grids
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(SearchEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is SearchDestination.OpenSeries -> onOpenSeries(destination.series)
                is SearchDestination.OpenSource -> onOpenSource(destination.sourceId)
                SearchDestination.OpenSources -> onOpenSources()
            }
        },
    )
    MintHost {
        SearchScreen(
            state = state,
            onEvent = onEvent,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
            grids = grids,
            icons = rememberSourceIcons(),
        )
    }
}

/** The icons of the installed sources by id, for the rows beside the results that have no block of results to take one from. */
@Composable
private fun rememberSourceIcons(): Map<String, ImageRef> {
    val installed = koinInject<InstalledSourceRepository>()
    val sources by installed.installed.collectAsStateWithLifecycle(initialValue = emptyList())
    return remember(sources) {
        sources
            .mapNotNull { source -> source.iconUrl?.takeIf { it.isNotBlank() }?.let { source.id to ImageRef(it, source.id) } }
            .toMap()
    }
}
