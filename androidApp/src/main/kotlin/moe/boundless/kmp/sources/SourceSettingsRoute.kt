package moe.boundless.kmp.sources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceSettingsDestination
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import moe.boundless.feature.sources.settings.SourceSettingsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.sources.SourceSettingsScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The settings of the source with [sourceId]: connects the shared [SourceSettingsViewModel] to the shared Mint
 * [SourceSettingsScreen]. [onClose] is called once when the screen should leave, whether the reader pressed back or the source
 * was removed, here or elsewhere.
 */
@Composable
fun SourceSettingsRoute(
    sourceId: String,
    onClose: () -> Unit,
) {
    val viewModel = koinViewModel<SourceSettingsViewModel>(key = sourceId, parameters = { parametersOf(sourceId) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SourceSettingsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val currentOnClose by rememberUpdatedState(onClose)
    // A remove ends the screen twice over, by the phase and by the request, and leaving twice would pop the screen below as well.
    val leaveOnce = remember(sourceId) { OnceGuard() }
    LaunchedEffect(state.phase) {
        if (state.phase == SettingsPhase.Removed) leaveOnce.runOnce(currentOnClose)
    }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(SourceSettingsEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                SourceSettingsDestination.Close -> leaveOnce.runOnce(currentOnClose)
            }
        },
    )
    MintPage { padding, animate ->
        SourceSettingsScreen(state = state, onEvent = onEvent, onBack = onClose, contentPadding = padding, animate = animate)
    }
}
