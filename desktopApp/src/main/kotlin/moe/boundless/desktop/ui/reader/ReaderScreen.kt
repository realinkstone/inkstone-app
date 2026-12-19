package moe.boundless.desktop.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.platform.SleepGuard
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderViewModel
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.WindowPlan
import org.koin.core.Koin
import org.koin.core.parameter.parametersOf

/**
 * The state holders of the readers that are open. A page pushed over the reader (the Reading settings, the comments) takes the reader
 * out of the composition, and the reader that comes back is the same holder, still on the chapter it had stepped to, so the history
 * is not written twice and the place is not lost. A reader that is closed, or whose page left the stack by any other way, is cleared.
 */
internal class ReaderSessions(
    private val koin: Koin,
) : ViewModel() {
    private class Entry(
        val store: ViewModelStore,
        val holder: ReaderViewModel,
    )

    private val open = HashMap<Route.Reader, Entry>()

    /** The holder of the reader for [route], made on the first ask. */
    fun holder(route: Route.Reader): ReaderViewModel =
        open
            .getOrPut(route) {
                val store = ViewModelStore()
                val chapter = ChapterRef(SeriesRef(route.sourceId, route.mangaId), route.chapterId)
                val factory =
                    viewModelFactory { addInitializer(ReaderViewModel::class) { koin.get<ReaderViewModel> { parametersOf(chapter) } } }
                Entry(store, ViewModelProvider.create(store, factory)[ReaderViewModel::class])
            }.holder

    /** Clears the holder of [route]: the reader is closed. */
    fun close(route: Route.Reader) {
        open.remove(route)?.store?.clear()
    }

    override fun onCleared() {
        open.values.forEach { it.store.clear() }
        open.clear()
    }
}

/**
 * The reader for [route]: connects the state holder to the stateless [ReaderContent], turns what the holder asks for into pages (it
 * closes, the comments and the Reading settings open over it, the series replaces it), tells it when the window is in front, names the
 * window after the chapter, and holds the screen awake when the settings ask.
 */
@Composable
internal fun ReaderScreen(route: Route.Reader) {
    val koin = LocalKoin.current
    val holders = LocalHolders.current
    val navigator = LocalNavigator.current
    val sessions = remember(holders, koin) { holders.of(ReaderSessions::class, "reader-sessions") { ReaderSessions(koin) } }
    val holder = remember(sessions, route) { sessions.holder(route) }
    // Leaving the stack is closing; a page pushed over the reader leaves the route in it, and the holder lives on.
    DisposableEffect(route) { onDispose { if (route !in navigator.stack) sessions.close(route) } }
    val state by holder.state.collectAsState()
    val send: (ReaderEvent) -> Unit = remember(holder) { holder::onEvent }
    val device = remember(koin) { koin.get<ReaderDevice>() }
    val notices = LocalNotices.current
    LaunchedEffect(state.message?.id) {
        val message = state.message ?: return@LaunchedEffect
        notices(message.text)
        send(ReaderEvent.MessageShown(message.id))
    }

    // The reader is in front while its page shows and the window has the focus: reading time counts, and auto play runs.
    val focused = LocalWindowInfo.current.isWindowFocused
    val latestSend by rememberUpdatedState(send)
    DisposableEffect(focused) {
        if (focused) latestSend(ReaderEvent.ScreenStarted)
        onDispose { if (focused) latestSend(ReaderEvent.ScreenStopped) }
    }

    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        // Acknowledged first: some of these pages take the reader out of the composition.
        send(ReaderEvent.NavHandled(request.id))
        when (val destination = request.destination) {
            ReaderDestination.Close -> {
                navigator.pop()
            }

            is ReaderDestination.OpenComments -> {
                val chapter = destination.chapter
                navigator.push(Route.Comments(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId))
            }

            is ReaderDestination.ReadingSettings -> {
                navigator.push(Route.ReadingSettings(destination.kind.name))
            }

            ReaderDestination.TextReplace -> {
                navigator.push(Route.TextReplacement)
            }

            is ReaderDestination.OpenSeries -> {
                navigator.pop()
                val series = Route.Series(destination.series.sourceId, destination.series.mangaId)
                if (navigator.top != series) navigator.push(series)
            }
        }
    }

    val frame = LocalWindowFrame.current
    val title = state.title?.title
    val chapter = state.chapter?.label
    DisposableEffect(title, chapter) {
        frame.title(if (title != null && chapter != null) "$title: $chapter" else title)
        onDispose { frame.title(null) }
    }
    val awake = WindowPlan.of(state, device)?.keepAwake == true
    DisposableEffect(awake) {
        SleepGuard.hold(awake)
        onDispose { SleepGuard.hold(false) }
    }

    ReaderContent(state, device, frame.fullscreen, frame::toggleFullscreen, send)
}
