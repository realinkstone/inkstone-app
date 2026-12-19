package moe.boundless.kmp.settings.sourceprefs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.sources.SourcePreferencesScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Source Preferences page over the shared Mint [SourcePreferencesScreen]. */
@Composable
fun SourcePreferencesRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SettingsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> SourcePreferencesScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
