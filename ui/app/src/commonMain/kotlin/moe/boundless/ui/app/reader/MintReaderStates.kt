package moe.boundless.ui.app.reader

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.rstate_blocked
import moe.boundless.ui.app.resources.rstate_blocked_eyebrow
import moe.boundless.ui.app.resources.rstate_close
import moe.boundless.ui.app.resources.rstate_empty_comic
import moe.boundless.ui.app.resources.rstate_empty_eyebrow
import moe.boundless.ui.app.resources.rstate_empty_novel
import moe.boundless.ui.app.resources.rstate_failed
import moe.boundless.ui.app.resources.rstate_failed_eyebrow
import moe.boundless.ui.app.resources.rstate_loading
import moe.boundless.ui.app.resources.rstate_locked
import moe.boundless.ui.app.resources.rstate_missing
import moe.boundless.ui.app.resources.rstate_missing_eyebrow
import moe.boundless.ui.app.resources.rstate_open_series
import moe.boundless.ui.app.resources.rstate_opening
import moe.boundless.ui.app.resources.rstate_retry
import moe.boundless.ui.app.resources.rstate_unavailable
import moe.boundless.ui.app.resources.rstate_unavailable_eyebrow
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** The reader screens that are not pages. A comic or a novel body is not one: the renderer draws it. */
public sealed interface ReaderStateScreen {
    public data object Opening : ReaderStateScreen

    public data class Failed(
        val error: ScreenError?,
    ) : ReaderStateScreen

    public data object Blocked : ReaderStateScreen

    public data object SourceUnavailable : ReaderStateScreen

    public data object ChapterMissing : ReaderStateScreen

    public data object BodyLoading : ReaderStateScreen

    public data class BodyFailed(
        val error: ScreenError,
    ) : ReaderStateScreen

    public data class Locked(
        val unlockAtMillis: Long,
    ) : ReaderStateScreen

    public data class Empty(
        val novel: Boolean,
    ) : ReaderStateScreen

    public companion object {
        /** The screen for [state], or null while a comic or a novel is on screen. */
        public fun of(state: ReaderUiState): ReaderStateScreen? =
            when (state.phase) {
                ReaderPhase.Opening -> {
                    Opening
                }

                ReaderPhase.Failed -> {
                    Failed(state.error)
                }

                ReaderPhase.Blocked -> {
                    Blocked
                }

                ReaderPhase.SourceUnavailable -> {
                    SourceUnavailable
                }

                ReaderPhase.ChapterMissing -> {
                    ChapterMissing
                }

                ReaderPhase.Ready -> {
                    when (val body = state.body) {
                        ReaderBody.Loading -> BodyLoading
                        is ReaderBody.Failed -> BodyFailed(body.error)
                        is ReaderBody.Locked -> Locked(body.unlockAtEpochMillis)
                        ReaderBody.Empty -> Empty(novel = state.kind == ReaderKind.Novel)
                        is ReaderBody.Comic, is ReaderBody.Novel -> null
                    }
                }
            }
    }
}

/** The locked chapter's countdown text and timing. */
public object ReaderCountdown {
    private const val SECOND = 1000L
    private const val MINUTE = 60 * SECOND
    private const val HOUR = 60 * MINUTE

    public fun remaining(
        unlockAtMillis: Long,
        nowMillis: Long,
    ): Long = (unlockAtMillis - nowMillis).coerceAtLeast(0L)

    /** `2h 5m 9s`, `5m 9s` or `9s`. */
    public fun format(remainingMillis: Long): String {
        val left = remainingMillis.coerceAtLeast(0L)
        val hours = left / HOUR
        val minutes = left / MINUTE % 60
        val seconds = left / SECOND % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m ${seconds}s"
            minutes > 0 -> "${minutes}m ${seconds}s"
            else -> "${seconds}s"
        }
    }

    /** The wait to the next whole second of the time left. */
    public fun nextTickMillis(remainingMillis: Long): Long {
        val toBoundary = remainingMillis % SECOND
        return if (toBoundary > 0) toBoundary else SECOND
    }

    /** Only a countdown that started with time left sends Unlocked, so a reload that comes back locked cannot loop. */
    public fun sendsUnlocked(initialRemainingMillis: Long): Boolean = initialRemainingMillis > 0
}

/** Test tags of the state screens. */
public object ReaderStateTags {
    public const val OPENING: String = "reader_state_opening"
    public const val LOADING: String = "reader_state_loading"
    public const val FAILED: String = "reader_state_failed"
    public const val BLOCKED: String = "reader_state_blocked"
    public const val UNAVAILABLE: String = "reader_state_source_unavailable"
    public const val MISSING: String = "reader_state_chapter_missing"
    public const val BODY_FAILED: String = "reader_state_body_failed"
    public const val LOCKED: String = "reader_state_locked"
    public const val EMPTY: String = "reader_state_empty"
    public const val RETRY: String = "reader_state_retry"
    public const val OPEN_SERIES: String = "reader_state_open_series"
    public const val CLOSE: String = "reader_state_close"
}

/** The page colour and its ink: a novel's own page, a comic's image background, Mint before the kind is known. */
internal fun pageOf(
    state: ReaderUiState,
    appDark: Boolean,
): Pair<Color, Color> {
    val page = MintColors.Page.toArgbInt()
    val bone = MintColors.Bone.toArgbInt()
    return when (state.kind) {
        ReaderKind.Novel -> {
            state.novelSettings.effectiveBackground(appDark).let { Color(it.background) to Color(it.foreground) }
        }

        ReaderKind.Comic -> {
            state.comicSettings.imageBackground
                .resolve(page, bone)
                .let { Color(it.background) to Color(it.foreground) }
        }

        null -> {
            MintColors.Page to MintColors.Bone
        }
    }
}

private fun Color.toArgbInt(): Int =
    ((alpha * 255f).toInt() shl 24) or ((red * 255f).toInt() shl 16) or ((green * 255f).toInt() shl 8) or (blue * 255f).toInt()

/**
 * The reader's screens that are not pages, in Mint: opening and loading (the cover, a breathing accent hairline, the name), the
 * problems (a mono eyebrow, the sentence, Retry, Open Series or Close) and the early access countdown. Drawn on the page colour so
 * the chapter that follows does not flash; nothing at all while a comic or a novel is on screen.
 */
@Composable
public fun MintReaderState(
    state: ReaderUiState,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
    deferLoading: Boolean = false,
    reduceMotion: Boolean = false,
) {
    val screen = ReaderStateScreen.of(state) ?: return
    // After a page has been shown, a chapter change that is ready in a moment never flashes the loading screen.
    if (screen == ReaderStateScreen.BodyLoading && deferLoading) {
        var due by remember(state.chapter?.id) { mutableStateOf(false) }
        LaunchedEffect(state.chapter?.id) {
            delay(LOADING_DEFER_MS)
            due = true
        }
        if (!due) return
    }
    val appDark = isSystemInDarkTheme()
    val (background, ink) =
        remember(
            state.kind,
            state.comicSettings.imageBackground,
            state.novelSettings,
            appDark,
        ) { pageOf(state, appDark) }
    Box(modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
        when (screen) {
            ReaderStateScreen.Opening -> {
                Waiting(
                    state.title?.cover,
                    state.title?.coverBlurred == true,
                    stringResource(Res.string.rstate_opening),
                    state.title?.title,
                    ink,
                    reduceMotion,
                    Modifier.testTag(ReaderStateTags.OPENING),
                )
            }

            ReaderStateScreen.BodyLoading -> {
                Waiting(
                    state.title?.cover,
                    state.title?.coverBlurred == true,
                    stringResource(Res.string.rstate_loading),
                    state.chapter?.label,
                    ink,
                    reduceMotion,
                    Modifier.testTag(ReaderStateTags.LOADING),
                )
            }

            is ReaderStateScreen.Failed -> {
                Problem(
                    ReaderStateTags.FAILED,
                    stringResource(Res.string.rstate_failed_eyebrow),
                    screen.error?.message ?: stringResource(Res.string.rstate_failed),
                    ink,
                    retry = { onEvent(ReaderEvent.Retry) },
                    close = { onEvent(ReaderEvent.Close) },
                )
            }

            ReaderStateScreen.Blocked -> {
                Problem(
                    ReaderStateTags.BLOCKED,
                    stringResource(Res.string.rstate_blocked_eyebrow),
                    stringResource(Res.string.rstate_blocked),
                    ink,
                    close = { onEvent(ReaderEvent.Close) },
                )
            }

            ReaderStateScreen.SourceUnavailable -> {
                Problem(
                    ReaderStateTags.UNAVAILABLE,
                    stringResource(Res.string.rstate_unavailable_eyebrow),
                    stringResource(Res.string.rstate_unavailable),
                    ink,
                    close = { onEvent(ReaderEvent.Close) },
                )
            }

            ReaderStateScreen.ChapterMissing -> {
                Problem(
                    ReaderStateTags.MISSING,
                    stringResource(Res.string.rstate_missing_eyebrow),
                    stringResource(Res.string.rstate_missing),
                    ink,
                    openSeries = { onEvent(ReaderEvent.OpenSeries) },
                    close = { onEvent(ReaderEvent.Close) },
                )
            }

            is ReaderStateScreen.BodyFailed -> {
                Problem(
                    ReaderStateTags.BODY_FAILED,
                    stringResource(Res.string.rstate_failed_eyebrow),
                    screen.error.message,
                    ink,
                    retry = { onEvent(ReaderEvent.Retry) },
                )
            }

            is ReaderStateScreen.Locked -> {
                Countdown(screen.unlockAtMillis, ink) { onEvent(ReaderEvent.Unlocked) }
            }

            is ReaderStateScreen.Empty -> {
                Problem(
                    ReaderStateTags.EMPTY,
                    stringResource(Res.string.rstate_empty_eyebrow),
                    stringResource(if (screen.novel) Res.string.rstate_empty_novel else Res.string.rstate_empty_comic),
                    ink,
                    retry = { onEvent(ReaderEvent.Retry) },
                )
            }
        }
    }
}

/** A chapter on its way: the cover if there is one, a breathing accent hairline, a mono [eyebrow] and the [name]. */
@Composable
public fun MintReaderWaiting(
    eyebrow: String,
    name: String?,
    ink: Color,
    modifier: Modifier = Modifier,
    cover: moe.boundless.core.images.ImageRef? = null,
    coverBlurred: Boolean = false,
    reduceMotion: Boolean = false,
) {
    Waiting(cover, coverBlurred, eyebrow, name, ink, reduceMotion, modifier)
}

@Composable
private fun Waiting(
    cover: moe.boundless.core.images.ImageRef?,
    coverBlurred: Boolean,
    eyebrow: String,
    name: String?,
    ink: Color,
    reduceMotion: Boolean,
    modifier: Modifier,
) {
    val fonts = LocalMintFonts.current
    val described = listOfNotNull(eyebrow, name).joinToString(". ")
    Column(
        modifier.padding(horizontal = 40.dp).semantics(mergeDescendants = true) { contentDescription = described },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (cover != null) {
            Box(Modifier.size(COVER_W, COVER_H).clip(RoundedCornerShape(6.dp))) {
                LocalCover.current(cover, coverBlurred, Modifier.size(COVER_W, COVER_H))
            }
            Spacer(Modifier.height(28.dp))
        }
        Breathing(reduceMotion)
        Spacer(Modifier.height(16.dp))
        BasicText(eyebrow.mintCaps(), style = MintType.label(fonts).copy(color = ink.copy(alpha = DIM_ALPHA), letterSpacing = 1.6.sp))
        if (name != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                name,
                Modifier.widthIn(max = 320.dp),
                style = MintType.title(fonts).copy(color = ink, textAlign = TextAlign.Center),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A hairline with a short accent stretch that breathes along it; still under Reduce Motion. */
@Composable
private fun Breathing(reduceMotion: Boolean) {
    val accent = LocalMintAccent.current
    val sweep by rememberInfiniteTransition().animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(SWEEP_MS, easing = MintMotion.Ease), RepeatMode.Reverse),
    )
    val at = if (reduceMotion) 0.5f else sweep
    Canvas(Modifier.width(96.dp).height(2.dp)) {
        val stretch = size.width * STRETCH
        drawRect(MintColors.Line)
        drawRect(accent, Offset((size.width - stretch) * at, 0f), Size(stretch, size.height))
    }
}

@Composable
private fun Problem(
    tag: String,
    eyebrow: String,
    message: String,
    ink: Color,
    retry: (() -> Unit)? = null,
    openSeries: (() -> Unit)? = null,
    close: (() -> Unit)? = null,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.testTag(tag).padding(horizontal = 40.dp).widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(
            eyebrow.mintCaps(),
            style = MintType.label(fonts).copy(color = LocalMintAccent.current, letterSpacing = 1.6.sp),
        )
        Spacer(Modifier.height(12.dp))
        BasicText(message, style = MintType.body(fonts).copy(color = ink.copy(alpha = BODY_ALPHA), textAlign = TextAlign.Center))
        if (retry != null || openSeries != null || close != null) {
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                if (retry != null) StateAction(stringResource(Res.string.rstate_retry), ReaderStateTags.RETRY, ink, true, retry)
                if (openSeries != null) {
                    StateAction(stringResource(Res.string.rstate_open_series), ReaderStateTags.OPEN_SERIES, ink, true, openSeries)
                }
                if (close != null) StateAction(stringResource(Res.string.rstate_close), ReaderStateTags.CLOSE, ink, false, close)
            }
        }
    }
}

@Composable
private fun StateAction(
    text: String,
    tag: String,
    ink: Color,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val color = if (primary) LocalMintAccent.current else ink.copy(alpha = DIM_ALPHA)
    BasicText(
        text.mintCaps(),
        Modifier.testTag(tag).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        style = MintType.button(LocalMintFonts.current).copy(color = color, letterSpacing = 1.2.sp, fontSize = 13.sp),
    )
}

@Composable
private fun Countdown(
    unlockAtMillis: Long,
    ink: Color,
    onUnlocked: () -> Unit,
) {
    val fonts = LocalMintFonts.current

    fun now(): Long = Clock.System.now().toEpochMilliseconds()
    var current by remember(unlockAtMillis) { mutableLongStateOf(now()) }
    val latest by rememberUpdatedState(onUnlocked)
    LaunchedEffect(unlockAtMillis) {
        val fires = ReaderCountdown.sendsUnlocked(unlockAtMillis - now())
        while (true) {
            current = now()
            val left = unlockAtMillis - current
            if (left <= 0) break
            delay(ReaderCountdown.nextTickMillis(left))
        }
        if (fires) latest()
    }
    val text = ReaderCountdown.format(ReaderCountdown.remaining(unlockAtMillis, current))
    val label = stringResource(Res.string.rstate_locked)
    Column(
        Modifier.testTag(ReaderStateTags.LOCKED).semantics(mergeDescendants = true) { contentDescription = "$label $text" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(label.mintCaps(), style = MintType.label(fonts).copy(color = LocalMintAccent.current, letterSpacing = 1.6.sp))
        Spacer(Modifier.height(14.dp))
        BasicText(
            text,
            style = MintType.display(fonts).copy(color = ink, fontSize = 44.sp, fontFeatureSettings = "tnum"),
        )
    }
}

/** How long a chapter change waits before its loading screen shows. */
public const val LOADING_DEFER_MS: Long = 350L
private val COVER_W = 92.dp
private val COVER_H = 138.dp
private const val DIM_ALPHA = 0.6f
private const val BODY_ALPHA = 0.85f
private const val SWEEP_MS = 1100
private const val STRETCH = 0.32f

/** The way out before the reader is open (opening, failed): the back disc of the Mint top bar, alone. */
@Composable
public fun MintReaderClose(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: androidx.compose.foundation.layout.PaddingValues =
        androidx.compose.foundation.layout
            .PaddingValues(),
) {
    Box(
        modifier
            .padding(top = contentPadding.calculateTopPadding())
            .padding(start = moe.boundless.ui.mint.MintMetrics.Gutter - 12.dp, top = 6.dp)
            .testTag(ReaderStateTags.CLOSE),
    ) {
        Disc("Close", onClose) {
            moe.boundless.ui.mint
                .Arrow(MintColors.Bone, Modifier.size(14.dp).align(Alignment.Center).graphicsLayer { rotationZ = 180f })
        }
    }
}
