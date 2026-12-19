package moe.boundless.desktop.ui.reader.novel

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.platform.SleepGuard
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.isAltGraph
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.reader.ReaderMintLayer
import moe.boundless.desktop.ui.reader.backEvent
import moe.boundless.desktop.ui.reader.idleCursor
import moe.boundless.desktop.ui.reader.inFront
import moe.boundless.desktop.ui.reader.leavesFullscreenFirst
import moe.boundless.desktop.ui.reader.rememberIdleCursor
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.ReaderViewModel
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKey
import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.kmp.ui.theme.panel

/**
 * The reader of a novel chapter: connects [holder], the one the reader host opened for the chapter, to the stateless
 * [NovelReaderScreen], turns what the holder asks for into pages, and shows its notices. The holder is cleared by the host when the
 * page leaves the stack, which writes the last progress.
 */
@Composable
internal fun NovelReaderPage(holder: ReaderViewModel) {
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: ReaderEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val notices = LocalNotices.current
    val shortcuts = LocalShortcuts.current
    val koin = LocalKoin.current
    val device = remember(koin) { koin.get<ReaderDevice>() }
    val frame = LocalWindowFrame.current
    val title = state.title?.title
    val chapterLabel = state.chapter?.label
    DisposableEffect(title, chapterLabel) {
        frame.title(if (title != null && chapterLabel != null) "$title: $chapterLabel" else title)
        onDispose { frame.title(null) }
    }
    val awake = WindowPlan.of(state, device)?.keepAwake == true
    DisposableEffect(awake) {
        SleepGuard.hold(awake)
        onDispose { SleepGuard.hold(false) }
    }

    // In front while the page shows and the window has the focus, as the comic reader: auto play pauses when the window loses it.
    val focused = LocalWindowInfo.current.isWindowFocused
    DisposableEffect(holder, focused) {
        if (focused) send(ReaderEvent.ScreenStarted)
        onDispose { if (focused) send(ReaderEvent.ScreenStopped) }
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
                navigator.push(
                    Route.Comments(destination.chapter.series.sourceId, destination.chapter.series.mangaId, destination.chapter.chapterId),
                )
            }

            is ReaderDestination.ReadingSettings -> {
                navigator.push(Route.ReadingSettings(destination.kind.name))
            }

            ReaderDestination.TextReplace -> {
                navigator.push(Route.TextReplacement)
            }

            is ReaderDestination.OpenSeries -> {
                navigator.pop()
                val below = navigator.top
                val same =
                    below is Route.Series && below.sourceId == destination.series.sourceId && below.mangaId == destination.series.mangaId
                if (!same) navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            }
        }
    }
    LaunchedEffect(state.message?.id) {
        val message = state.message ?: return@LaunchedEffect
        notices(message.text)
        send(ReaderEvent.MessageShown(message.id))
    }
    LaunchedEffect(shortcuts) {
        shortcuts.events.collect {
            when (it) {
                Shortcut.Find -> send(ReaderEvent.OpenFind)
                Shortcut.Refresh -> send(ReaderEvent.ReloadChapter)
                Shortcut.ReaderSettings -> send(ReaderEvent.OpenQuickSettings)
                else -> Unit
            }
        }
    }
    NovelReaderScreen(state, device, frame.fullscreen, frame::toggleFullscreen, send, Modifier.fillMaxSize())
}

/** The reader on screen: the page, the Mint layer over it, the keys and the way back. Stateless: it shows [state] and sends [onEvent]. */
@Composable
internal fun NovelReaderScreen(
    state: ReaderUiState,
    device: ReaderDevice,
    fullscreen: Boolean,
    onFullscreen: () -> Unit,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.panel.isDark
    val look = remember(state.novelSettings, dark) { NovelLook.of(state.novelSettings, dark) }
    val focus = remember { FocusRequester() }
    val inFront = state.inFront()
    val latest by rememberUpdatedState(onEvent)
    val latestFullscreen by rememberUpdatedState(onFullscreen)
    // Keys need a focused node under them; asked again when a sheet closes and takes its own focus with it.
    LaunchedEffect(inFront) { if (!inFront) focus.requestFocus() }
    // Escape gives the screen back first, so the reader stays open under it; the next one closes the reader.
    BackHandler { if (leavesFullscreenFirst(state, fullscreen)) latestFullscreen() else latest(backEvent(state)) }

    // The pointer goes out of sight when it rests over the text with the controls hidden, as in the comic reader.
    val armed = !inFront && !state.chrome.visible
    val cursor = rememberIdleCursor(armed)
    Box(
        modifier
            .fillMaxSize()
            .background(look.page)
            .onPreviewKeyEvent { event -> !inFront && handleKey(event, latest) }
            .focusRequester(focus)
            .focusable()
            .idleCursor(cursor, armed),
    ) {
        val body = state.body
        if (state.phase == ReaderPhase.Ready && body is ReaderBody.Novel) {
            // A new chapter starts from a clean list, selection and page, not from where the one before was left.
            key(body.text.chapterId) { NovelContent(state, body.text, look, onEvent) }
        }
        ReaderMintLayer(state, device, fullscreen, onFullscreen, onEvent)
    }
}

// Maps a key press to the holder's key. The holder decides what it does; only keys the reader answers to are taken.
private fun handleKey(
    event: KeyEvent,
    send: (ReaderEvent) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    // AltGr is Ctrl and Alt on some layouts and types characters: never a reader key.
    if (event.isAltPressed || event.isAltGraph()) return false
    val ctrl = HostOs.command(event.isCtrlPressed, event.isMetaPressed)
    if (ctrl) {
        return when (event.key) {
            Key.B -> true.also { send(ReaderEvent.ToggleBookmark) }
            Key.Equals, Key.Plus, Key.NumPadAdd -> true.also { send(ReaderEvent.StepFontSize(increase = true)) }
            Key.Minus, Key.NumPadSubtract -> true.also { send(ReaderEvent.StepFontSize(increase = false)) }
            else -> false
        }
    }
    val key =
        when (event.key) {
            Key.DirectionLeft -> ReaderKey.ArrowLeft
            Key.DirectionRight -> ReaderKey.ArrowRight
            Key.DirectionUp -> ReaderKey.ArrowUp
            Key.DirectionDown -> ReaderKey.ArrowDown
            Key.Spacebar -> ReaderKey.Space
            Key.PageUp -> ReaderKey.PageUp
            Key.PageDown -> ReaderKey.PageDown
            Key.MoveHome -> ReaderKey.Home
            Key.MoveEnd -> ReaderKey.End
            Key.Enter, Key.NumPadEnter -> ReaderKey.Enter
            else -> return false
        }
    send(ReaderEvent.Key(KeyPress(key, shift = event.isShiftPressed)))
    return true
}
