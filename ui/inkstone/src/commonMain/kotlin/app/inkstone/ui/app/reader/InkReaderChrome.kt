package app.inkstone.ui.app.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import app.inkstone.ui.ink.inkPressScale
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState

/**
 * Inkstone's reader controls over the page, for comics and novels alike. The engine decides which controls apply
 * ([ReaderChromeBinding]); this draws them. Top: a disc to leave, the chapter in mono over the title in the serif, settings.
 * Bottom: one panel with the steps between chapters either side of where one is, a scrubber in seal, the auto speed while it
 * runs, and the tools as icons with mono words. Only the controls take touches; a tap on the page goes to the renderer.
 */
@Composable
public fun InkReaderChrome(
    state: ReaderUiState,
    onEvent: (ReaderEvent) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onTranslateHeld: () -> Unit = {},
    fullscreen: Boolean? = null,
    onFullscreen: () -> Unit = {},
) {
    // A desktop window adds a full screen tool at the end of the row; a phone passes null and gets none.
    val extra = fullscreen?.let { listOf(ReaderTool(ReaderChromeAction.Fullscreen, if (it) "Window" else "Full screen", on = it)) }
    val model = ReaderChromeBinding.model(state, extraTools = extra.orEmpty())
    val dir = LocalLayoutDirection.current
    val side = Modifier.padding(start = contentPadding.calculateStartPadding(dir), end = contentPadding.calculateEndPadding(dir))
    Box(modifier.fillMaxSize()) {
        if (model == null) {
            // Loading or failed: the way out still shows.
            Disc(
                InkIcons.Back,
                "Close",
                { onEvent(ReaderEvent.Close) },
                Modifier
                    .align(
                        Alignment.TopStart,
                    ).padding(top = contentPadding.calculateTopPadding() + 8.dp)
                    .then(side)
                    .padding(start = 12.dp),
            )
            return@Box
        }
        val visible = ReaderChromeBinding.visible(state)
        val act: (ReaderChromeAction) -> Unit = { a ->
            if (a == ReaderChromeAction.Fullscreen) onFullscreen() else ReaderChromeBinding.event(a, state)?.let(onEvent)
        }
        AnimatedVisibility(
            visible,
            Modifier.align(Alignment.TopCenter),
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
        ) { Top(model, act, contentPadding, side) }
        AnimatedVisibility(
            visible,
            Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            Bottom(
                model = model,
                act = act,
                onScrub = { onEvent(ReaderChromeBinding.scrub(it)) },
                onSpeed = { onEvent(ReaderChromeBinding.speed(it)) },
                onHold = { a ->
                    if (a == ReaderChromeAction.Translate) {
                        ReaderChromeBinding.holdEvent(a, state)?.let(onEvent)
                        onTranslateHeld()
                    }
                },
                modifier = side.padding(bottom = contentPadding.calculateBottomPadding()),
            )
        }
    }
}

@Composable
private fun Top(
    model: ReaderChromeModel,
    act: (ReaderChromeAction) -> Unit,
    insets: PaddingValues,
    side: Modifier,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.35f), Color.Transparent)),
            ),
    ) {
        Row(
            side.padding(top = insets.calculateTopPadding() + 8.dp, start = 12.dp, end = 12.dp, bottom = 28.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Disc(InkIcons.Back, "Close", { act(ReaderChromeAction.Back) })
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                BasicText(
                    model.chapter.uppercase(),
                    style = InkText.kicker().copy(color = Color.White.copy(alpha = 0.72f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    model.title,
                    style = InkText.heading(22).copy(color = Color.White),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (model.showBookmark) {
                Disc(InkIcons.Bookmark, "Bookmark", { act(ReaderChromeAction.Bookmark) }, on = model.bookmarked)
                Spacer(Modifier.size(8.dp))
            }
            Disc(InkIcons.Settings, "Reader settings", { act(ReaderChromeAction.Settings) })
        }
    }
}

@Composable
private fun Bottom(
    model: ReaderChromeModel,
    act: (ReaderChromeAction) -> Unit,
    onScrub: (Float) -> Unit,
    onSpeed: (Double) -> Unit,
    onHold: (ReaderChromeAction) -> Unit,
    modifier: Modifier,
) {
    val c = Ink.colors
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(c.tile.copy(alpha = 0.97f))
                .border(1.dp, c.hairline, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val prev = if (model.reverse) ReaderChromeAction.Next else ReaderChromeAction.Previous
                val next = if (model.reverse) ReaderChromeAction.Previous else ReaderChromeAction.Next
                if (model.chapterSteps) {
                    Step(InkIcons.StepBack, "Previous chapter", { act(prev) }, if (model.reverse) model.hasNext else model.hasPrevious)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .then(if (model.opensJump) Modifier.clickable(role = Role.Button) { act(ReaderChromeAction.Jump) } else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText(
                        model.valueText ?: if (model.percent) "${(model.fraction * 100).toInt()}%" else "${model.page} / ${model.pages}",
                        style = InkText.figure(26).copy(color = c.ink),
                        maxLines = 1,
                    )
                    BasicText(
                        if (model.opensJump) {
                            "TAP TO JUMP"
                        } else if (model.percent) {
                            "OF THE CHAPTER"
                        } else {
                            "PAGE"
                        },
                        style = InkText.kicker(),
                        maxLines = 1,
                    )
                }
                if (model.chapterSteps) {
                    Step(InkIcons.StepForward, "Next chapter", { act(next) }, if (model.reverse) model.hasPrevious else model.hasNext)
                }
            }
            Spacer(Modifier.height(10.dp))
            Scrubber(model.fraction, model.reverse, onScrub)
            model.translating?.let { f ->
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(c.hairline),
                ) {
                    Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(c.seal.copy(alpha = 0.6f)))
                }
            }
            val speed = model.speed
            if (model.autoScrolling && speed != null) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeedPill("Slower") { onSpeed(speed.slower) }
                    BasicText(speed.label, Modifier.weight(1f), style = InkText.kicker().copy(color = c.ink), maxLines = 1)
                    SpeedPill("Faster") { onSpeed(speed.faster) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                model.tools.forEach { tool -> Tool(tool, { act(tool.action) }, { onHold(tool.action) }) }
            }
        }
    }
}

private fun iconFor(tool: ReaderTool): ImageVector =
    when (tool.action) {
        ReaderChromeAction.Chapters -> InkIcons.Chapters
        ReaderChromeAction.Mode -> if (tool.word == "Strip") InkIcons.Strip else InkIcons.Pages
        ReaderChromeAction.Layout -> if (tool.word == "Scroll") InkIcons.Strip else InkIcons.Pages
        ReaderChromeAction.Direction -> InkIcons.Direction
        ReaderChromeAction.AutoScroll -> if (tool.on) InkIcons.Pause else InkIcons.Play
        ReaderChromeAction.Translate -> InkIcons.Translate
        ReaderChromeAction.FontSmaller, ReaderChromeAction.FontLarger -> InkIcons.TypeSize
        ReaderChromeAction.Find -> InkIcons.Search
        ReaderChromeAction.ReadAloud -> InkIcons.Listen
        ReaderChromeAction.Bookmark, ReaderChromeAction.Marks -> InkIcons.Bookmark
        ReaderChromeAction.Jump -> InkIcons.Forward
        ReaderChromeAction.Comments -> InkIcons.Comments
        ReaderChromeAction.Fullscreen -> if (tool.on) InkIcons.Shrink else InkIcons.Expand
        else -> InkIcons.Settings
    }

@Composable
private fun Tool(
    tool: ReaderTool,
    onClick: () -> Unit,
    onHold: () -> Unit,
) {
    val c = Ink.colors
    val tint = if (tool.on) c.seal else c.ink
    Column(
        Modifier
            .widthIn(min = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (tool.on) c.wash else Color.Transparent)
            .combinedClickable(role = Role.Button, onLongClick = onHold, onClick = onClick)
            .semantics { contentDescription = tool.word }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        InkIcon(iconFor(tool), tint = tint, size = 22.dp)
        Spacer(Modifier.height(5.dp))
        BasicText(tool.word.uppercase(), style = InkText.kicker().copy(color = if (tool.on) c.seal else c.muted), maxLines = 1)
    }
}

@Composable
private fun Scrubber(
    fraction: Float,
    reverse: Boolean,
    onScrub: (Float) -> Unit,
) {
    val c = Ink.colors
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = (dragging ?: fraction).coerceIn(0f, 1f)
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .semantics { contentDescription = "Reading progress" },
        contentAlignment = Alignment.CenterStart,
    ) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)

        fun at(x: Float): Float = (x / width).coerceIn(0f, 1f).let { if (reverse) 1f - it else it }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(reverse, width) {
                    detectTapGestures { onScrub(at(it.x)) }
                }.pointerInput(reverse, width) {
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
        val visual = if (reverse) 1f - shown else shown
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(c.hairline),
        )
        // Read right to left, the seal fills from the right edge to the knob.
        Box(
            Modifier
                .then(if (reverse) Modifier.offset(x = with(density) { (width * visual).toDp() }) else Modifier)
                .fillMaxWidth(shown)
                .height(3.dp)
                .clip(CircleShape)
                .background(c.seal),
        )
        val knob = if (dragging != null) 18.dp else 14.dp
        Box(
            Modifier
                .offset(x = with(density) { (width * visual).toDp() } - knob / 2)
                .size(knob)
                .clip(CircleShape)
                .background(c.seal)
                .border(2.dp, c.tile, CircleShape),
        )
    }
}

@Composable
private fun Step(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    val c = Ink.colors
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .inkPressScale(press, 0.88f)
            .size(46.dp)
            .clip(CircleShape)
            .border(1.dp, c.hairline, CircleShape)
            .clickable(press, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .alpha(if (enabled) 1f else 0.3f),
        contentAlignment = Alignment.Center,
    ) { InkIcon(icon, tint = c.ink, size = 20.dp) }
}

@Composable
private fun Disc(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
) {
    val press = remember { MutableInteractionSource() }
    Box(
        modifier
            .inkPressScale(press, 0.88f)
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { InkIcon(icon, tint = if (on) Ink.colors.seal else Color.White, size = 20.dp) }
}

@Composable
private fun SpeedPill(
    word: String,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val press = remember { MutableInteractionSource() }
    // The pill is drawn small, but the finger gets 44 points.
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .clickable(press, null, role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        BasicText(
            word.uppercase(),
            Modifier
                .inkPressScale(press, 0.92f)
                .clip(CircleShape)
                .border(1.dp, c.hairline, CircleShape)
                .indication(press, LocalIndication.current)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            style = InkText.kicker().copy(color = c.ink),
        )
    }
}
