package moe.boundless.desktop.ui.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.reader.InkReaderChrome
import kotlinx.coroutines.delay
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.reader.sheets.ReaderSheets
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.comic.input.AutoPlayMenus
import moe.boundless.feature.reader.comic.input.FloatingButtons
import moe.boundless.feature.reader.novel.viewport.NovelLabels
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.reader.MintArrivalCard
import moe.boundless.ui.app.reader.MintAutoPlayMenu
import moe.boundless.ui.app.reader.MintFloatingButtons
import moe.boundless.ui.app.reader.MintIncognitoAsk
import moe.boundless.ui.app.reader.MintInfoBar
import moe.boundless.ui.app.reader.MintReadAloudBar
import moe.boundless.ui.app.reader.MintReaderState
import moe.boundless.ui.app.reader.MintReaderToast
import moe.boundless.ui.app.reader.MintStatusFooter
import moe.boundless.ui.app.reader.MintTranslationMenu
import moe.boundless.ui.app.reader.MintTranslationPrompt
import moe.boundless.ui.app.reader.ReaderInfoLine
import moe.boundless.ui.app.reader.ReaderInfoLines
import moe.boundless.ui.app.reader.barVisible
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Everything the reader draws over its pages, in Mint, for the comic and the novel alike: the state screens, the information line and
 * the foot of a novel, the controls (with the full screen switch as the last tool), the pinned buttons, the toast, the arrival card,
 * the read aloud bar, the auto play and translation menus, the sheets, the editors and the questions. Only the controls themselves
 * take the pointer: a click on the page goes to the renderer, which asks the holder to show or hide the controls.
 */
@Composable
internal fun ReaderMintLayer(
    state: ReaderUiState,
    device: ReaderDevice,
    fullscreen: Boolean,
    onFullscreen: () -> Unit,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val animate = !LocalReduceMotion.current
    val visible = state.chrome.visible
    // The auto play menu opens from a held floating button; the translation menu from a held Translate.
    var autoPlayOpen by remember { mutableStateOf(false) }
    var translationOpen by remember { mutableStateOf(false) }
    // After a page has been shown, a chapter change is carried by the old page leaving, so the loading screen waits to show.
    var hadPage by remember { mutableStateOf(false) }
    HoldChromeWhileInFront(state.inFront(), onEvent)
    val onPage = state.body is ReaderBody.Comic || state.body is ReaderBody.Novel
    LaunchedEffect(onPage) { if (onPage) hadPage = true }
    MintHost {
        Box(modifier.fillMaxSize()) {
            MintReaderState(state = state, onEvent = onEvent, deferLoading = hadPage, reduceMotion = !animate)
            InfoLine(state, animate)
            MintStatusFooter(
                visible = NovelLabels.footerVisible(state),
                chapter = NovelLabels.footerChapter(state),
                position = NovelLabels.footerPosition(state),
                ink = Color(state.novelSettings.effectiveBackground(MaterialTheme.panel.isDark).foreground).copy(alpha = FOOTER_INK),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = FOOTER_BOTTOM.dp),
                animate = animate,
            )
            val floating = FloatingButtons.visible(state, device)
            MintFloatingButtons(
                buttons = floating,
                autoScrolling = state.autoScroll.playing,
                showLabels = state.comicSettings.floatingButtonLabels,
                chromeVisible = visible,
                onRun = { onEvent(ReaderEvent.RunFloating(it)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = FLOATING_CLEARANCE.dp),
                onHold = { button -> if (button == ReaderFloatingButton.AutoScroll) autoPlayOpen = true },
                animate = animate,
            )
            MintReaderToast(state.toast, visible, { onEvent(ReaderEvent.ToastShown(it)) }, Modifier.align(Alignment.BottomCenter))
            MintArrivalCard(
                state.arrival,
                visible,
                { onEvent(ReaderEvent.ArrivalShown(it)) },
                Modifier.align(Alignment.TopCenter),
                animate = animate,
            )
            if (state.listen.barVisible()) MintReadAloudBar(state.listen, visible, onEvent, Modifier.align(Alignment.BottomCenter))
            // Inkstone's own controls over the page, with a full screen tool for the window.
            InkReaderChrome(
                state = state,
                onEvent = onEvent,
                contentPadding = PaddingValues(0.dp),
                onTranslateHeld = { if (state.kind == ReaderKind.Comic) translationOpen = true },
                fullscreen = fullscreen,
                onFullscreen = onFullscreen,
            )
            val autoPlay = if (autoPlayOpen) AutoPlayMenus.of(state) else null
            if (autoPlay != null) {
                MintAutoPlayMenu(
                    menu = autoPlay,
                    bottomClearance = (FLOATING_CLEARANCE + floating.size * (BUTTON_SIZE + FLOATING_GAP) + MENU_GAP).dp,
                    onEvent = onEvent,
                    onDismiss = { autoPlayOpen = false },
                )
            }
            if (translationOpen && state.kind == ReaderKind.Comic) {
                val pages =
                    (state.body as? ReaderBody.Comic)
                        ?.book
                        ?.chapters
                        ?.firstOrNull()
                        ?.pages
                        ?.size ?: 0
                MintTranslationMenu(state.translation, pages, onEvent, { translationOpen = false })
            }
            ReaderSheets(state, onEvent, animate)
            state.incognitoAsk?.let { MintIncognitoAsk(it, onEvent, animate) }
            state.translation.prompt?.let { MintTranslationPrompt(it, onEvent, animate) }
        }
    }
}

/** True while a sheet, a question or a prompt stands in front of the pages, which then do not take the keys. */
internal fun ReaderUiState.inFront(): Boolean = sheet != null || incognitoAsk != null || translation.prompt != null

// The controls do not hide under a sheet or a question.
@Composable
private fun HoldChromeWhileInFront(
    inFront: Boolean,
    onEvent: (ReaderEvent) -> Unit,
) {
    val latest by rememberUpdatedState(onEvent)
    DisposableEffect(inFront) {
        if (inFront) latest(ReaderEvent.HoldChrome(held = true))
        onDispose { if (inFront) latest(ReaderEvent.HoldChrome(held = false)) }
    }
}

/** The information line of a comic while the controls are hidden, with the clock kept current. There is no battery on the desktop. */
@Composable
private fun BoxScope.InfoLine(
    state: ReaderUiState,
    animate: Boolean,
) {
    val model = ReaderInfoLines.of(state)
    var last by remember { mutableStateOf<ReaderInfoLine?>(null) }
    if (model != null) last = model
    val shown = model ?: last ?: return
    val clock by produceState("", shown.showClock) {
        while (shown.showClock) {
            value = LocalTime.now().format(CLOCK)
            delay(CLOCK_TICK_MILLIS)
        }
    }
    MintInfoBar(
        place = listOfNotNull(shown.chapterLabel, shown.progressLabel),
        time = clock.takeIf { shown.showClock && it.isNotEmpty() },
        battery = null,
        split = shown.split,
        transparent = shown.transparent,
        visible = model != null,
        modifier = Modifier.align(Alignment.TopCenter),
        animate = animate,
    )
}

private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private const val CLOCK_TICK_MILLIS = 20_000L
private const val FOOTER_INK = 0.55f
private const val FOOTER_BOTTOM = 8
private const val FLOATING_CLEARANCE = 140
private const val BUTTON_SIZE = 46
private const val FLOATING_GAP = 10
private const val MENU_GAP = 12
