package moe.boundless.kmp.settings.network

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.network.NetworkEvent
import moe.boundless.feature.settings.network.NetworkViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.network.NetworkScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Network page over the shared Mint [NetworkScreen]; its Security Checks sheet has its own view model. */
@Composable
fun NetworkRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<NetworkViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (NetworkEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    var checks by rememberSaveable { mutableStateOf(false) }
    MintPage { padding, animate ->
        NetworkScreen(state, onEvent, onBack, { checks = true }, contentPadding = padding, animate = animate)
    }
    if (checks) SecurityChecksSheet(onDismiss = { checks = false })
}

internal object NetworkTags {
    const val CHECKS_SHEET = "network_checks_sheet"
    const val CHECKS_OUTCOME = "network_checks_outcome"
    const val CHECKS_ROW_PREFIX = "network_checks_row_"
}
