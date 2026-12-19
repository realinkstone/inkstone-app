package moe.boundless.kmp.settings.servers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.servers.ServersEvent
import moe.boundless.feature.settings.servers.ServersViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.servers.ServersScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Servers page over the shared Mint [ServersScreen]. */
@Composable
fun ServersRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<ServersViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (ServersEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> ServersScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
