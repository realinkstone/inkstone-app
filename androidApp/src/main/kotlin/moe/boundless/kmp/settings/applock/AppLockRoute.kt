package moe.boundless.kmp.settings.applock

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.security.applock.AppLockEvent
import moe.boundless.feature.security.applock.AppLockStage
import moe.boundless.feature.security.applock.AppLockViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.AppLockScreen
import org.koin.compose.viewmodel.koinViewModel

/** The App Lock page over the shared Mint [AppLockScreen]; back while a PIN is being chosen leaves the PIN, not the page. */
@Composable
fun AppLockRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<AppLockViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val choosing = state.stage != AppLockStage.Settings
    BackHandler(enabled = choosing) { viewModel.onEvent(AppLockEvent.CancelPin) }
    MintPage { padding, animate ->
        AppLockScreen(
            state,
            viewModel::onEvent,
            onBack = { if (choosing) viewModel.onEvent(AppLockEvent.CancelPin) else onBack() },
            contentPadding = padding,
            animate = animate,
            offersScreenshots = true,
        )
    }
}
