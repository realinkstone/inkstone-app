package moe.boundless.kmp.settings.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.content.ContentScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Content page over the shared Mint [ContentScreen]. */
@Composable
fun ContentSettingsRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SettingsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> ContentScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
