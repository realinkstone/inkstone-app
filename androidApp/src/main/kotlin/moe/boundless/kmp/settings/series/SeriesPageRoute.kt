package moe.boundless.kmp.settings.series

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.series.SeriesPageEvent
import moe.boundless.feature.settings.series.SeriesPageViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.series.SeriesPageScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Series Page settings over the shared Mint [SeriesPageScreen]. */
@Composable
fun SeriesPageRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<SeriesPageViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SeriesPageEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> SeriesPageScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
