package moe.boundless.kmp.settings.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.storage.StorageEvent
import moe.boundless.feature.settings.storage.StorageViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.storage.StorageScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Storage page over the shared Mint [StorageScreen]. */
@Composable
fun StorageRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<StorageViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (StorageEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> StorageScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
