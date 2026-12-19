package moe.boundless.kmp.settings.tracking

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.feature.tracking.screen.TrackerLibraryViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.tracking.TrackerLibraryScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The Tracker Library page, pushed from a connected tracker on the Tracking page: the shared Mint screen over its holder. */
@Composable
fun TrackerLibraryRoute(
    tracker: TrackerId,
    onBack: () -> Unit,
    onOpenSeries: (SeriesRef) -> Unit,
    onShowSearch: () -> Unit,
) {
    val viewModel =
        koinViewModel<TrackerLibraryViewModel>(key = "tracker_library_${tracker.storedName}", parameters = { parametersOf(tracker) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintPage { padding, animate ->
        TrackerLibraryScreen(state, viewModel::onEvent, onBack, onOpenSeries, onShowSearch, contentPadding = padding, animate = animate)
    }
}
