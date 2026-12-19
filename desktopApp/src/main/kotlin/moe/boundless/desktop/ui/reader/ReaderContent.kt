package moe.boundless.desktop.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.reader.comic.ComicBody
import moe.boundless.desktop.ui.reader.comic.ResumePoint
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.platform.ReaderDevice

/**
 * The reader as the state describes it: the pages (a comic's strip or pager, or a novel's text), the screen that stands in for them
 * while there are none, the controls over both, and the sheet in front. It is stateless: it shows [state], sends [onEvent], and asks
 * [onFullscreen] for the whole screen. Escape closes what is in front first and the reader last.
 */
@Composable
internal fun ReaderContent(
    state: ReaderUiState,
    device: ReaderDevice,
    fullscreen: Boolean,
    onFullscreen: () -> Unit,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val inFront = state.inFront()
    // Keys need a focused node under them; asked again when a sheet closes and takes its own focus with it.
    LaunchedEffect(inFront) { if (!inFront) runCatching { focus.requestFocus() } }
    ReaderSettingsShortcut { onEvent(ReaderEvent.OpenQuickSettings) }
    val latestFullscreen by rememberUpdatedState(onFullscreen)
    // Escape gives the screen back first, so the reader stays open under it; the next one closes the reader.
    BackHandler { if (leavesFullscreenFirst(state, fullscreen)) latestFullscreen() else onEvent(backEvent(state)) }
    // The pointer goes out of sight when it rests over the pages with the controls hidden, and comes back on the next move.
    val armed = !inFront && !state.chrome.visible
    val cursor = rememberIdleCursor(armed)
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .readerKeys(active = !inFront, onEvent = onEvent)
            .focusRequester(focus)
            .focusable()
            .edgeHover(onEvent)
            .idleCursor(cursor, armed),
    ) {
        Box(Modifier.fillMaxSize()) { ReaderPages(state, onEvent) }
        ReaderMintLayer(state, device, fullscreen, onFullscreen, onEvent)
    }
}

/** True when Escape leaves the full screen and nothing else: nothing is in front of the pages. */
internal fun leavesFullscreenFirst(
    state: ReaderUiState,
    fullscreen: Boolean,
): Boolean = fullscreen && !state.inFront()

/** What Escape and the back button do: the offer is declined, any other sheet is closed, and with none open the reader closes. */
internal fun backEvent(state: ReaderUiState): ReaderEvent =
    when {
        state.incognitoAsk != null -> ReaderEvent.AnswerIncognitoAsk(null)
        state.translation.prompt != null -> ReaderEvent.AnswerPackPrompt(download = false)
        state.sheet == null -> ReaderEvent.Close
        state.sheet == ReaderSheet.SelectionOffer -> ReaderEvent.DeclineSelectionOffer
        else -> ReaderEvent.CloseSheet
    }

// The pages of the chapter on screen, or nothing while a state screen stands in for them.
@Composable
private fun ReaderPages(
    state: ReaderUiState,
    onEvent: (ReaderEvent) -> Unit,
) {
    if (state.phase != ReaderPhase.Ready) return
    when (val body = state.body) {
        is ReaderBody.Comic -> {
            // The place the reader was at when the pages appeared: a reader that came back from a page pushed over it stands where it stood.
            val resume = remember { ResumePoint(state.chapter?.id, state.progress.page, state.progress.fraction) }
            ComicBody(
                book = body.book,
                settings = state.comicSettings,
                command = state.command,
                autoScroll = state.autoScroll,
                chromeVisible = state.chrome.visible,
                resume = resume,
                onEvent = onEvent,
            )
        }

        else -> {
            // No pages: a state screen stands in for them.
        }
    }
}

// The pointer in the top band or the bottom band shows the controls and holds them there, as the Mac reader does; leaving the band
// lets them go.
internal fun Modifier.edgeHover(onEvent: (ReaderEvent) -> Unit): Modifier =
    pointerInput(onEvent) {
        val top = TOP_BAND.dp.toPx()
        val bottom = BOTTOM_BAND.dp.toPx()
        var inEdge = false
        awaitPointerEventScope {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.first()
                val now = change.position.y < top || change.position.y > size.height - bottom
                if (now != inEdge) {
                    inEdge = now
                    onEvent(ReaderEvent.HoverEdge(now))
                }
            }
        }
    }

/** While it is in the composition, Ctrl+Comma runs [onOpen]: the reader puts it in so the key opens the quick settings. */
@Composable
internal fun ReaderSettingsShortcut(onOpen: () -> Unit) {
    val shortcuts = LocalShortcuts.current
    val open by rememberUpdatedState(onOpen)
    LaunchedEffect(shortcuts) { shortcuts.events.collect { if (it == Shortcut.ReaderSettings) open() } }
}

private const val TOP_BAND = 56
private const val BOTTOM_BAND = 132
