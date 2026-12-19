package moe.boundless.kmp.tabs

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.library.tabs.UpdatesDestination
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.updates.UpdatesScreen
import org.koin.compose.viewmodel.koinViewModel

/**
 * The Updates tab: connects the shared [UpdatesViewModel] to the Mint [UpdatesScreen] every platform shares. Opening a title is the
 * shell's, so the screen asks through [onOpenSeries] and then acknowledges the request. [onBack] is given when the page is pushed over
 * the shell (a link) and null when it is the tab.
 */
@Composable
fun UpdatesRoute(
    onOpenSeries: (SeriesRef) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val viewModel = koinViewModel<UpdatesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (UpdatesEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    ScreenVisibilityEffect(onStart = { onEvent(UpdatesEvent.ScreenStarted) }, onStop = { onEvent(UpdatesEvent.ScreenStopped) })
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(UpdatesEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is UpdatesDestination.OpenSeries -> onOpenSeries(destination.series)
            }
        },
    )
    MintHost {
        UpdatesScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
        )
    }
}
