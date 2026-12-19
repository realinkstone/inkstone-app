package moe.boundless.kmp.tabs

import android.content.Intent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingTime
import moe.boundless.feature.library.tabs.StatsDestination
import moe.boundless.feature.library.tabs.StatsEvent
import moe.boundless.feature.library.tabs.StatsViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.recap.YearRecapDialog
import moe.boundless.ui.app.stats.StatsScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Stats tab, drawn by the shared Mint screen ([moe.boundless.ui.app.stats.StatsScreen]). [onBack] is given when the page is pushed. */
@Composable
fun StatsRoute(
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenLeaderboard: () -> Unit = {},
    onBack: (() -> Unit)? = null,
) {
    val viewModel = koinViewModel<StatsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (StatsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    ScreenVisibilityEffect(onStart = { onEvent(StatsEvent.ScreenStarted) }, onStop = { onEvent(StatsEvent.ScreenStopped) })
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(StatsEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is StatsDestination.OpenSeries -> onOpenSeries(destination.series)
            }
        },
    )
    var recapOpen by rememberSaveable { mutableStateOf(false) }
    MintHost {
        StatsScreen(
            state = state,
            onEvent = onEvent,
            onOpenLeaderboard = onOpenLeaderboard,
            onOpenRecap = { recapOpen = true },
            onBack = onBack,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
        )
    }
    if (recapOpen) {
        val context = LocalContext.current
        MintHost {
            YearRecapDialog(
                recap = state.recap,
                onClose = { recapOpen = false },
                onShare = { text ->
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, null))
                },
                animate = !rememberReduceMotion(),
            )
        }
    }
}

/** A reading time as the app writes it everywhere: 3h 41m. */
internal fun durationText(ms: Long): String = ReadingTime.format(ms)
