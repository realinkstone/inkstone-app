package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.common.ContextMenuArea
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.MenuEntry
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.library.tabs.StatsDestination
import moe.boundless.feature.library.tabs.StatsEvent
import moe.boundless.feature.library.tabs.StatsUiState
import moe.boundless.feature.library.tabs.StatsViewModel
import moe.boundless.ui.app.stats.LocalTopTitleRow

/** The Stats page: the shared Mint screen, with a right click menu on each most read title. */
@Composable
internal fun StatsScreen(
    modifier: Modifier = Modifier,
    pushed: Boolean = false,
) {
    val holder = rememberHolder<StatsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: StatsEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val notices = LocalNotices.current
    val clipboard = LocalClipboardWriter.current
    val active = pushed || navigator.top == null

    DisposableEffect(holder, active) {
        if (active) send(StatsEvent.ScreenStarted)
        onDispose { if (active) send(StatsEvent.ScreenStopped) }
    }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is StatsDestination.OpenSeries -> navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
        }
        send(StatsEvent.NavHandled(request.id))
    }
    val onCopy: (String) -> Unit = remember(clipboard, notices) { { title -> if (clipboard.write(title)) notices(TabsText.COPIED) } }
    StatsContent(state, send, onCopy, modifier, onBack = if (pushed) ({ navigator.pop() }) else null)
}

/** The Stats page for a given [state], without a state holder, so a test draws it from a fixture. */
@Composable
internal fun StatsContent(
    state: StatsUiState,
    send: (StatsEvent) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    var recapOpen by remember { mutableStateOf(false) }
    MintHost {
        CompositionLocalProvider(
            LocalTopTitleRow provides { title, content ->
                ContextMenuArea(
                    entries = {
                        listOf(
                            MenuEntry(TabsText.ROW_OPEN) { send(StatsEvent.OpenTitle(title.series)) },
                            MenuEntry(TabsText.ROW_COPY) { onCopy(title.title) },
                        )
                    },
                ) { content() }
            },
        ) {
            moe.boundless.ui.app.stats.StatsScreen(
                state = state,
                onEvent = send,
                onOpenLeaderboard = null,
                onOpenRecap = { recapOpen = true },
                modifier = modifier,
                onBack = onBack,
                contentPadding = PaddingValues(top = 28.dp, bottom = 32.dp),
                animate = !LocalReduceMotion.current,
            )
        }
    }
    if (recapOpen) {
        MintHost {
            val copy = moe.boundless.ui.app.LocalCopyText.current
            moe.boundless.ui.app.recap.YearRecapDialog(
                recap = state.recap,
                onClose = { recapOpen = false },
                onShare = copy,
                animate = !LocalReduceMotion.current,
            )
        }
    }
}
