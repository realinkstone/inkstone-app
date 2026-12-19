package moe.boundless.kmp.tabs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.library.tabs.UpcomingSettingsEvent
import moe.boundless.feature.library.tabs.UpcomingSettingsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.upcoming.UpcomingSettingsScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Upcoming settings page over the shared Mint [UpcomingSettingsScreen]. */
@Composable
fun UpcomingSettingsRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<UpcomingSettingsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (UpcomingSettingsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> UpcomingSettingsScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
