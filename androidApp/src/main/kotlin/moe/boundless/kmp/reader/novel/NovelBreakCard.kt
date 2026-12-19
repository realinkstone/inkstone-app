package moe.boundless.kmp.reader.novel

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.feature.reader.ChapterDwell
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.kmp.R
import moe.boundless.kmp.reader.common.ReaderChromeColors
import moe.boundless.kmp.ui.theme.panel

/**
 * The break at the end of a scrolling novel chapter: it sits in the room the text keeps under its last line (`NovelBreakGeometry`),
 * at the top of that room ([roomTop]), so it scrolls in with the text as the next thing in it and never covers a line. It says where
 * the reader is, drawn flat in the Mint language (the end of the chapter, the chapter that comes next, a bar filling while Auto Advance or Infinite Scroll counts down
 * to it) with Previous and Next, which open the neighbouring chapters. Pull mode has no card: the pull hint opens the chapter there.
 * [roomTop] and [reveal] are read only where they are drawn, so a scroll never recomposes the card. While a pull past the end is
 * under the finger ([pulling]) the pull hint speaks and the card steps aside.
 */
@Composable
internal fun NovelBreakCard(
    chapter: ReaderChapter?,
    navigation: ChapterNavigationSettings,
    dwell: ChapterDwell?,
    colors: ReaderChromeColors,
    reveal: () -> Float,
    roomTop: () -> Float?,
    pulling: () -> Boolean,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chapter == null || navigation.isPull) return
    // The lambdas are new on every composition; the derived state keeps reading the latest ones.
    val latestReveal by rememberUpdatedState(reveal)
    val latestPulling by rememberUpdatedState(pulling)
    val interactive by remember { derivedStateOf { latestReveal() >= INTERACTIVE_FROM && !latestPulling() } }
    val aside by animateFloatAsState(if (pulling()) 0f else 1f, tween(ASIDE_MILLIS), label = "breakAside")
    Box(modifier.fillMaxSize().padding(horizontal = SIDE), contentAlignment = Alignment.TopCenter) {
        Card(
            chapter = chapter,
            dwell = dwell,
            colors = colors,
            interactive = interactive,
            onEvent = onEvent,
            modifier =
                Modifier.graphicsLayer {
                    val top = roomTop()
                    // Under the text at the top of the room; off below the screen while the room is not on it.
                    translationY = if (top == null) OFF_SCREEN else (top.dp + ROOM_GAP).toPx()
                    alpha = if (top == null) 0f else aside
                },
        )
    }
}

// Mint: flat on the page, a hairline, a caps eyebrow, the headline large, Previous as bare text and Next as a solid ink pill.
@Composable
private fun Card(
    chapter: ReaderChapter,
    dwell: ChapterDwell?,
    colors: ReaderChromeColors,
    interactive: Boolean,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.panel.accentInk
    val counting = dwell != null && chapter.hasNext
    val next = chapter.nextLabel.orEmpty()
    val headline =
        when {
            !chapter.hasNext -> stringResource(R.string.reader_novel_break_last)
            counting -> stringResource(R.string.reader_novel_break_auto, next)
            else -> stringResource(R.string.reader_novel_break_up_next, next)
        }
    Column(
        modifier = modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(GAP),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onSurface.copy(alpha = LINE_ALPHA)))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(6.dp).background(accent))
            Text(
                stringResource(R.string.reader_novel_break_end).uppercase(),
                color = colors.onSurfaceMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.6.sp,
                maxLines = 1,
            )
        }
        Text(
            headline,
            color = colors.onSurface,
            fontSize = 24.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Black,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (counting && dwell != null) Countdown(dwell, accent, colors)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Step(
                label = stringResource(R.string.reader_novel_break_previous),
                openName = chapter.previousLabel,
                forward = false,
                enabled = chapter.hasPrevious && interactive,
                dimmed = !chapter.hasPrevious,
                colors = colors,
                onClick = { onEvent(ReaderEvent.PreviousChapter) },
            )
            Spacer(Modifier.weight(1f))
            Step(
                label = stringResource(R.string.reader_novel_break_next),
                openName = chapter.nextLabel,
                forward = true,
                enabled = chapter.hasNext && interactive,
                dimmed = !chapter.hasNext,
                colors = colors,
                onClick = { onEvent(ReaderEvent.NextChapter) },
            )
        }
    }
}

// A thin bar that fills over the countdown, restarted by each new id.
@Composable
private fun Countdown(
    dwell: ChapterDwell,
    accent: Color,
    colors: ReaderChromeColors,
) {
    val share = remember(dwell.id) { Animatable(0f) }
    LaunchedEffect(dwell.id) { share.animateTo(1f, tween(dwell.millis.toInt(), easing = LinearEasing)) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(BAR)
            .clip(RoundedCornerShape(BAR))
            .background(colors.onSurface.copy(alpha = TRACK_ALPHA))
            .drawBehind { drawRect(accent, size = Size(size.width * share.value, size.height), topLeft = Offset.Zero) },
    )
}

@Composable
private fun Step(
    label: String,
    openName: String?,
    forward: Boolean,
    enabled: Boolean,
    dimmed: Boolean,
    colors: ReaderChromeColors,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val description = stringResource(R.string.reader_novel_break_open_description, openName ?: label)
    val ink = if (forward) colors.surface.copy(alpha = 1f) else colors.onSurfaceMuted
    Row(
        modifier =
            Modifier
                .height(BUTTON_HEIGHT)
                .alpha(if (dimmed) DISABLED_ALPHA else 1f)
                .clip(CircleShape)
                .then(if (forward) Modifier.background(colors.onSurface, CircleShape) else Modifier)
                .clickable(enabled = enabled, role = Role.Button) {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onClick()
                }.semantics { contentDescription = description }
                .padding(horizontal = if (forward) 22.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!forward) Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(16.dp), tint = ink)
        Text(
            label.uppercase(),
            color = ink,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
            maxLines = 1,
        )
        if (forward) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = ink)
    }
}

private val SIDE = 16.dp
private val ROOM_GAP = 8.dp
private const val OFF_SCREEN = 100_000f
private val MAX_WIDTH = 520.dp
private val BUTTON_HEIGHT = 44.dp
private val GAP = 14.dp
private val BAR = 2.dp
private const val LINE_ALPHA = 0.14f
private const val ASIDE_MILLIS = 160
private const val INTERACTIVE_FROM = 0.6f
private const val TRACK_ALPHA = 0.14f
private const val DISABLED_ALPHA = 0.4f
