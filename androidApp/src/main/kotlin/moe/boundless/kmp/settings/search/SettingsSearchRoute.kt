package moe.boundless.kmp.settings.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.SettingsDestination
import moe.boundless.feature.settings.search.SettingsPlatform
import moe.boundless.feature.settings.search.SettingsSearchViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.search.SettingsSearchScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The Search Settings page over the shared Mint [SettingsSearchScreen]; [onOpen] is handed the destination of a tapped result. */
@Composable
fun SettingsSearchRoute(
    onBack: () -> Unit,
    onOpen: (SettingsDestination) -> Unit,
) {
    val viewModel = koinViewModel<SettingsSearchViewModel>(parameters = { parametersOf(SettingsPlatform.Android) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintPage { padding, animate ->
        SettingsSearchScreen(state, viewModel::onEvent, onBack, onOpen, contentPadding = padding, animate = animate)
    }
}
