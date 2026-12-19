package moe.boundless.ui.app.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.reader_chrome_auto
import moe.boundless.ui.app.resources.reader_chrome_back
import moe.boundless.ui.app.resources.reader_chrome_bookmark_add
import moe.boundless.ui.app.resources.reader_chrome_bookmark_remove
import moe.boundless.ui.app.resources.reader_chrome_chapters
import moe.boundless.ui.app.resources.reader_chrome_comments
import moe.boundless.ui.app.resources.reader_chrome_direction
import moe.boundless.ui.app.resources.reader_chrome_faster
import moe.boundless.ui.app.resources.reader_chrome_find
import moe.boundless.ui.app.resources.reader_chrome_incognito
import moe.boundless.ui.app.resources.reader_chrome_jump
import moe.boundless.ui.app.resources.reader_chrome_listen
import moe.boundless.ui.app.resources.reader_chrome_mark
import moe.boundless.ui.app.resources.reader_chrome_marks
import moe.boundless.ui.app.resources.reader_chrome_mode
import moe.boundless.ui.app.resources.reader_chrome_more
import moe.boundless.ui.app.resources.reader_chrome_next_chapter
import moe.boundless.ui.app.resources.reader_chrome_paged
import moe.boundless.ui.app.resources.reader_chrome_pages
import moe.boundless.ui.app.resources.reader_chrome_pages_left
import moe.boundless.ui.app.resources.reader_chrome_previous_chapter
import moe.boundless.ui.app.resources.reader_chrome_progress
import moe.boundless.ui.app.resources.reader_chrome_scroll
import moe.boundless.ui.app.resources.reader_chrome_settings
import moe.boundless.ui.app.resources.reader_chrome_slower
import moe.boundless.ui.app.resources.reader_chrome_strip
import moe.boundless.ui.app.resources.reader_chrome_translate
import moe.boundless.ui.app.resources.reader_chrome_translating
import moe.boundless.ui.app.resources.reader_chrome_vertical
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.mintCoverDisc
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The words the dock and the bars say are kept in English in the model; they are put into the reader's language where they are drawn. */
@Composable
internal fun chromeWord(english: String): String =
    when (english) {
        "Find" -> stringResource(Res.string.reader_chrome_find)
        "Auto" -> stringResource(Res.string.reader_chrome_auto)
        "Settings" -> stringResource(Res.string.reader_chrome_settings)
        "Chapters" -> stringResource(Res.string.reader_chrome_chapters)
        "Mode" -> stringResource(Res.string.reader_chrome_mode)
        "Direction" -> stringResource(Res.string.reader_chrome_direction)
        "Back" -> stringResource(Res.string.reader_chrome_back)
        "Incognito" -> stringResource(Res.string.reader_chrome_incognito)
        "Remove bookmark" -> stringResource(Res.string.reader_chrome_bookmark_remove)
        "Bookmark this page" -> stringResource(Res.string.reader_chrome_bookmark_add)
        "More" -> stringResource(Res.string.reader_chrome_more)
        "Jump to page" -> stringResource(Res.string.reader_chrome_jump)
        "Slower" -> stringResource(Res.string.reader_chrome_slower)
        "Faster" -> stringResource(Res.string.reader_chrome_faster)
        "Previous chapter" -> stringResource(Res.string.reader_chrome_previous_chapter)
        "Next chapter" -> stringResource(Res.string.reader_chrome_next_chapter)
        "Reading progress" -> stringResource(Res.string.reader_chrome_progress)
        "Strip" -> stringResource(Res.string.reader_chrome_strip)
        "Vertical" -> stringResource(Res.string.reader_chrome_vertical)
        "Paged" -> stringResource(Res.string.reader_chrome_paged)
        "Translate" -> stringResource(Res.string.reader_chrome_translate)
        "Comments" -> stringResource(Res.string.reader_chrome_comments)
        "Listen" -> stringResource(Res.string.reader_chrome_listen)
        "Pages" -> stringResource(Res.string.reader_chrome_pages)
        "Scroll" -> stringResource(Res.string.reader_chrome_scroll)
        "Mark" -> stringResource(Res.string.reader_chrome_mark)
        "Marks" -> stringResource(Res.string.reader_chrome_marks)
        else -> english
    }

/** One word in the dock's tool row: what it asks, what it says, and whether it is on (auto scroll playing, read aloud speaking). */
@Immutable
public class ReaderTool(
    public val action: ReaderChromeAction,
    public val word: String,
    public val on: Boolean = false,
)

/**
 * The speeds a hold on Auto offers: the named [presets] (word and value), the one [chosen] if the speed is one of them, the speed
 * in words, and the values one step [slower] and [faster].
 */
@Immutable
public class ReaderSpeed(
    public val presets: List<Pair<String, Double>>,
    public val chosen: Double?,
    public val label: String,
    public val slower: Double,
    public val faster: Double,
)

/** What the reader's controls show: where the reader is, and which of the controls apply. */
@Immutable
public class ReaderChromeModel(
    public val title: String,
    public val chapter: String,
    public val page: Int,
    public val pages: Int,
    public val novel: Boolean,
    public val hasPrevious: Boolean = true,
    public val hasNext: Boolean = true,
    public val bookmarked: Boolean = false,
    public val autoScrolling: Boolean = false,
    public val incognito: Boolean = false,
    public val timeLeft: String? = null,
    public val clock: String? = null,
    public val battery: Int? = null,
    /** The share of the chapter read; a paged chapter's is worked out from [page] when null. */
    progress: Float? = null,
    /** The folio shows a percent (a novel, a strip) instead of a page of [pages]. */
    public val percent: Boolean = novel,
    tools: List<ReaderTool>? = null,
    /** A reader that runs on into the next chapter by itself has no chapter steps. */
    public val chapterSteps: Boolean = true,
    /** Right to left: the ruler fills from the right. */
    public val reverse: Boolean = false,
    public val showBookmark: Boolean = true,
    /** The dim line while the controls are hidden; hosts that draw their own information bar turn it off. */
    public val statusLine: Boolean = true,
    /** A tap on the folio opens the jump to page dialog. */
    public val opensJump: Boolean = false,
    /** Where one is, for a screen reader. */
    public val valueText: String? = null,
    /** The speed row a hold on Auto opens, or null where there is none. */
    public val speed: ReaderSpeed? = null,
    /** The share of the chapter translated while a translation runs, or null. */
    public val translating: Float? = null,
) {
    public val fraction: Float = progress ?: if (pages <= 1) 0f else ((page - 1).toFloat() / (pages - 1)).coerceIn(0f, 1f)

    public val tools: List<ReaderTool> =
        tools ?: if (novel) {
            listOf(
                ReaderTool(ReaderChromeAction.FontSmaller, "Aa\u2212"),
                ReaderTool(ReaderChromeAction.FontLarger, "Aa+"),
                ReaderTool(ReaderChromeAction.Find, "Find"),
                ReaderTool(ReaderChromeAction.AutoScroll, "Auto", autoScrolling),
                ReaderTool(ReaderChromeAction.Settings, "Settings"),
            )
        } else {
            listOf(
                ReaderTool(ReaderChromeAction.Chapters, "Chapters"),
                ReaderTool(ReaderChromeAction.Mode, "Mode"),
                ReaderTool(ReaderChromeAction.Direction, "Direction"),
                ReaderTool(ReaderChromeAction.AutoScroll, "Auto", autoScrolling),
                ReaderTool(ReaderChromeAction.Settings, "Settings"),
            )
        }
}

/** Each thing the controls can ask the reader to do. */
public enum class ReaderChromeAction {
    Back,
    Bookmark,
    More,
    Previous,
    Next,
    AutoScroll,
    Mode,
    Direction,
    Chapters,
    Comments,
    Settings,
    FontSmaller,
    FontLarger,
    Find,
    Translate,
    Layout,
    ReadAloud,
    Marks,
    Jump,
    Fullscreen,
}

/**
 * The Mint reader controls over the page. Top: back, the chapter in mono over the title, bookmark and more on discs, over a fade
 * that keeps them readable on any page. Bottom: a solid panel with where one is, a hairline scrubber in the accent, previous and next
 * either side of auto-scroll, and a row of mono tools (comic: mode, direction, chapters, comments, settings; novel: text size,
 * find, translate, settings). Hidden, only a mono status line stays at the foot.
 */
@Composable
public fun MintReaderChrome(
    model: ReaderChromeModel,
    visible: Boolean,
    onAction: (ReaderChromeAction) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onScrub: (Float) -> Unit = {},
    onHold: (ReaderChromeAction) -> Unit = {},
    onSpeed: (Double) -> Unit = {},
) {
    Box(modifier.fillMaxSize()) {
        MintReaderTop(model, visible, onAction, Modifier.align(Alignment.TopCenter), contentPadding)
        MintReaderDock(model, visible, onAction, Modifier.align(Alignment.BottomCenter), contentPadding, onScrub, onHold, onSpeed)
    }
}

/** The top half of [MintReaderChrome] alone, for a host that lays the two halves out itself (iOS, over its own reader). */
@Composable
public fun MintReaderTop(
    model: ReaderChromeModel,
    visible: Boolean,
    onAction: (ReaderChromeAction) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    AnimatedVisibility(
        visible,
        modifier,
        enter = fadeIn(tween(MintMotion.PRESS_MS)) + slideInVertically(tween(MintMotion.PRESS_MS)) { -it / 3 },
        exit = fadeOut(tween(MintMotion.PRESS_MS)) + slideOutVertically(tween(MintMotion.PRESS_MS)) { -it / 3 },
    ) { Top(model, onAction, contentPadding) }
}

/** The bottom half of [MintReaderChrome] alone: the dock, and the status line while hidden. */
@Composable
public fun MintReaderDock(
    model: ReaderChromeModel,
    visible: Boolean,
    onAction: (ReaderChromeAction) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onScrub: (Float) -> Unit = {},
    onHold: (ReaderChromeAction) -> Unit = {},
    onSpeed: (Double) -> Unit = {},
) {
    Box(modifier) {
        AnimatedVisibility(
            visible,
            enter = fadeIn(tween(MintMotion.PRESS_MS)) + slideInVertically(tween(MintMotion.PRESS_MS)) { it / 3 },
            exit = fadeOut(tween(MintMotion.PRESS_MS)) + slideOutVertically(tween(MintMotion.PRESS_MS)) { it / 3 },
        ) { Dock(model, onAction, onHold, onScrub, onSpeed, contentPadding) }
        AnimatedVisibility(
            !visible && model.statusLine,
            enter = fadeIn(tween(MintMotion.PRESS_MS)),
            exit = fadeOut(tween(MintMotion.PRESS_MS)),
        ) { StatusLine(model, contentPadding) }
    }
}

@Composable
private fun Top(
    model: ReaderChromeModel,
    onAction: (ReaderChromeAction) -> Unit,
    padding: PaddingValues,
) {
    val fonts = LocalMintFonts.current
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (model.novel) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier)
            .background(
                // Text under a see-through bar fights the title, so a novel's bar is solid with a hairline; a picture only needs a fade.
                if (model.novel) {
                    SolidColor(MintColors.Page)
                } else {
                    // Strong enough at the words that a white page under them never washes the title out.
                    Brush.verticalGradient(
                        0f to MintColors.Page.copy(alpha = 0.94f),
                        0.6f to MintColors.Page.copy(alpha = 0.78f),
                        1f to Color.Transparent,
                    )
                },
            ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = padding.calculateTopPadding())
                .padding(
                    start = MintMetrics.Gutter - 12.dp,
                    end = MintMetrics.Gutter - 12.dp,
                    top = 6.dp,
                    bottom = if (model.novel) 10.dp else 40.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Disc(chromeWord("Back"), { onAction(ReaderChromeAction.Back) }) { Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f)) }
            Column(
                Modifier.weight(1f).clickable(role = Role.Button) { onAction(ReaderChromeAction.Chapters) },
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MonoLabel(model.chapter, color = MintColors.Bone)
                    if (model.incognito) MonoLabel(chromeWord("Incognito"), color = LocalMintAccent.current)
                    model.translating?.let {
                        MonoLabel(
                            stringResource(Res.string.reader_chrome_translating, "${(it * 100).toInt()}%"),
                            color = LocalMintAccent.current,
                        )
                    }
                }
                BasicText(model.title, style = MintType.title(fonts).copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (model.showBookmark) {
                Disc(
                    chromeWord(if (model.bookmarked) "Remove bookmark" else "Bookmark this page"),
                    { onAction(ReaderChromeAction.Bookmark) },
                ) {
                    Bookmark(model.bookmarked)
                }
            }
            Disc(chromeWord("More"), { onAction(ReaderChromeAction.More) }) { Dots() }
        }
        if (model.novel) Hairline(Modifier.align(Alignment.BottomCenter))
        model.translating?.let { share ->
            val accent = LocalMintAccent.current
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = if (model.novel) 0.dp else 30.dp)
                    .fillMaxWidth(share.coerceIn(0.02f, 1f))
                    .height(2.dp)
                    .background(accent),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Dock(
    model: ReaderChromeModel,
    onAction: (ReaderChromeAction) -> Unit,
    onHold: (ReaderChromeAction) -> Unit,
    onScrub: (Float) -> Unit,
    onSpeed: (Double) -> Unit,
    padding: PaddingValues,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    // A hold on Auto opens the speed row in the dock itself, right above the tools; another hold closes it.
    var speedOpen by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MintColors.Page)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(bottom = padding.calculateBottomPadding()),
    ) {
        Hairline()
        // Where one is, set like a folio: the page as a big figure, the chapter and what is left in mono on the right.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter).padding(top = 16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Row(
                Modifier
                    .then(
                        if (model.opensJump) {
                            Modifier.clickable(onClickLabel = chromeWord("Jump to page"), role = Role.Button) {
                                onAction(ReaderChromeAction.Jump)
                            }
                        } else {
                            Modifier
                        },
                    ).semantics { model.valueText?.let { contentDescription = it } },
                verticalAlignment = Alignment.Bottom,
            ) {
                val figure = if (model.percent) "${(model.fraction * 100).toInt()}" else "${model.page}"
                BasicText(figure, style = MintType.display(fonts).copy(fontSize = 34.sp))
                MonoLabel(if (model.percent) "%" else "/ ${model.pages}", Modifier.padding(start = 6.dp, bottom = 2.dp))
            }
            Box(Modifier.weight(1f))
            // The chapter is already named in the top bar, so the dock says what is left of it.
            val left = (model.pages - model.page).coerceAtLeast(0)
            val pagesLeft = pluralStringResource(Res.plurals.reader_chrome_pages_left, left, left)
            val note = if (model.percent) model.timeLeft else pagesLeft
            note?.let { MonoLabel(it, Modifier.padding(bottom = 2.dp)) }
        }
        // The ruler between the two chapter steps: a tick a page, the read ones in bone, the page one is on standing tall in the accent.
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = MintMetrics.Gutter - 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (model.chapterSteps) Step(model.hasPrevious, back = true) { onAction(ReaderChromeAction.Previous) }
            Ruler(model, onScrub, Modifier.weight(1f).padding(horizontal = if (model.chapterSteps) 0.dp else 12.dp))
            if (model.chapterSteps) Step(model.hasNext, back = false) { onAction(ReaderChromeAction.Next) }
        }
        Hairline(Modifier.padding(horizontal = MintMetrics.Gutter))
        val speed = model.speed
        AnimatedVisibility(speedOpen && speed != null) {
            if (speed != null) SpeedRow(speed, onSpeed)
        }
        // Five words share the width; more scroll sideways at their own width.
        val fits = model.tools.size <= 5 && LocalDensity.current.fontScale <= 1.3f
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (fits) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                .padding(horizontal = MintMetrics.Gutter - 10.dp),
        ) {
            model.tools.forEach { tool ->
                Row(
                    Modifier
                        .then(if (fits) Modifier.weight(1f) else Modifier.padding(horizontal = 12.dp))
                        .heightIn(min = 48.dp)
                        .combinedClickable(
                            role = Role.Button,
                            onLongClick = {
                                if (tool.action == ReaderChromeAction.AutoScroll && model.speed != null) speedOpen = !speedOpen
                                onHold(tool.action)
                            },
                        ) { onAction(tool.action) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (tool.on) {
                        Box(
                            Modifier
                                .padding(end = 6.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                    }
                    MonoLabel(chromeWord(tool.word), color = if (tool.on) MintColors.Bone else MintColors.Body)
                }
            }
        }
    }
}

/** The speeds of auto play in one mono row: the named ones, then slower, the speed itself and faster. */
@Composable
private fun SpeedRow(
    speed: ReaderSpeed,
    onSpeed: (Double) -> Unit,
) {
    val accent = LocalMintAccent.current
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter - 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            speed.presets.forEach { (word, value) ->
                val on = speed.chosen == value
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button) { onSpeed(value) },
                    contentAlignment = Alignment.Center,
                ) { MonoLabel(word, color = if (on) accent else MintColors.Body) }
            }
            SpeedStep("\u2212", chromeWord("Slower")) { onSpeed(speed.slower) }
            MonoLabel(speed.label, Modifier.padding(horizontal = 4.dp), color = MintColors.Bone)
            SpeedStep("+", chromeWord("Faster")) { onSpeed(speed.faster) }
        }
        Hairline(Modifier.padding(horizontal = MintMetrics.Gutter))
    }
}

@Composable
private fun SpeedStep(
    sign: String,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { MonoLabel(sign, color = MintColors.Bone) }
}

/** Previous or next chapter, on a 44 dp target: a thin arrow, dimmed where there is no chapter that way. */
@Composable
private fun Step(
    enabled: Boolean,
    back: Boolean,
    onClick: () -> Unit,
) {
    val label = chromeWord(if (back) "Previous chapter" else "Next chapter")
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (enabled) MintColors.Bone else MintColors.Dim.copy(alpha = 0.4f)
        Arrow(ink, Modifier.size(14.dp).then(if (back) Modifier.rotate(180f) else Modifier))
    }
}

/**
 * The scrubber as a printer's ruler: one tick a page (a tick a percent for text, every fifth one taller), read ticks in bone, the
 * rest in the line colour, and the place one is on as a tall accent mark. A tap or a drag sends the place under the finger.
 */
@Composable
private fun Ruler(
    model: ReaderChromeModel,
    onScrub: (Float) -> Unit,
    modifier: Modifier,
) {
    val accent = LocalMintAccent.current
    val scrub by rememberUpdatedState(onScrub)
    val steps = if (model.percent) 50 else model.pages.coerceIn(2, 120)
    val readingProgress = chromeWord("Reading progress")
    Canvas(
        modifier
            .height(48.dp)
            .pointerInput(model.reverse) { detectTapGestures { scrub(share(it.x / size.width, model.reverse)) } }
            .pointerInput(model.reverse) {
                detectHorizontalDragGestures { change, _ -> scrub(share(change.position.x / size.width, model.reverse)) }
            }.semantics {
                contentDescription = readingProgress
                model.valueText?.let { stateDescription = it }
                progressBarRangeInfo = ProgressBarRangeInfo(model.fraction, 0f..1f)
                setProgress {
                    scrub(it.coerceIn(0f, 1f))
                    true
                }
            },
    ) {
        val mid = size.height / 2
        val gap = size.width / (steps - 1)
        val here = model.fraction * (steps - 1)
        val thin = 1.dp.toPx()

        // Right to left reads from the right edge.
        fun at(i: Float) = if (model.reverse) size.width - i * gap else i * gap
        for (i in 0 until steps) {
            val x = at(i.toFloat())
            val major = i % 5 == 0 || i == steps - 1
            val half = (if (major) 7.dp else 4.dp).toPx()
            val ink = if (i <= here) MintColors.Bone.copy(alpha = 0.85f) else MintColors.Line
            drawLine(ink, Offset(x, mid - half), Offset(x, mid + half), thin)
        }
        val x = at(here)
        drawLine(accent, Offset(x, mid - 15.dp.toPx()), Offset(x, mid + 15.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
        drawCircle(accent, 3.dp.toPx(), Offset(x, mid - 15.dp.toPx()))
    }
}

/** Shown while the controls are hidden: chapter, page, clock and battery in one dim mono line. */
@Composable
private fun StatusLine(
    model: ReaderChromeModel,
    padding: PaddingValues,
) {
    val parts =
        listOfNotNull(
            model.chapter,
            if (model.percent) "${(model.fraction * 100).toInt()}%" else "${model.page} / ${model.pages}",
            model.timeLeft,
            model.clock,
            model.battery?.let { "$it%" },
        )
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, MintColors.Page.copy(alpha = 0.9f))))
            .padding(bottom = padding.calculateBottomPadding() + 6.dp, top = 14.dp),
        contentAlignment = Alignment.Center,
    ) { MonoLabel(parts.joinToString("  /  "), color = MintColors.Body) }
}

private fun share(
    x: Float,
    reverse: Boolean,
): Float = (if (reverse) 1f - x else x).coerceIn(0f, 1f)

@Composable
internal fun Disc(
    label: String,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .mintCoverDisc()
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun Bookmark(filled: Boolean) {
    val accent = LocalMintAccent.current
    Canvas(Modifier.size(width = 12.dp, height = 16.dp)) {
        val mark =
            Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height)
                lineTo(size.width / 2, size.height * 0.72f)
                lineTo(0f, size.height)
                close()
            }
        if (filled) drawPath(mark, accent) else drawPath(mark, MintColors.Bone, style = Stroke(1.5.dp.toPx()))
    }
}

@Composable
private fun Dots() {
    Canvas(Modifier.size(width = 18.dp, height = 4.dp)) {
        val r = size.height / 2
        listOf(r, size.width / 2, size.width - r).forEach { drawCircle(MintColors.Bone, r, Offset(it, r)) }
    }
}
