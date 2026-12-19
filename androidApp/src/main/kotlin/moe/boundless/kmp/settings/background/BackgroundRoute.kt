package moe.boundless.kmp.settings.background

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.library.background.BackgroundEvent
import moe.boundless.feature.library.background.BackgroundViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.background.BackgroundScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Background page over the shared Mint [BackgroundScreen]. */
@Composable
fun BackgroundRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<BackgroundViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (BackgroundEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> BackgroundScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
