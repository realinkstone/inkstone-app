package app.inkstone.ios.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkText
import kotlinx.coroutines.delay
import moe.boundless.core.common.UserMessage
import moe.boundless.feature.reader.ChapterArrival
import moe.boundless.feature.reader.IncognitoChoice
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderToast
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.translation.TranslationPrompt
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

/** A short notice over the pages, above the dock while it shows. It stays a moment and then tells the holder it was seen. */
@Composable
internal fun BoxScope.ReaderToastHost(
    toast: ReaderToast?,
    chromeVisible: Boolean,
    insets: PaddingValues,
    onShown: (Long) -> Unit,
) {
    val latest by rememberUpdatedState(onShown)
    var last by remember { mutableStateOf(toast) }
    if (toast != null) last = toast
    LaunchedEffect(toast?.id) {
        val id = toast?.id ?: return@LaunchedEffect
        delay(TOAST_MILLIS)
        latest(id)
    }
    AnimatedVisibility(
        toast != null,
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = insets.calculateBottomPadding() + if (chromeVisible) DOCK_CLEARANCE else 28.dp),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        last?.let { shown -> Pill(shown.text, shown.icon?.let(::iconOf), danger = shown.icon == ReaderToastIcon.Error) }
    }
}

/** A message from the holder (a save failed, a chapter was queued), drawn like a toast and acknowledged once it has shown. */
@Composable
internal fun BoxScope.ReaderMessageHost(
    message: UserMessage?,
    chromeVisible: Boolean,
    insets: PaddingValues,
    onShown: (Long) -> Unit,
) {
    val latest by rememberUpdatedState(onShown)
    var last by remember { mutableStateOf(message) }
    if (message != null) last = message
    LaunchedEffect(message?.id) {
        val id = message?.id ?: return@LaunchedEffect
        delay(MESSAGE_MILLIS)
        latest(id)
    }
    AnimatedVisibility(
        message != null,
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = insets.calculateBottomPadding() + (if (chromeVisible) DOCK_CLEARANCE else 28.dp) + MESSAGE_LIFT),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        last?.let { shown -> Pill(shown.text, if (shown.isError) InkIcons.Close else null, danger = shown.isError) }
    }
}

/** A notice of the reader's own (saved to Photos, nothing to share), shown the same way and dropped by [onGone]. */
@Composable
internal fun BoxScope.LocalNotice(
    text: String?,
    insets: PaddingValues,
    onGone: () -> Unit,
) {
    val latest by rememberUpdatedState(onGone)
    var last by remember { mutableStateOf(text) }
    if (text != null) last = text
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        delay(TOAST_MILLIS)
        latest()
    }
    AnimatedVisibility(
        text != null,
        Modifier.align(Alignment.BottomCenter).padding(bottom = insets.calculateBottomPadding() + DOCK_CLEARANCE + MESSAGE_LIFT * 2),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        last?.let { Pill(it, null, danger = false) }
    }
}

@Composable
private fun Pill(
    text: String,
    icon: ImageVector?,
    danger: Boolean,
) {
    val c = Ink.colors
    Row(
        Modifier
            .padding(horizontal = 24.dp)
            .widthIn(max = 480.dp)
            .clip(InkShapes.Pill)
            .background(c.tile)
            .border(1.dp, if (danger) c.danger.copy(alpha = 0.5f) else c.hairline, InkShapes.Pill)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) InkIcon(icon, tint = if (danger) c.danger else c.seal, size = 18.dp)
        BasicText(text, style = InkText.action().copy(color = c.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun iconOf(icon: ReaderToastIcon): ImageVector =
    when (icon) {
        ReaderToastIcon.Chapter -> InkIcons.Chapters
        ReaderToastIcon.SkippedChapters -> InkIcons.Forward
        ReaderToastIcon.FirstChapter -> InkIcons.StepBack
        ReaderToastIcon.CaughtUp -> InkIcons.Check
        ReaderToastIcon.Rotation -> InkIcons.Refresh
        ReaderToastIcon.Download -> InkIcons.Download
        ReaderToastIcon.Error -> InkIcons.Close
        ReaderToastIcon.Translate -> InkIcons.Translate
    }

/**
 * The card that names the chapter just reached: "NOW READING" in mono, the chapter in the serif, its place in the list, and a seal bar
 * sliding from the place left to the place reached. It comes in from the side the reader went, stays, and tells the holder.
 */
@Composable
internal fun BoxScope.ArrivalCard(
    arrival: ChapterArrival?,
    chromeVisible: Boolean,
    insets: PaddingValues,
    onShown: (Long) -> Unit,
) {
    val latest by rememberUpdatedState(onShown)
    var last by remember { mutableStateOf(arrival) }
    if (arrival != null) last = arrival
    val bar = remember { Animatable(0f) }
    LaunchedEffect(arrival?.id) {
        val shown = arrival ?: return@LaunchedEffect
        bar.snapTo(shown.barFrom.toFloat())
        delay(ARRIVAL_BAR_DELAY_MILLIS)
        bar.animateTo(shown.barTo.toFloat(), tween(ARRIVAL_BAR_MILLIS))
        delay(ARRIVAL_SHOWN_MILLIS)
        latest(shown.id)
    }
    val forward = last?.forward != false
    AnimatedVisibility(
        arrival != null,
        Modifier
            .align(Alignment.TopCenter)
            .padding(top = insets.calculateTopPadding() + if (chromeVisible) TOP_CLEARANCE else 14.dp),
        enter = fadeIn() + slideInVertically { if (forward) it else -it },
        exit = fadeOut() + slideOutVertically { -it / 2 },
    ) {
        val shown = last ?: return@AnimatedVisibility
        val c = Ink.colors
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .widthIn(min = 220.dp, max = 420.dp)
                .clip(InkShapes.Card)
                .background(c.tile)
                .border(1.dp, c.hairline, InkShapes.Card)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            BasicText(shown.caption.uppercase(), style = InkText.kicker())
            Spacer(Modifier.height(4.dp))
            BasicText(shown.label, style = InkText.heading(22), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(c.hairline),
                ) {
                    Box(Modifier.fillMaxWidth(bar.value.coerceIn(0f, 1f)).fillMaxHeight().background(c.seal))
                }
                Spacer(Modifier.padding(start = 10.dp))
                BasicText(shown.place, style = InkText.kicker().copy(color = c.ink))
            }
        }
    }
}

/**
 * What stands in for the pages while there are none to show: opening, a failure with Retry, a title the rules hide, a missing source
 * or chapter, an early access countdown, an empty chapter. Nothing is drawn while the pages are up.
 */
@Composable
internal fun ReaderStateScreen(
    state: ReaderUiState,
    insets: PaddingValues,
    onEvent: (ReaderEvent) -> Unit,
) {
    val retry = { onEvent(ReaderEvent.Retry) }
    val close = { onEvent(ReaderEvent.Close) }
    when (state.phase) {
        ReaderPhase.Opening -> {
            Screen(insets, "Opening", state.title?.title ?: "")
        }

        ReaderPhase.Failed -> {
            Screen(insets, "Could not open", state.error?.message ?: "This chapter could not be opened.") {
                InkButton("Retry", retry)
                InkButton("Close", close, kind = InkButtonKind.Ghost)
            }
        }

        ReaderPhase.Blocked -> {
            Screen(
                insets,
                "Hidden",
                "This title can't be opened right now. Check your content settings and Parental Controls.",
            ) { InkButton("Close", close, kind = InkButtonKind.Ghost) }
        }

        ReaderPhase.SourceUnavailable -> {
            Screen(
                insets,
                "Source unavailable",
                "This source is not installed, is switched off, or is closed by the restricted content lock.",
            ) { InkButton("Close", close, kind = InkButtonKind.Ghost) }
        }

        ReaderPhase.ChapterMissing -> {
            Screen(insets, "Chapter missing", "This chapter is no longer listed by the source.") {
                InkButton("Open series", { onEvent(ReaderEvent.OpenSeries) })
                InkButton("Close", close, kind = InkButtonKind.Ghost)
            }
        }

        ReaderPhase.Ready -> {
            when (val body = state.body) {
                ReaderBody.Loading -> {
                    Screen(insets, "Loading", state.chapter?.label ?: "")
                }

                is ReaderBody.Failed -> {
                    Screen(insets, "Could not open", body.error.message) {
                        InkButton("Retry", retry)
                        InkButton("Close", close, kind = InkButtonKind.Ghost)
                    }
                }

                is ReaderBody.Locked -> {
                    Countdown(body.unlockAtEpochMillis, insets) { onEvent(ReaderEvent.Unlocked) }
                }

                ReaderBody.Empty -> {
                    val novel = state.kind == ReaderKind.Novel
                    Screen(insets, "Nothing here", if (novel) "This chapter has no text." else "This chapter has no pages.") {
                        InkButton("Retry", retry)
                    }
                }

                is ReaderBody.Comic, is ReaderBody.Novel -> {}
            }
        }
    }
}

@Composable
private fun Countdown(
    unlockAt: Long,
    insets: PaddingValues,
    onUnlocked: () -> Unit,
) {
    val latest by rememberUpdatedState(onUnlocked)
    val left by produceState(unlockAt - now(), unlockAt) {
        while (true) {
            value = unlockAt - now()
            if (value <= 0) break
            delay(SECOND)
        }
    }
    LaunchedEffect(left <= 0) { if (left <= 0) latest() }
    Screen(insets, "Unlocks in", timeLeft(left))
}

private fun now(): Long = (NSDate().timeIntervalSince1970 * SECOND).toLong()

private fun timeLeft(millis: Long): String {
    val seconds = (millis / SECOND).coerceAtLeast(0)
    val days = seconds / DAY
    val hours = seconds % DAY / HOUR
    val minutes = seconds % HOUR / MINUTE
    val rest = seconds % MINUTE
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m ${rest}s"
    }
}

@Composable
private fun Screen(
    insets: PaddingValues,
    kicker: String,
    text: String,
    actions: (@Composable () -> Unit)? = null,
) {
    val c = Ink.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.paper)
            .padding(insets)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(kicker.uppercase(), style = InkText.kicker())
        Spacer(Modifier.height(10.dp))
        BasicText(text, style = InkText.heading(24).copy(textAlign = TextAlign.Center))
        if (actions != null) {
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
        }
    }
}

/** A card over a dimmed reader that waits for an answer. A tap on the dimmed part is [onDismiss]. */
@Composable
internal fun ReaderDialog(
    insets: PaddingValues,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val c = Ink.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(c.scrim)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)
            .padding(insets),
        Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .clip(InkShapes.Card)
                .background(c.paper)
                .border(1.dp, c.hairline, InkShapes.Card)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

/** "Read in Incognito?", asked before a Mature or Unrestricted title opens. Dismissing it leaves the title closed. */
@Composable
internal fun IncognitoQuestion(
    label: String,
    insets: PaddingValues,
    answer: (IncognitoChoice?) -> Unit,
) {
    ReaderDialog(insets, { answer(null) }) {
        BasicText("Read in Incognito?", style = InkText.heading(24))
        BasicText("This title is $label. Incognito keeps it out of your history.", style = InkText.body())
        InkButton("Read incognito", { answer(IncognitoChoice.ReadIncognito) }, Modifier.fillMaxWidth())
        InkButton("Not this time", { answer(IncognitoChoice.NotThisTime) }, Modifier.fillMaxWidth(), kind = InkButtonKind.Ghost)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Always", { answer(IncognitoChoice.Always) }, Modifier.weight(1f), kind = InkButtonKind.Quiet)
            InkButton("Never", { answer(IncognitoChoice.Never) }, Modifier.weight(1f), kind = InkButtonKind.Quiet)
        }
    }
}

/** Live Translation's question before it downloads language packs, and the line that follows the download. */
@Composable
internal fun TranslationPromptCard(
    prompt: TranslationPrompt,
    insets: PaddingValues,
    onEvent: (ReaderEvent) -> Unit,
) {
    when (prompt) {
        is TranslationPrompt.Download -> {
            ReaderDialog(insets, { onEvent(ReaderEvent.AnswerPackPrompt(false)) }) {
                BasicText("Download language packs?", style = InkText.heading(24))
                BasicText(
                    "Translating this ${prompt.noun} needs ${prompt.names.joinToString(", ")}. They stay on this iPhone.",
                    style = InkText.body(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkButton("Not now", { onEvent(ReaderEvent.AnswerPackPrompt(false)) }, Modifier.weight(1f), kind = InkButtonKind.Ghost)
                    InkButton("Download", { onEvent(ReaderEvent.AnswerPackPrompt(true)) }, Modifier.weight(1f))
                }
            }
        }

        is TranslationPrompt.Downloading -> {
            Box(Modifier.fillMaxSize().padding(insets).padding(top = TOP_CLEARANCE), Alignment.TopCenter) { Pill(prompt.text, null, false) }
        }
    }
}

/** How far above the bottom edge a notice sits while the dock shows. */
internal val DOCK_CLEARANCE: Dp = 210.dp

/** How far below the top edge a card sits while the top controls show. */
internal val TOP_CLEARANCE: Dp = 76.dp

private val MESSAGE_LIFT = 56.dp
private const val TOAST_MILLIS = 2200L
private const val MESSAGE_MILLIS = 3200L
private const val ARRIVAL_BAR_DELAY_MILLIS = 260L
private const val ARRIVAL_BAR_MILLIS = 700
private const val ARRIVAL_SHOWN_MILLIS = 2600L
private const val SECOND = 1000L
private const val MINUTE = 60L
private const val HOUR = 3600L
private const val DAY = 86400L
