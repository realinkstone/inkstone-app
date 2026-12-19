package moe.boundless.kmp.history

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.history.HistoryDestination
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.history.HistoryScreen
import org.koin.compose.viewmodel.koinViewModel

/**
 * The History tab: connects the shared [HistoryViewModel] to the Mint [HistoryScreen] every platform shares. Opening a title's page is the shell's
 * to perform, so the screen asks through [onOpenSeries] and then acknowledges the request. Opening a chapter is the same: the screen
 * asks through [onOpenChapter], which the shell turns into the reader.
 *
 * [sidebarOpen] is true while the summoned sidebar is open or opening. The back handler that closes the search field is off then,
 * so the first press closes the sidebar and the next one closes the field (design section 12.6).
 */
@Composable
fun HistoryRoute(
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenChapter: (ChapterRef) -> Unit,
    sidebarOpen: Boolean = false,
) {
    val viewModel = koinViewModel<HistoryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (HistoryEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    HistoryVisibilityEffect(onEvent)
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(HistoryEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is HistoryDestination.OpenSeries -> onOpenSeries(destination.series)
                is HistoryDestination.OpenChapter -> onOpenChapter(destination.chapter)
            }
        },
    )
    // The search field's back press waits while the summoned sidebar is open, so the first press closes the sidebar.
    val backHandler = LocalBackHandler.current
    MintHost {
        CompositionLocalProvider(
            LocalBackHandler provides { enabled, onBack -> backHandler(enabled && !sidebarOpen, onBack) },
        ) {
            HistoryScreen(
                state = state,
                onEvent = onEvent,
                onBack = null,
                contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
                animate = !rememberReduceMotion(),
            )
        }
    }
}
