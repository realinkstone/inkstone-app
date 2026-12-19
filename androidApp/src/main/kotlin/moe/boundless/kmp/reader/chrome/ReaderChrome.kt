package moe.boundless.kmp.reader.chrome

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderLabels
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.comic.input.AutoPlayMenus
import moe.boundless.feature.reader.comic.input.FloatingButtons
import moe.boundless.feature.reader.novel.viewport.NovelLabels
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.reader.MintArrivalCard
import moe.boundless.ui.app.reader.MintAutoPlayMenu
import moe.boundless.ui.app.reader.MintFloatingButtons
import moe.boundless.ui.app.reader.MintInfoBar
import moe.boundless.ui.app.reader.MintReadAloudBar
import moe.boundless.ui.app.reader.MintReaderToast
import moe.boundless.ui.app.reader.MintStatusFooter
import moe.boundless.ui.app.reader.MintTranslationMenu
import moe.boundless.ui.app.reader.ReaderInfoLine
import moe.boundless.ui.app.reader.ReaderInfoLines
import moe.boundless.ui.app.reader.barVisible

/**
 * The reader's controls (design 17.8): the top edge, the dock, the rail along the right edge, the floating buttons, the toast, and
 * while the controls are hidden the information bar of a comic and the status footer of a novel. It is the same for both readers; the
 * state decides what differs. It never takes a touch the renderer needs: only the controls themselves are hit targets, and a tap on
 * the page goes to the renderer, which asks the holder to toggle the chrome through the middle tap zone.
 *
 * The close button shows in every phase, as the way out of a screen that failed; the capsule and the dock appear once the reader is
 * open on a chapter. The state screens (MintReaderState) are drawn under this and are the way to try again.
 */
@Composable
internal fun ReaderChrome(
    state: ReaderUiState,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val deps = rememberChromeDeps()
    val appDark = isSystemInDarkTheme()
    val einkMode = if (state.kind == ReaderKind.Novel) state.novelSettings.einkMode else state.comicSettings.einkMode
    val animate = !EinkRefresh.active(einkMode, deps.device.supportsEink) && !rememberReduceMotion()
    val visible = state.chrome.visible
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    // The auto play menu opens from a held floating button; the translation menu from a held Translate.
    var autoPlayOpen by remember { mutableStateOf(false) }
    var translationOpen by remember { mutableStateOf(false) }
    MintHost {
        Box(modifier.fillMaxSize()) {
            InfoLine(state, deps, insets, animate)
            MintStatusFooter(
                visible = NovelLabels.footerVisible(state),
                chapter = NovelLabels.footerChapter(state),
                position = NovelLabels.footerPosition(state),
                ink = Color(state.novelSettings.effectiveBackground(appDark).foreground).copy(alpha = FooterRules.INK_ALPHA),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = FooterRules.BOTTOM_OFFSET_DP.dp),
                animate = animate,
            )
            val floating = FloatingButtons.visible(state, deps.device)
            MintFloatingButtons(
                buttons = floating,
                autoScrolling = state.autoScroll.playing,
                showLabels = state.comicSettings.floatingButtonLabels,
                chromeVisible = visible,
                onRun = { onEvent(ReaderEvent.RunFloating(it)) },
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 14.dp, bottom = FloatingRules.BOTTOM_CLEARANCE_DP.dp),
                onHold = { button -> if (button == ReaderFloatingButton.AutoScroll) autoPlayOpen = true },
                animate = animate,
            )
            MintReaderToast(state.toast, visible, { onEvent(ReaderEvent.ToastShown(it)) }, Modifier.align(Alignment.BottomCenter), insets)
            MintArrivalCard(
                state.arrival,
                visible,
                { onEvent(ReaderEvent.ArrivalShown(it)) },
                Modifier.align(Alignment.TopCenter),
                insets,
                animate,
            )
            if (state.listen.barVisible()) {
                MintReadAloudBar(state.listen, visible, onEvent, Modifier.align(Alignment.BottomCenter), insets)
            }
            // Inkstone's own controls over the page; the engine decides which apply.
            app.inkstone.ui.app.reader.InkReaderChrome(
                state = state,
                onEvent = onEvent,
                contentPadding = insets,
                onTranslateHeld = { if (state.kind == ReaderKind.Comic) translationOpen = true },
            )
            val autoPlay = if (autoPlayOpen) AutoPlayMenus.of(state) else null
            if (autoPlay != null) {
                MintAutoPlayMenu(
                    menu = autoPlay,
                    bottomClearance =
                        (FloatingRules.BOTTOM_CLEARANCE_DP + floating.size * (FloatingRules.BUTTON_SIZE_DP + FLOATING_GAP_DP) + MENU_GAP_DP)
                            .dp,
                    onEvent = onEvent,
                    onDismiss = { autoPlayOpen = false },
                    contentPadding = insets,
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
                MintTranslationMenu(state.translation, pages, onEvent, { translationOpen = false }, insets)
            }
        }
    }
}

/** The information line of a comic while the controls are hidden, with the clock and battery kept current. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.InfoLine(
    state: ReaderUiState,
    deps: ChromeDeps,
    insets: androidx.compose.foundation.layout.PaddingValues,
    animate: Boolean,
) {
    val model = ReaderInfoLines.of(state)
    var last by remember { mutableStateOf<ReaderInfoLine?>(null) }
    if (model != null) last = model
    val shown = model ?: last ?: return
    val status by rememberInfoBarStatus(shown.showClock, shown.showBattery, deps)
    val battery = status.battery
    MintInfoBar(
        place = listOfNotNull(shown.chapterLabel, shown.progressLabel),
        time = status.time.takeIf { shown.showClock && it.isNotEmpty() },
        battery = if (shown.showBattery && battery != null) BatteryRules.label(battery.level) else null,
        split = shown.split,
        transparent = shown.transparent,
        visible = model != null,
        modifier = Modifier.align(Alignment.TopCenter),
        contentPadding = insets,
        animate = animate,
    )
}

private const val FLOATING_GAP_DP = 10
private const val MENU_GAP_DP = 12
