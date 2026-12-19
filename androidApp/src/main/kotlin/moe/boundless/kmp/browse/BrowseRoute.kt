package moe.boundless.kmp.browse

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.browse.BrowseHomeEvent
import moe.boundless.feature.browse.BrowseHomeViewModel
import moe.boundless.feature.browse.SourceBrowseDestination
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseViewModel
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.feature.browse.catalog.CatalogueDestination
import moe.boundless.feature.browse.catalog.MergedCatalogueEvent
import moe.boundless.feature.browse.catalog.MergedCatalogueViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.browse.AllSourcesPage
import moe.boundless.ui.app.browse.BrowseScreen
import moe.boundless.ui.app.browse.SourcePage
import moe.boundless.ui.app.browse.shownSourceId
import moe.boundless.ui.app.browse.showsAllSources
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The Browse tab: connects the shared [BrowseHomeViewModel] to the Mint [BrowseScreen] every platform shares, and beside it the holder
 * of the chosen source or of the merged catalogue. Opening a title is the shell's, through [onOpenSeries]; [onOpenGrid] opens the full
 * grid of All Sources; [onOpenSources] is the Boundless page's way to Sources under More.
 */
@Composable
fun BrowseRoute(
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenSources: () -> Unit,
    onOpenGrid: (CatalogOrder, String) -> Unit,
) {
    val viewModel = koinViewModel<BrowseHomeViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (BrowseHomeEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val sourceId = state.shownSourceId()
    // Keyed by the id, so each source keeps its own holder, as the pushed page does.
    val sourceModel = sourceId?.let { koinViewModel<SourceBrowseViewModel>(key = it, parameters = { parametersOf(it) }) }
    val sourceState = sourceModel?.let { model -> model.state.collectAsStateWithLifecycle().value }
    val onSourceEvent: (SourceBrowseEvent) -> Unit = remember(sourceModel) { { event -> sourceModel?.onEvent(event) } }
    NavRequestEffect(
        request = sourceState?.navRequest,
        onHandled = { id -> onSourceEvent(SourceBrowseEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is SourceBrowseDestination.OpenSeries -> onOpenSeries(destination.series)
            }
        },
    )
    val mergedModel = if (state.showsAllSources()) koinViewModel<MergedCatalogueViewModel>() else null
    val mergedState = mergedModel?.let { model -> model.state.collectAsStateWithLifecycle().value }
    val onMergedEvent: (MergedCatalogueEvent) -> Unit = remember(mergedModel) { { event -> mergedModel?.onEvent(event) } }
    NavRequestEffect(
        request = mergedState?.navRequest,
        onHandled = { _ -> onMergedEvent(MergedCatalogueEvent.NavHandled) },
        perform = { destination ->
            when (destination) {
                is CatalogueDestination.OpenSeries -> onOpenSeries(destination.series)
                is CatalogueDestination.OpenGrid -> onOpenGrid(destination.sort, destination.tag)
            }
        },
    )
    val actions = rememberBrowseActions(sourceId, onOpenSeries)
    MintHost {
        BrowseScreen(
            state = state,
            onEvent = onEvent,
            onOpenSources = onOpenSources,
            sourceState = sourceState,
            onSourceEvent = onSourceEvent,
            allSourcesPage = { frame ->
                if (mergedState != null) AllSourcesPage(mergedState, onMergedEvent, frame)
            },
            sourcePage = { _, frame ->
                if (sourceState != null) SourcePage(sourceState, onSourceEvent, frame, actions)
            },
            kind = mergedState?.kind,
            onKind = { onMergedEvent(MergedCatalogueEvent.SetKind(it)) },
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
        )
    }
}
