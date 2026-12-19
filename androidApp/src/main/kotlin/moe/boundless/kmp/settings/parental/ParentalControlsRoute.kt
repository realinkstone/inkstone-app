package moe.boundless.kmp.settings.parental

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.security.parental.ParentalControlsViewModel
import moe.boundless.feature.security.parental.ParentalEvent
import moe.boundless.feature.security.parental.ParentalStage
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.ParentalScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Parental Controls page over the shared Mint [ParentalScreen]; back inside a PIN step leaves that step, not the page. */
@Composable
fun ParentalControlsRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<ParentalControlsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val choosing = state.stage == ParentalStage.CreatingPin || state.stage == ParentalStage.ChangingPin
    val cancellable = choosing || state.verifying != null
    BackHandler(enabled = cancellable) { viewModel.onEvent(ParentalEvent.CancelPin) }
    MintPage { padding, animate ->
        ParentalScreen(
            state,
            viewModel::onEvent,
            onBack = { if (cancellable) viewModel.onEvent(ParentalEvent.CancelPin) else onBack() },
            contentPadding = padding,
            animate = animate,
        )
    }
}
