package moe.boundless.kmp.browse

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.browse.SourceBrowseDestination
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.browse.SourceBrowseScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** One source's browse screen pushed over the tabs: the shared [SourceBrowseViewModel] in the Mint [SourceBrowseScreen]. */
@Composable
fun SourceBrowseRoute(
    sourceId: String,
    onBack: () -> Unit,
    onOpenSeries: (SeriesRef) -> Unit,
) {
    // Keyed by the id, so a screen shown for another source gets its own holder.
    val viewModel = koinViewModel<SourceBrowseViewModel>(key = sourceId, parameters = { parametersOf(sourceId) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SourceBrowseEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(SourceBrowseEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is SourceBrowseDestination.OpenSeries -> onOpenSeries(destination.series)
            }
        },
    )
    MintHost {
        SourceBrowseScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            actions = rememberBrowseActions(sourceId, onOpenSeries),
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
        )
    }
}
