package app.inkstone.ui.app.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.inkstone.ui.app.LocalCaptionLift
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkMotion
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkPressScale
import kotlinx.coroutines.delay
import moe.boundless.core.model.ChapterRef
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import org.koin.compose.koinInject

/** The panels that slide over the video. */
internal enum class WatchPanel { Episodes, Servers, Subtitles, Speed, Quality, Screens }

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private const val STEP_MS = 10_000L
private const val HIDE_AFTER_MS = 3_500L
private const val REPORT_EVERY_MS = 10_000L
private const val UP_NEXT_SECONDS = 5

// The player is dark whatever the app's theme: the picture needs black around it.
private val Night = Color(0xFF0B0B0C)
private val Chalk = Color(0xFFF3F0EA)
private val Ash = Color(0xFFA9A39A)

/**
 * Inkstone's player: the platform's video under Inkstone's own controls. A tap shows or hides them, a double tap on either half
 * jumps ten seconds, the seal button plays and pauses. Servers, subtitles, speed and the episode list open as panels from the side.
 * The next episode starts by itself five seconds after one ends.
 */
@Composable
public fun WatchScreen(
    chapter: ChapterRef,
    onClose: () -> Unit,
) {
    val host = LocalInkstoneHost.current
    val runtime = koinInject<SourceRuntime>()
    val installed = koinInject<InstalledSourceRepository>()
    val history = koinInject<ReadingHistory>()
    val recorder = koinInject<ReadingRecorder>()
    val marks = koinInject<ReadMarks>()
    val model = viewModel(key = "watch:$chapter") { WatchModel(chapter, runtime, installed, history, recorder, marks) }
    val video = host.rememberVideo()
    val ui by model.state.collectAsState()

    Box(Modifier.fillMaxSize().background(Night)) {
        if (video == null) {
            Unavailable(onClose)
        } else {
            Player(ui, video, model, onClose)
        }
    }
}

@Composable
private fun Player(
    ui: WatchUi,
    video: InkVideo,
    model: WatchModel,
    onClose: () -> Unit,
) {
    val host = LocalInkstoneHost.current
    val vs by video.state.collectAsState()
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    var panel by remember { mutableStateOf<WatchPanel?>(null) }
    // The speed to go back to while a press holds the video at double speed, or null when no press holds it.
    var held by remember { mutableStateOf<Float?>(null) }
    var jump by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    var upNext by remember { mutableStateOf<Int?>(null) }
    val latest by rememberUpdatedState(vs)
    val fullscreen = host.fullscreenSwitch()
    val focus = remember { FocusRequester() }
    // The volume before a mute, so M brings it back.
    var unmuted by remember { mutableStateOf(1f) }
    // Fill covers the screen and trims the sides or the top; off, the whole picture shows with bars. A pinch or the button flips it.
    var fill by rememberSaveable { mutableStateOf(false) }
    // Leaving the app while it plays keeps the video going in a small window, where only the picture is drawn.
    val small = host.pictureInPicture(video, vs.playing)

    fun poke() {
        controls = true
        touched++
    }

    fun toggle() {
        when {
            latest.ended -> video.seekTo(0).also { video.play() }
            latest.playing -> video.pause()
            else -> video.play()
        }
        poke()
    }

    fun nudge(ms: Long) {
        val target = (latest.positionMs + ms).coerceAtLeast(0)
        video.seekTo(if (latest.durationMs > 0) target.coerceAtMost(latest.durationMs) else target)
        jump = (ms < 0) to ((jump?.takeIf { it.first == (ms < 0) }?.second ?: 0) + (kotlin.math.abs(ms) / 1000).toInt())
        poke()
    }

    fun loudness(v: Float) {
        if (!video.hasVolume) return
        val clamped = v.coerceIn(0f, 1f)
        if (clamped > 0f) unmuted = clamped
        video.setVolume(clamped)
        poke()
    }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    host.BackHandler(enabled = panel != null) { panel = null }

    // A new stream goes into the player once; a server switch keeps the place.
    LaunchedEffect(ui.loadToken) {
        val stream = ui.stream ?: return@LaunchedEffect
        if (ui.phase != WatchPhase.Ready) return@LaunchedEffect
        val keep = if (ui.resumeFraction < 0f) latest.positionMs else 0L
        upNext = null
        video.load(stream, keep, ui.title, ui.episode?.label.orEmpty())
        if (ui.resumeFraction < 0f) model.resumed()
    }
    // Resume where History left the episode, once its length is known.
    LaunchedEffect(vs.durationMs, ui.resumeFraction) {
        if (ui.resumeFraction > 0f && vs.durationMs > 0) {
            video.seekTo((vs.durationMs * ui.resumeFraction).toLong())
            model.resumed()
        }
    }
    LaunchedEffect(vs.error) {
        val error = vs.error ?: return@LaunchedEffect
        if (ui.phase == WatchPhase.Ready) model.streamFailed(error)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(REPORT_EVERY_MS)
            if (latest.playing) model.progress(latest.fraction)
        }
    }
    LaunchedEffect(vs.playing) { if (!vs.playing && vs.durationMs > 0) model.progress(vs.fraction) }
    DisposableEffect(Unit) {
        onDispose {
            if (latest.durationMs > 0) model.progress(latest.fraction)
            video.stop()
        }
    }
    // The controls fade while the video plays and nobody touches them.
    LaunchedEffect(controls, touched, vs.playing, panel) {
        if (controls && vs.playing && panel == null) {
            delay(HIDE_AFTER_MS)
            controls = false
        }
    }
    LaunchedEffect(vs.ended) {
        if (!vs.ended) return@LaunchedEffect
        model.progress(1f)
        if (!ui.hasNext) {
            controls = true
            return@LaunchedEffect
        }
        for (left in UP_NEXT_SECONDS downTo 1) {
            upNext = left
            delay(1_000)
        }
        upNext = null
        model.next()
    }
    LaunchedEffect(jump) {
        if (jump != null) {
            delay(650)
            jump = null
        }
    }

    // The picture runs edge to edge; the controls keep clear of the notch, the rounded corners and the home bar.
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Keys of a desktop player: space or K plays and pauses, the arrows jump and change the volume.
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || panel != null) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.Spacebar, Key.K -> toggle()
                    Key.DirectionLeft, Key.J -> nudge(-STEP_MS)
                    Key.DirectionRight, Key.L -> nudge(STEP_MS)
                    Key.DirectionUp -> loudness(latest.volume + 0.1f)
                    Key.DirectionDown -> loudness(latest.volume - 0.1f)
                    Key.M -> loudness(if (latest.volume > 0f) 0f else unmuted)
                    Key.F -> fullscreen?.second?.invoke() ?: return@onPreviewKeyEvent false
                    Key.N -> if (ui.hasNext) model.next() else return@onPreviewKeyEvent false
                    Key.P -> if (ui.hasPrevious) model.previous() else return@onPreviewKeyEvent false
                    else -> return@onPreviewKeyEvent false
                }
                true
            }.focusRequester(focus)
            .focusable()
            // Moving a mouse brings the controls back, as on any desktop player. A finger never does: one that shifts a little while
            // it holds the video at double speed would show them.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val mouse = event.changes.any { it.type == PointerType.Mouse }
                        if (event.type == PointerEventType.Move && mouse && held == null) poke()
                    }
                }
            },
    ) {
        val half = constraints.maxWidth / 2f
        // Subtitles rise above the scrubber and buttons while they show, and settle back when they hide.
        val lift by animateDpAsState(if (controls && panel == null) CAPTION_LIFT else 0.dp, InkMotion.standard(), label = "captions")
        CompositionLocalProvider(LocalCaptionLift provides if (small) 0.dp else lift) {
            host.VideoSurface(video, Modifier.fillMaxSize(), fill = fill && !small)
        }
        if (small) return@BoxWithConstraints
        if (vs.elsewhere) {
            Elsewhere(ui.title, vs.elsewhereName)
        } else if (vs.needsScreen) {
            NeedsScreen(vs.missingPlayer) { panel = WatchPanel.Screens }
        }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectPinch { wider -> fill = wider } }
                .pointerInput(half) {
                    detectTapGestures(
                        onTap = {
                            if (panel != null) {
                                panel = null
                            } else {
                                controls = !controls
                                touched++
                            }
                            runCatching { focus.requestFocus() }
                        },
                        onDoubleTap = { at -> nudge(if (at.x < half) -STEP_MS else STEP_MS) },
                        // Press and hold plays at double speed until the finger lifts, as on most phone players.
                        onLongPress = {
                            if (panel == null && latest.playing && held == null) {
                                held = latest.speed
                                video.setSpeed(maxOf(HOLD_SPEED, latest.speed))
                                controls = false
                            }
                        },
                        onPress = {
                            tryAwaitRelease()
                            held?.let {
                                video.setSpeed(it)
                                held = null
                            }
                        },
                    )
                },
        )
        JumpMark(jump)
        HoldMark(held != null, maxOf(HOLD_SPEED, held ?: 0f), safe)

        val waiting = ui.phase is WatchPhase.Loading || (ui.phase == WatchPhase.Ready && vs.buffering && !vs.ended)
        if (waiting) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                InkLoader(46.dp)
                (ui.phase as? WatchPhase.Loading)?.let {
                    Spacer(Modifier.height(14.dp))
                    BasicText(it.words, style = InkText.small().copy(color = Ash))
                }
            }
        }

        AnimatedVisibility(
            visible = controls && panel == null,
            enter = fadeIn(InkMotion.standard()),
            exit = fadeOut(InkMotion.standard()),
        ) {
            Controls(
                ui = ui,
                vs = vs,
                waiting = waiting,
                onClose = onClose,
                onPanel = {
                    panel = it
                    poke()
                },
                video = video,
                poke = ::poke,
                fullscreen = fullscreen,
                fill = fill,
                onFill = {
                    fill = !fill
                    poke()
                },
                onToggle = ::toggle,
                onVolume = ::loudness,
                unmuted = unmuted,
                onNext = model::next,
                onPrevious = model::previous,
                safe = safe,
            )
        }

        SkipPill(
            ui,
            vs,
            video,
            model::next,
            Modifier
                .align(Alignment.BottomEnd)
                .padding(safe)
                .padding(end = 24.dp, bottom = if (controls) 124.dp else 24.dp),
        )

        upNext?.let { left ->
            UpNextCard(
                label =
                    ui.episodes
                        .getOrNull(ui.current + 1)
                        ?.label
                        .orEmpty(),
                secondsLeft = left,
                onPlay = {
                    upNext = null
                    model.next()
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(safe).padding(24.dp),
            )
        }

        (ui.phase as? WatchPhase.Failed)?.let { failed ->
            FailedCard(
                words = failed.words,
                canSwitch = ui.streams.size > 1,
                onRetry = model::retry,
                onServers = { panel = WatchPanel.Servers },
                onClose = onClose,
                modifier = Modifier.align(Alignment.Center).padding(safe),
            )
        }

        Panels(panel, ui, vs, video, model::chooseEpisode, model::chooseStream, safe, onDismiss = { panel = null })
    }
}

@Composable
internal fun Controls(
    ui: WatchUi,
    vs: InkVideoState,
    waiting: Boolean,
    onClose: () -> Unit,
    onPanel: (WatchPanel) -> Unit,
    video: InkVideo,
    poke: () -> Unit,
    fullscreen: Pair<Boolean, () -> Unit>?,
    fill: Boolean,
    onFill: () -> Unit,
    onToggle: () -> Unit,
    onVolume: (Float) -> Unit,
    unmuted: Float,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    safe: PaddingValues,
) {
    var remaining by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        // Shade under the words at the top and the bottom, so they read on any picture.
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent))),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(190.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))),
        )

        Row(
            Modifier.fillMaxWidth().padding(safe.only(top = true)).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Disc(InkIcons.Back, "Back", onClose)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    ui.title.ifBlank { " " },
                    style = InkText.heading(20).copy(color = Chalk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val stream = ui.stream
                val line =
                    listOfNotNull(
                        ui.episode?.label,
                        stream?.let { WatchModel.serverName(it, ui.streamIndex) },
                    ).joinToString("  ·  ")
                BasicText(line, style = InkText.small().copy(color = Ash), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            if (vs.subtitles.isNotEmpty()) {
                Disc(InkIcons.Subtitles, "Subtitles", { onPanel(WatchPanel.Subtitles) }, on = vs.subtitle != null)
                Spacer(Modifier.width(10.dp))
            }
            Disc(InkIcons.Servers, "Servers", { onPanel(WatchPanel.Servers) })
            // The cast button: the app's own list of TVs where it has one, else the system's AirPlay picker.
            if (video.canSendElsewhere) {
                Spacer(Modifier.width(10.dp))
                val tvs = video.screens != null
                Disc(
                    if (tvs) InkIcons.Cast else InkIcons.AirPlay,
                    if (tvs) "Play on a TV" else "AirPlay",
                    { if (tvs) onPanel(WatchPanel.Screens) else video.pickScreen() },
                    on = vs.elsewhere,
                )
            }
        }

        Row(
            Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            Disc(InkIcons.Rewind, "Back ten seconds", {
                video.seekTo((vs.positionMs - STEP_MS).coerceAtLeast(0))
                poke()
            }, size = 52.dp)
            if (!waiting) {
                Seal(playing = vs.playing && !vs.ended, onClick = onToggle)
            } else {
                Spacer(Modifier.size(76.dp))
            }
            Disc(InkIcons.Ahead, "On ten seconds", {
                video.seekTo(vs.positionMs + STEP_MS)
                poke()
            }, size = 52.dp)
        }

        BoxWithConstraints(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(safe.only(top = false))
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            // A narrow window keeps Previous in the episode list, so the row never runs off the side.
            val roomy = maxWidth >= ROOMY
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(clock(vs.positionMs), style = InkText.kicker().copy(color = Chalk))
                    Spacer(Modifier.weight(1f))
                    // A click on the length shows the time left instead, and back.
                    BasicText(
                        when {
                            vs.durationMs <= 0 -> "--:--"
                            remaining -> "-" + clock(vs.durationMs - vs.positionMs)
                            else -> clock(vs.durationMs)
                        },
                        Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Show time left") { remaining = !remaining }
                            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                        style = InkText.kicker().copy(color = Ash),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Scrubber(vs, onScrub = { fraction ->
                    if (vs.durationMs > 0) video.seekTo((vs.durationMs * fraction).toLong())
                    poke()
                })
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(speedWord(vs.speed)) { onPanel(WatchPanel.Speed) }
                    if (vs.qualities.isNotEmpty()) {
                        Pill(vs.qualities.firstOrNull { it.id == vs.quality }?.label ?: "Auto") { onPanel(WatchPanel.Quality) }
                    }
                    if (ui.episodes.size > 1) Pill("Episodes") { onPanel(WatchPanel.Episodes) }
                    if (video.hasVolume) {
                        Disc(
                            if (vs.volume > 0f) InkIcons.Volume else InkIcons.Muted,
                            if (vs.volume > 0f) "Mute" else "Sound on",
                            { onVolume(if (vs.volume > 0f) 0f else unmuted) },
                            size = 44.dp,
                            glyph = 18.dp,
                        )
                        VolumeBar(vs.volume, onVolume)
                    }
                    Spacer(Modifier.weight(1f))
                    if (ui.hasPrevious && roomy) Pill("Previous", onClick = onPrevious)
                    if (ui.hasNext) {
                        val next = ui.episodes.getOrNull(ui.current + 1)?.label
                        Pill(if (next != null && roomy) "Next · $next" else "Next", seal = true, onClick = onNext)
                    }
                    Disc(
                        if (fill) InkIcons.Shrink else InkIcons.Expand,
                        if (fill) "Show the whole picture" else "Fill the screen",
                        onFill,
                        size = 44.dp,
                        glyph = 18.dp,
                        on = fill,
                    )
                    fullscreen?.let { (on, flip) ->
                        Disc(
                            if (on) InkIcons.Shrink else InkIcons.Expand,
                            if (on) "Leave full screen" else "Full screen",
                            flip,
                            size = 44.dp,
                            glyph = 18.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Scrubber(
    vs: InkVideoState,
    onScrub: (Float) -> Unit,
) {
    val seal = Ink.colors.seal
    var dragging by remember { mutableStateOf<Float?>(null) }
    var hover by remember { mutableStateOf<Float?>(null) }
    val shown = (dragging ?: vs.fraction).coerceIn(0f, 1f)
    val buffered = if (vs.durationMs > 0) (vs.bufferedMs.toFloat() / vs.durationMs).coerceIn(0f, 1f) else 0f
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Position in the episode" },
        contentAlignment = Alignment.CenterStart,
    ) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)

        fun at(x: Float): Float = (x / width).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxSize()
                // Under a pointer the time at that spot shows above the bar.
                .pointerInput(width) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            when (event.type) {
                                PointerEventType.Move, PointerEventType.Enter -> {
                                    hover =
                                        at(
                                            event.changes
                                                .first()
                                                .position.x,
                                        )
                                }

                                PointerEventType.Exit -> {
                                    hover = null
                                }

                                else -> {}
                            }
                        }
                    }
                }.pointerInput(width) { detectTapGestures { onScrub(at(it.x)) } }
                .pointerInput(width) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = at(it.x) },
                        onDragEnd = {
                            dragging?.let(onScrub)
                            dragging = null
                        },
                        onDragCancel = { dragging = null },
                    ) { change, _ -> dragging = at(change.position.x) }
                },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f)),
        )
        Box(
            Modifier
                .fillMaxWidth(buffered)
                .height(3.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.38f)),
        )
        Box(
            Modifier
                .fillMaxWidth(shown)
                .height(3.dp)
                .clip(CircleShape)
                .background(seal),
        )
        val knob = if (dragging != null || hover != null) 18.dp else 13.dp
        Box(
            Modifier
                .offset(x = with(density) { (width * shown).toDp() } - knob / 2)
                .size(knob)
                .clip(CircleShape)
                .background(seal)
                .border(2.dp, Night, CircleShape),
        )
        (dragging ?: hover)?.let { f ->
            if (vs.durationMs > 0) {
                BasicText(
                    clock((vs.durationMs * f).toLong()),
                    Modifier
                        .offset(x = with(density) { (width * f).toDp() } - 26.dp, y = (-30).dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    style = InkText.kicker().copy(color = Chalk),
                )
            }
        }
    }
}

/** A short loudness bar beside the speaker: a click or a drag sets it. */
@Composable
private fun VolumeBar(
    volume: Float,
    onVolume: (Float) -> Unit,
) {
    BoxWithConstraints(
        Modifier.width(96.dp).height(28.dp).semantics { contentDescription = "Volume" },
        contentAlignment = Alignment.CenterStart,
    ) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)

        fun at(x: Float): Float = (x / width).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(width) { detectTapGestures { onVolume(at(it.x)) } }
                .pointerInput(width) { detectHorizontalDragGestures { change, _ -> onVolume(at(change.position.x)) } },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.22f)),
        )
        Box(
            Modifier
                .fillMaxWidth(volume.coerceIn(0f, 1f))
                .height(3.dp)
                .clip(CircleShape)
                .background(Chalk),
        )
    }
}

/** What shows while another screen plays the episode: the frames stop here, the controls keep working. */
@Composable
private fun Elsewhere(
    title: String,
    screen: String?,
) {
    Column(
        Modifier.fillMaxSize().background(Night),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        InkIcon(if (screen != null) InkIcons.Cast else InkIcons.AirPlay, tint = Ink.colors.seal, size = 56.dp)
        Spacer(Modifier.height(14.dp))
        BasicText("Playing on ${screen ?: "AirPlay"}", style = InkText.heading(24).copy(color = Chalk))
        Spacer(Modifier.height(6.dp))
        BasicText(title, style = InkText.small().copy(color = Ash), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * This computer has no player of its own, so the episode waits for a TV to play on. [missing] says what would bring the player
 * (a library to install), when the platform knows.
 */
@Composable
private fun NeedsScreen(
    missing: String?,
    onFind: () -> Unit,
) {
    val centered = InkText.small().copy(color = Ash, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    Column(
        Modifier.fillMaxSize().background(Night).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        InkIcon(InkIcons.Cast, tint = Ink.colors.seal, size = 56.dp)
        Spacer(Modifier.height(14.dp))
        BasicText(
            if (missing != null) "Video cannot play here yet" else "Play it on a TV",
            style = InkText.heading(24).copy(color = Chalk),
        )
        Spacer(Modifier.height(6.dp))
        if (missing != null) {
            BasicText(missing, style = centered.copy(color = Chalk))
            Spacer(Modifier.height(6.dp))
            BasicText("Or send it to a TV or a media player on your network.", style = centered)
        } else {
            BasicText("On this computer Inkstone sends video to a TV or a media player on your network.", style = centered)
        }
        Spacer(Modifier.height(18.dp))
        InkButton("Find TVs", onFind, icon = InkIcons.Cast)
    }
}

/** The seal: the big play and pause button, in the app's red. */
@Composable
private fun Seal(
    playing: Boolean,
    onClick: () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .inkPressScale(press, 0.9f)
            .size(76.dp)
            .clip(CircleShape)
            .background(Ink.colors.seal)
            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (playing) "Pause" else "Play" },
        contentAlignment = Alignment.Center,
    ) { InkIcon(if (playing) InkIcons.Pause else InkIcons.Play, tint = Color.White, size = 30.dp) }
}

@Composable
private fun Disc(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    on: Boolean = false,
    size: Dp = 44.dp,
    glyph: Dp = size * 0.45f,
) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .inkPressScale(press, 0.88f)
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { InkIcon(icon, tint = if (on) Ink.colors.seal else Color.White, size = glyph) }
}

@Composable
private fun Pill(
    word: String,
    seal: Boolean = false,
    onClick: () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    // The press takes a 44 point band; the pill drawn inside it is smaller and quieter.
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .inkPressScale(press, 0.92f)
            .clickable(press, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            word.uppercase(),
            Modifier
                .widthIn(max = 260.dp)
                .clip(CircleShape)
                .background(if (seal) Ink.colors.seal else Color.Black.copy(alpha = 0.42f))
                .border(1.dp, if (seal) Color.Transparent else Color.White.copy(alpha = 0.18f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            style = InkText.kicker().copy(color = Color.White),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "+20" or "-10" on the half the viewer double tapped, fading as it goes. */
@Composable
private fun JumpMark(jump: Pair<Boolean, Int>?) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val shown = jump ?: return@BoxWithConstraints
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.5f)
                .align(if (shown.first) Alignment.CenterStart else Alignment.CenterEnd)
                .background(
                    Brush.horizontalGradient(
                        if (shown.first) {
                            listOf(Color.White.copy(alpha = 0.10f), Color.Transparent)
                        } else {
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.10f))
                        },
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            BasicText((if (shown.first) "-" else "+") + "${shown.second}s", style = InkText.heading(26).copy(color = Chalk))
        }
    }
}

// A small pill at the top while a press holds the video at double speed.
@Composable
internal fun HoldMark(
    shown: Boolean,
    speed: Float,
    safe: PaddingValues,
) {
    Box(Modifier.fillMaxSize().padding(safe).padding(top = 20.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(shown, enter = fadeIn(InkMotion.standard()), exit = fadeOut(InkMotion.standard())) {
            Row(
                Modifier
                    .clip(InkShapes.Pill)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), InkShapes.Pill)
                    .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FastForward(Ink.colors.seal)
                Spacer(Modifier.width(8.dp))
                BasicText("${speedWord(speed)} speed".uppercase(), style = InkText.kicker().copy(color = Chalk))
            }
        }
    }
}

// Two triangles, the mark every player uses for playing fast.
@Composable
private fun FastForward(tint: Color) {
    Canvas(Modifier.size(width = 16.dp, height = 12.dp)) {
        val w = size.width / 2
        for (i in 0..1) {
            val x = i * w
            drawPath(
                androidx.compose.ui.graphics.Path().apply {
                    moveTo(x, 0f)
                    lineTo(x + w, size.height / 2)
                    lineTo(x, size.height)
                    close()
                },
                tint,
            )
        }
    }
}

/** "Skip intro" or "Skip ending" while the source's span plays. */
@Composable
internal fun SkipPill(
    ui: WatchUi,
    vs: InkVideoState,
    video: InkVideo,
    onNext: () -> Unit,
    modifier: Modifier,
) {
    val stream = ui.stream
    val seconds = vs.positionMs / 1000.0
    val intro = stream?.intro?.takeIf { seconds >= it.start && seconds < it.end - 1 }
    val outro = stream?.outro?.takeIf { seconds >= it.start && seconds < it.end - 1 }
    AnimatedVisibility(
        visible = intro != null || outro != null,
        modifier = modifier,
        enter = fadeIn(InkMotion.standard()) + slideInHorizontally { it / 3 },
        exit = fadeOut(InkMotion.standard()) + slideOutHorizontally { it / 3 },
    ) {
        val word =
            if (intro != null) {
                "Skip intro"
            } else if (ui.hasNext) {
                "Next episode"
            } else {
                "Skip ending"
            }
        Pill(word, seal = true) {
            when {
                intro != null -> video.seekTo((intro.end * 1000).toLong())
                ui.hasNext -> onNext()
                outro != null -> video.seekTo((outro.end * 1000).toLong())
            }
        }
    }
}

@Composable
internal fun UpNextCard(
    label: String,
    secondsLeft: Int,
    onPlay: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .widthIn(max = 300.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.82f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        BasicText("UP NEXT IN $secondsLeft", style = InkText.kicker().copy(color = Ink.colors.seal))
        Spacer(Modifier.height(6.dp))
        BasicText(label, style = InkText.title().copy(color = Chalk), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        Pill("Play now", seal = true, onClick = onPlay)
    }
}

@Composable
internal fun FailedCard(
    words: String,
    canSwitch: Boolean,
    onRetry: () -> Unit,
    onServers: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .widthIn(max = 420.dp)
            .padding(24.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF151416))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .padding(22.dp),
    ) {
        BasicText("COULD NOT PLAY", style = InkText.kicker().copy(color = Ink.colors.seal))
        Spacer(Modifier.height(8.dp))
        BasicText(words, style = InkText.body().copy(color = Chalk))
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Try again", seal = true, onClick = onRetry)
            if (canSwitch) Pill("Servers", onClick = onServers)
            Pill("Close", onClick = onClose)
        }
    }
}

@Composable
internal fun Panels(
    panel: WatchPanel?,
    ui: WatchUi,
    vs: InkVideoState,
    video: InkVideo,
    onEpisode: (Int) -> Unit,
    onStream: (Int) -> Unit,
    safe: PaddingValues,
    onDismiss: () -> Unit,
) {
    val dir = LocalLayoutDirection.current
    var shown by remember { mutableStateOf(panel) }
    if (panel != null) shown = panel
    AnimatedVisibility(
        visible = panel != null,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(InkMotion.MEDIUM)),
        exit = fadeOut(tween(InkMotion.SHORT)),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { onDismiss() } })
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The sheet runs to the screen's edge; its words keep clear of the notch and the bars.
        val end = safe.calculateEndPadding(dir)
        val width = (if (maxWidth > 600.dp) 380.dp else maxWidth * 0.86f) + end
        AnimatedVisibility(
            visible = panel != null,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(InkMotion.standard()) { it } + fadeIn(),
            exit = slideOutHorizontally(InkMotion.standard()) { it } + fadeOut(),
        ) {
            Column(
                Modifier
                    .width(width)
                    .fillMaxHeight()
                    .background(Color(0xF2121113))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(top = safe.calculateTopPadding() + 14.dp, bottom = safe.calculateBottomPadding() + 8.dp, end = end),
            ) {
                val which = shown ?: return@Column
                Row(Modifier.padding(start = 22.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        when (which) {
                            WatchPanel.Episodes -> "Episodes"
                            WatchPanel.Servers -> "Servers"
                            WatchPanel.Subtitles -> "Subtitles"
                            WatchPanel.Speed -> "Speed"
                            WatchPanel.Quality -> "Quality"
                            WatchPanel.Screens -> "Play on a TV"
                        },
                        Modifier.weight(1f),
                        style = InkText.heading(24).copy(color = Chalk),
                        maxLines = 1,
                    )
                    Disc(InkIcons.Close, "Close", onDismiss, size = 40.dp, glyph = 18.dp)
                }
                Spacer(Modifier.height(8.dp))
                when (which) {
                    WatchPanel.Episodes -> {
                        EpisodeList(ui) { index ->
                            onDismiss()
                            onEpisode(index)
                        }
                    }

                    WatchPanel.Servers -> {
                        val rows = ui.streams.mapIndexed { i, s -> WatchModel.serverName(s, i) to s.label.takeIf { l -> l != s.server } }
                        Choices(rows, ui.streamIndex) { index ->
                            onDismiss()
                            onStream(index)
                        }
                    }

                    WatchPanel.Subtitles -> {
                        val rows = listOf<Pair<String, String?>>("Off" to null) + vs.subtitles.map { it.label to null }
                        val chosen = vs.subtitles.indexOfFirst { it.id == vs.subtitle } + 1
                        Choices(rows, chosen) { index ->
                            video.chooseSubtitle(vs.subtitles.getOrNull(index - 1)?.id)
                            onDismiss()
                        }
                    }

                    WatchPanel.Screens -> {
                        ScreenList(video, vs, onDismiss)
                    }

                    WatchPanel.Quality -> {
                        val rows = listOf<Pair<String, String?>>("Auto" to "Follows the connection") + vs.qualities.map { it.label to null }
                        val chosen = vs.qualities.indexOfFirst { it.id == vs.quality } + 1
                        Choices(rows, chosen) { index ->
                            video.chooseQuality(vs.qualities.getOrNull(index - 1)?.id)
                            onDismiss()
                        }
                    }

                    WatchPanel.Speed -> {
                        val chosen = SPEEDS.indexOfFirst { it == vs.speed }
                        Choices(SPEEDS.map { speedWord(it) to (if (it == 1f) "Normal" else null) }, chosen) { index ->
                            video.setSpeed(SPEEDS[index])
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

/** TVs on the network, found as they answer, with AirPlay beside them on a Mac and a way back to this screen. */
@Composable
private fun ScreenList(
    video: InkVideo,
    vs: InkVideoState,
    onDismiss: () -> Unit,
) {
    val flow = video.screens ?: return
    val found by flow.collectAsState()
    LaunchedEffect(Unit) { video.findScreens() }
    val rows =
        buildList<Pair<Pair<String, String?>, () -> Unit>> {
            if (vs.elsewhere && !vs.needsScreen) add(("This computer" to "Play here again") to { video.sendTo(null) })
            if (video.hasSystemPicker) add(("AirPlay" to "Apple TV and AirPlay speakers") to { video.pickScreen() })
            found.forEach { s -> add((s.name to null) to { video.sendTo(s) }) }
        }
    val chosen = if (vs.elsewhere) rows.indexOfFirst { it.first.first == vs.elsewhereName } else -1
    Choices(rows.map { it.first }, chosen) { index ->
        rows[index].second()
        onDismiss()
    }
    BasicText(
        if (found.isEmpty()) {
            "Looking on your network. The TV must be on and on the same Wi-Fi."
        } else {
            "Not here? Turn the TV on, then open this again."
        },
        Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
        style = InkText.small().copy(color = Ash),
    )
}

@Composable
private fun Choices(
    rows: List<Pair<String, String?>>,
    chosen: Int,
    onPick: (Int) -> Unit,
) {
    LazyColumn {
        itemsIndexed(rows) { index, (word, note) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(index) }
                    .padding(horizontal = 22.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(word, style = InkText.title().copy(color = if (index == chosen) Ink.colors.seal else Chalk), maxLines = 1)
                    note?.let { BasicText(it, style = InkText.small().copy(color = Ash), maxLines = 1) }
                }
                if (index == chosen) InkIcon(InkIcons.Check, tint = Ink.colors.seal, size = 20.dp)
            }
        }
    }
}

@Composable
private fun EpisodeList(
    ui: WatchUi,
    onPick: (Int) -> Unit,
) {
    val seasons = ui.episodes.mapNotNull { it.season }.distinct()
    var season by remember(ui.current) { mutableStateOf(ui.episode?.season ?: seasons.firstOrNull()) }
    if (seasons.size > 1) {
        Row(
            Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            seasons.take(MAX_SEASON_CHIPS).forEach { s ->
                Pill(if (s == 0) "Specials" else "Season $s", seal = s == season) { season = s }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    val rows = ui.episodes.withIndex().filter { seasons.size < 2 || it.value.season == season }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = rows.indexOfFirst { it.index == ui.current }.coerceAtLeast(0))
    LazyColumn(state = list) {
        itemsIndexed(rows, key = { _, it -> it.value.id }) { _, (index, episode) ->
            val now = index == ui.current
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(index) }
                    .background(if (now) Color.White.copy(alpha = 0.06f) else Color.Transparent)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(26.dp)
                        .clip(CircleShape)
                        .background(if (now) Ink.colors.seal else Color.Transparent),
                )
                Spacer(Modifier.width(12.dp))
                BasicText(
                    episode.label,
                    Modifier.weight(1f).alpha(if (episode.watched && !now) 0.55f else 1f),
                    style = InkText.body().copy(color = if (now) Chalk else Chalk.copy(alpha = 0.92f)),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode.watched) {
                    Spacer(Modifier.width(10.dp))
                    InkIcon(InkIcons.Check, tint = Ash, size = 18.dp)
                }
            }
        }
    }
}

private const val MAX_SEASON_CHIPS = 12

@Composable
private fun Unavailable(onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText("Video plays on Android for now", style = InkText.heading(24).copy(color = Chalk))
        Spacer(Modifier.height(8.dp))
        BasicText("The desktop player is on its way. Open this title on your phone to watch it.", style = InkText.body().copy(color = Ash))
        Spacer(Modifier.height(18.dp))
        Pill("Back", seal = true, onClick = onClose)
    }
}

/** An ink stroke that turns while something loads. */
@Composable
internal fun InkLoader(size: Dp) {
    val seal = Ink.colors.seal
    val turn = rememberInfiniteTransition(label = "ink-loader")
    val angle by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "angle")
    val sweep by turn.animateFloat(40f, 250f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "sweep")
    Canvas(Modifier.size(size).semantics { contentDescription = "Loading" }) {
        val stroke = this.size.minDimension * 0.08f
        val inset = stroke / 2
        drawArc(
            color = Color.White.copy(alpha = 0.12f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - stroke, this.size.height - stroke),
            style = Stroke(stroke),
        )
        drawArc(
            color = seal,
            startAngle = angle,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - stroke, this.size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

private const val HOLD_SPEED = 2f
private val CAPTION_LIFT = 112.dp

// Below this the bottom row drops Previous and the next episode's name.
private val ROOMY = 560.dp

// The top edge of [this] with its sides, or the bottom edge with its sides.
@Composable
private fun PaddingValues.only(top: Boolean): PaddingValues {
    val dir = LocalLayoutDirection.current
    val start = calculateStartPadding(dir)
    val end = calculateEndPadding(dir)
    return if (top) {
        PaddingValues(
            start = start,
            top = calculateTopPadding(),
            end = end,
        )
    } else {
        PaddingValues(start, 0.dp, end, calculateBottomPadding())
    }
}

private fun speedWord(speed: Float): String = if (speed == speed.toInt().toFloat()) "${speed.toInt()}×" else "$speed×"

/** 1:05:09 or 5:09. */
internal fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
}

/**
 * Two fingers spreading apart fill the screen, pinching together show the whole picture, as in the phone's own player. One finger is
 * left alone, so a tap, a double tap or a hold still reach the gestures under it.
 */
private suspend fun PointerInputScope.detectPinch(onFill: (Boolean) -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var start = 0f
        var decided = false
        do {
            val event = awaitPointerEvent()
            val down = event.changes.filter { it.pressed }
            if (down.size >= 2 && !decided) {
                val span = (down[0].position - down[1].position).getDistance()
                if (start == 0f) {
                    start = span
                } else if (span > start * PINCH_STEP || span < start / PINCH_STEP) {
                    onFill(span > start)
                    decided = true
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

private const val PINCH_STEP = 1.18f
