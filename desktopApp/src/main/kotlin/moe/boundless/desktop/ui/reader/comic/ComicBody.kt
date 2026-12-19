package moe.boundless.desktop.ui.reader.comic

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.boundless.core.model.reader.ChapterPullState
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.PullOrb
import moe.boundless.core.model.reader.PullToChange
import moe.boundless.desktop.reader.ReaderPageFiles
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.reader.ReaderText
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintType

/**
 * The comic body: the long strip or the pager the settings ask for, with the zoom buttons, the pull hint and the e-ink flash over it.
 * It sends the holder what the pages measure (the viewport, a decoded page, a tap, a pull) and performs the commands the holder gives.
 * A switch between the strip and the pager keeps the page that was in view.
 */
@Composable
internal fun ComicBody(
    book: ComicBook,
    settings: ComicReaderSettings,
    command: ReaderCommandRequest?,
    autoScroll: ReaderAutoScroll,
    chromeVisible: Boolean,
    resume: ResumePoint?,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val koin = LocalKoin.current
    val files = remember(koin) { koin.get<ReaderPageFiles>() }
    val device = remember(koin) { koin.get<ReaderDevice>() }
    val latest by rememberUpdatedState(onEvent)
    // The page in view is kept here, so the renderer that takes over from the other layout stands on it.
    val place = remember { arrayOfNulls<ResumePoint>(1) }
    val send: (ReaderEvent) -> Unit =
        remember {
            { event ->
                if (event is ReaderEvent.ComicViewport) place[0] = ResumePoint(event.chapterId, event.page, 0.0)
                latest(event)
            }
        }
    val theme = MaterialTheme.colorScheme
    val resolved = settings.imageBackground.resolve(theme.background.toArgb(), theme.onBackground.toArgb())
    val colors = remember(resolved) { PageColors(Color(resolved.background), Color(resolved.foreground)) }
    Box(modifier.fillMaxSize()) {
        if (settings.readingMode.isLongStrip) {
            val scope = rememberCoroutineScope()
            val strip = remember(files, device) { StripController(scope, files, device, send) }
            DisposableEffect(strip) { onDispose { strip.release() } }
            SideEffect { strip.configure(book, settings, autoScroll, chromeVisible, command, place[0] ?: resume) }
            Box(Modifier.fillMaxSize()) { StripView(strip, colors) }
            PullHint(strip.pullState, strip.pullLabel, Alignment.BottomCenter, Alignment.TopCenter)
        } else {
            val scope = rememberCoroutineScope()
            val paged = remember(files, device) { PagedController(scope, files, device, send) }
            DisposableEffect(paged) { onDispose { paged.release() } }
            SideEffect { paged.configure(book, settings, command, place[0] ?: resume) }
            Box(Modifier.fillMaxSize()) { PagedView(paged, colors) }
            val next =
                if (paged.isVertical) {
                    Alignment.BottomCenter
                } else if (paged.isReverse) {
                    Alignment.CenterStart
                } else {
                    Alignment.CenterEnd
                }
            val previous =
                if (paged.isVertical) {
                    Alignment.TopCenter
                } else if (paged.isReverse) {
                    Alignment.CenterEnd
                } else {
                    Alignment.CenterStart
                }
            PullHint(paged.pullState, paged.pullLabel, next, previous)
            if (settings.zoomButtons) {
                ZoomButtons(
                    paged.buttons,
                    chromeVisible,
                    { paged.zoomStep(true) },
                    { paged.zoomStep(false) },
                    Modifier.align(Alignment.CenterEnd),
                )
            }
        }
        FlashOverlay(command, settings)
    }
}

/** Plus and minus for the page on show, Mint discs at the trailing edge. Each dims at its limit, and the pair at half while the controls hide. */
@Composable
private fun ZoomButtons(
    state: ZoomButtonState,
    chromeVisible: Boolean,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MintHost {
        Column(
            modifier.padding(end = 14.dp).alpha(ZoomLimits.buttonAlpha(chromeVisible)),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ZoomDisc("+", ReaderText.ZOOM_IN, state.canZoomIn, onZoomIn)
            ZoomDisc("\u2212", ReaderText.ZOOM_OUT, state.canZoomOut, onZoomOut)
        }
    }
}

@Composable
private fun ZoomDisc(
    word: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(ZOOM_DISC.dp)
            .alpha(if (enabled) 1f else ZOOM_DISABLED)
            .background(MintColors.Surface, CircleShape)
            .border(1.dp, MintColors.Line, CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(word, style = MintType.button(LocalMintFonts.current).copy(color = MintColors.Bone))
    }
}

private const val ZOOM_DISC = 44
private const val ZOOM_DISABLED = 0.35f

/** The e-ink flash: the screen washes white or black for a moment when the holder asks. */
@Composable
private fun FlashOverlay(
    command: ReaderCommandRequest?,
    settings: ComicReaderSettings,
) {
    val level = remember { Animatable(0f) }
    val plan = OverlayPlan.flash(settings)
    LaunchedEffect(command?.id) {
        if (command?.command !is ReaderCommand.Flash) return@LaunchedEffect
        level.snapTo(0f)
        level.animateTo(1f, tween(plan.fadeMillis))
        delay(plan.holdMillis.toLong())
        level.animateTo(0f, tween(plan.fadeMillis))
    }
    if (level.value > 0f) Box(Modifier.fillMaxSize().alpha(level.value).background(Color(plan.argb)))
}

/**
 * The hint of a pull toward another chapter: a pill that opens from a circle as the pull grows, "Pull for Chapter 31" and then "Release
 * for Chapter 31" once letting go would open it. It sits at [next] or [previous], the edge the pull comes from.
 */
@Composable
internal fun PullHint(
    state: ChapterPullState?,
    label: String?,
    next: Alignment,
    previous: Alignment,
    modifier: Modifier = Modifier,
) {
    state ?: return
    val edge = if (state.direction == moe.boundless.core.model.reader.PullDirection.Next) next else previous
    Box(modifier.fillMaxSize().padding(36.dp), contentAlignment = edge) {
        val ink = Color.White
        Box(
            Modifier
                .width(PullOrb.width(state.progress).dp)
                .clip(CircleShape)
                .background(Color(PILL))
                .border(1.dp, ink.copy(alpha = if (state.armed) ARMED_OUTLINE else OUTLINE), CircleShape)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.alpha(PullOrb.labelOpacity(state.progress).toFloat()), horizontalAlignment = Alignment.CenterHorizontally) {
                FitLabel(PullToChange.caption(state), style = TextStyle(fontSize = 11.sp), color = ink.copy(alpha = CAPTION))
                FitLabel(
                    PullToChange.title(state, label),
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    color = ink,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private const val PILL = 0xE61C1C1E
private const val OUTLINE = 0.2f
private const val ARMED_OUTLINE = 0.7f
private const val CAPTION = 0.66f
