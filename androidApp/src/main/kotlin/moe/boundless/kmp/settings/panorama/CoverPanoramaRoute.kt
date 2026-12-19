package moe.boundless.kmp.settings.panorama

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.panorama.CoverPanoramaEvent
import moe.boundless.feature.settings.panorama.CoverPanoramaViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.panorama.CoverPanoramaScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Cover Panorama page over the shared Mint [CoverPanoramaScreen]. */
@Composable
fun CoverPanoramaRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<CoverPanoramaViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (CoverPanoramaEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> CoverPanoramaScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
