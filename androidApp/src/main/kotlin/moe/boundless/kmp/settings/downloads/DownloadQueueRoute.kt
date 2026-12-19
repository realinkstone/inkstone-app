package moe.boundless.kmp.settings.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.downloads.screen.DownloadQueueDestination
import moe.boundless.feature.downloads.screen.DownloadQueueEvent
import moe.boundless.feature.downloads.screen.DownloadQueueViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.downloads.DownloadQueueScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Download Queue page: what waits, what moves, what failed, with Pause All and the approvals the network asks for. */
@Composable
fun DownloadQueueRoute(
    onBack: () -> Unit,
    onOpenSeries: (SeriesRef) -> Unit,
) {
    val viewModel = koinViewModel<DownloadQueueViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { viewModel.onEvent(DownloadQueueEvent.NavHandled(it)) },
        perform = { destination ->
            when (destination) {
                is DownloadQueueDestination.Series -> onOpenSeries(destination.series)
            }
        },
    )
    MintPage { padding, animate ->
        DownloadQueueScreen(state, viewModel::onEvent, onBack, contentPadding = padding, animate = animate)
    }
}
