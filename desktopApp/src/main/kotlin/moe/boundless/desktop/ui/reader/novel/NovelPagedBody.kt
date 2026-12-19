package moe.boundless.desktop.ui.reader.novel

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.model.reader.novel.ProseSlice
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.reader.WheelPager
import moe.boundless.desktop.ui.reader.comic.isPreciseWheel
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ViewportReport
import kotlin.math.ceil
import kotlin.math.min

private const val SPREAD_MIN_WIDTH_DP = 900.0
private const val GUTTER_DP = 48.0

/** The laid out pages of a chapter, the way the page, the spread and the keys see them. */
private class Paging(
    val pages: List<List<ProseSlice>>,
    val perScreen: Int,
) {
    val screens: Int get() = ceil(pages.size.toDouble() / perScreen).toInt().coerceAtLeast(1)

    fun firstPage(screen: Int): Int = (screen * perScreen).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
}

/**
 * The text as fixed pages: broken into pages by the shared pagination over this window's own text measure, one page or a spread of two
 * side by side in a wide window. A page turn comes from the holder as a command (the keys, the mouse wheel and a click at either edge
 * all go through it), so the edge of the chapter is the holder's to cross.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun NovelPagedBody(
    text: NovelText,
    look: NovelLook,
    rtl: Boolean,
    showPageNumber: Boolean,
    decor: NovelDecor,
    selection: NovelSelection,
    command: ReaderCommandRequest?,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestEvent by rememberUpdatedState(onEvent)
    val document = remember(text.paragraphs) { ProseDocument(text.paragraphs) }
    val resolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val wheelPager = remember { WheelPager(if (HostOs.current == HostOs.MacOs) 1f else WheelPager.PRECISE_STEP) }
    var bodyCoordinates: LayoutCoordinates? by remember { mutableStateOf(null) }
    var size by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                bodyCoordinates = it
                size = Offset(it.size.width.toFloat(), it.size.height.toFloat())
            }.onPointerEvent(PointerEventType.Scroll) { event ->
                val delta =
                    event.changes
                        .firstOrNull()
                        ?.scrollDelta
                        ?.y ?: 0f
                if (delta != 0f) {
                    val precise = HostOs.current == HostOs.MacOs || isPreciseWheel(delta)
                    val step = wheelPager.feed(delta, precise, System.currentTimeMillis())
                    if (step != 0) latestEvent(ReaderEvent.StepPage(forward = step > 0))
                }
            },
    ) {
        val widthDp = maxWidth.value.toDouble()
        val heightDp = maxHeight.value.toDouble()
        val spread = look.dualPage && widthDp >= SPREAD_MIN_WIDTH_DP && widthDp > heightDp
        val perScreen = if (spread) 2 else 1
        val gutter = if (spread) GUTTER_DP else 0.0
        val columnWidth = min(look.measureDp.toDouble(), (widthDp - 2 * look.sideDp - gutter) / perScreen).coerceAtLeast(MIN_COLUMN_DP)
        val textHeight = (heightDp - look.topDp - look.bottomDp).coerceAtLeast(MIN_COLUMN_DP)

        val paging by produceState<Paging?>(null, text.chapterId, text.paragraphs, look, columnWidth, textHeight, perScreen) {
            val pages =
                withContext(Dispatchers.Default) {
                    val measurer = TextMeasurer(resolver, density, direction)
                    ProsePagination.paginate(
                        text.paragraphs,
                        ComposeMeasurer(measurer, look.indentedStyle, density),
                        columnWidth,
                        textHeight,
                        look.paragraphSpacingDp.toDouble(),
                    )
                }
            value = Paging(pages, perScreen)
        }

        val shown = paging
        if (shown == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppSpinner() }
        } else {
            PagedContent(
                text = text,
                look = look,
                rtl = rtl,
                showPageNumber = showPageNumber,
                decor = decor,
                selection = selection,
                paging = shown,
                document = document,
                command = command,
                columnWidth = columnWidth.dp,
                gutter = gutter.dp,
                onEvent = onEvent,
                onTapAt = { window ->
                    val coordinates = bodyCoordinates
                    if (coordinates != null && size.x > 0f && size.y > 0f) {
                        val local = coordinates.windowToLocal(window)
                        latestEvent(ReaderEvent.Tap((local.x / size.x).toDouble(), (local.y / size.y).toDouble()))
                    }
                },
            )
        }
    }
}

@Composable
private fun PagedContent(
    text: NovelText,
    look: NovelLook,
    rtl: Boolean,
    showPageNumber: Boolean,
    decor: NovelDecor,
    selection: NovelSelection,
    paging: Paging,
    document: ProseDocument,
    command: ReaderCommandRequest?,
    columnWidth: Dp,
    gutter: Dp,
    onEvent: (ReaderEvent) -> Unit,
    onTapAt: (Offset) -> Unit,
) {
    val latestEvent by rememberUpdatedState(onEvent)
    var screen by remember(text.chapterId) { mutableIntStateOf(0) }
    // The place the reader is at survives a new layout: a window resize or a size change finds the same text again.
    var anchor by remember(text.chapterId) { mutableStateOf(ProseAnchor(0, 0)) }
    var landed by remember(text.chapterId) { mutableStateOf(text.landing == null || text.landing?.chapterId != text.chapterId) }
    val landing = text.landing

    LaunchedEffect(paging, landing?.id) {
        if (landing != null && landing.chapterId == text.chapterId && !landed) {
            anchor = document.anchorAt(landing.fraction ?: 0.0)
            screen = ProsePagination.pageOf(paging.pages, anchor) / paging.perScreen
            landed = true
            latestEvent(ReaderEvent.LandingHandled(landing.id))
        } else if (landing != null) {
            landed = true
            latestEvent(ReaderEvent.LandingHandled(landing.id))
        } else {
            screen = (ProsePagination.pageOf(paging.pages, anchor) / paging.perScreen).coerceIn(0, paging.screens - 1)
        }
    }

    LaunchedEffect(command?.id) {
        val request = command ?: return@LaunchedEffect
        val last = paging.screens - 1
        when (val c = request.command) {
            is ReaderCommand.TurnPage -> {
                screen = (screen + if (c.forward) 1 else -1).coerceIn(0, last)
            }

            is ReaderCommand.ShowPage -> {
                if (c.chapterId == text.chapterId) screen = c.page.coerceIn(0, last)
            }

            is ReaderCommand.ScrollToFraction -> {
                if (c.chapterId == text.chapterId) {
                    screen = (ProsePagination.pageOf(paging.pages, document.anchorAt(c.fraction)) / paging.perScreen).coerceIn(0, last)
                }
            }

            else -> {}
        }
        latestEvent(ReaderEvent.CommandHandled(request.id))
    }

    // The anchor follows the page the reader turned to; a reflow keeps the anchor and moves the page.
    LaunchedEffect(screen, paging, landed) {
        if (!landed) return@LaunchedEffect
        selection.clear()
        anchor = ProsePagination.anchorAt(paging.pages, paging.firstPage(screen))
    }

    LaunchedEffect(paging, landed, text.chapterId) {
        if (!landed) return@LaunchedEffect
        val reporter = NovelReporter { latestEvent(it) }
        snapshotFlow { screen }.collectLatest { current ->
            val top = ProsePagination.anchorAt(paging.pages, paging.firstPage(current))
            val next =
                ReaderEvent.NovelViewport(top.paragraph, top.offset, document.fractionOf(top), current, paging.screens)
            if (!reporter.offer(next, settled = false)) {
                delay(ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS)
                reporter.offer(next, settled = true)
            }
        }
    }

    LaunchedEffect(text.currentMatch, text.matches) {
        val hit = text.matches.getOrNull(text.currentMatch) ?: return@LaunchedEffect
        val target = ProsePagination.pageOf(paging.pages, ProseAnchor(hit.paragraph, hit.start)) / paging.perScreen
        screen = target.coerceIn(0, paging.screens - 1)
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onTap = { at -> onTapAt(at) })
        },
    ) {
        val order = (0 until paging.perScreen).toList().let { if (rtl) it.reversed() else it }
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = look.topDp.dp),
            horizontalArrangement = Arrangement.spacedBy(gutter),
        ) {
            for (slot in order) {
                val index = screen.coerceIn(0, paging.screens - 1) * paging.perScreen + slot
                val slices = paging.pages.getOrNull(index).orEmpty()
                Column(Modifier.width(columnWidth)) {
                    slices.forEachIndexed { position, slice ->
                        ProseParagraph(
                            paragraph = slice.paragraph,
                            text = text.paragraphs[slice.paragraph],
                            decorations = decor.of(slice.paragraph),
                            style = if (slice.startsParagraph) look.indentedStyle else look.style,
                            selection = selection,
                            onTap = onTapAt,
                            start = slice.startOffset,
                            end = slice.endOffset,
                            modifier =
                                Modifier.padding(
                                    top =
                                        if (position > 0 &&
                                            slice.startsParagraph
                                        ) {
                                            look.paragraphSpacingDp.dp
                                        } else {
                                            0.dp
                                        },
                                ),
                        )
                    }
                }
            }
        }
        if (showPageNumber) {
            BasicText(
                NovelReaderText.place(screen.coerceIn(0, paging.screens - 1), paging.screens),
                style = TextStyle(color = look.muted, fontSize = FOOT_SP.sp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = FOOT_PADDING.dp),
            )
        }
    }
}

private const val MIN_COLUMN_DP = 120.0
private const val FOOT_SP = 12
private const val FOOT_PADDING = 24

// The lines of a paragraph as the text engine of this window breaks them, which the shared pagination turns into pages.
private class ComposeMeasurer(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    private val density: Density,
) : ParagraphMeasurer {
    override fun lines(
        text: String,
        width: Double,
    ): List<LineMetric> {
        if (text.isEmpty()) return emptyList()
        val result =
            measurer.measure(
                AnnotatedString(text),
                style,
                constraints = Constraints(maxWidth = (width * density.density).toInt().coerceAtLeast(1)),
                density = density,
            )
        val scale = density.density.toDouble()
        return List(result.lineCount) { line ->
            LineMetric(
                start = result.getLineStart(line),
                end = result.getLineEnd(line),
                height = (result.getLineBottom(line) - result.getLineTop(line)) / scale,
            )
        }
    }
}
