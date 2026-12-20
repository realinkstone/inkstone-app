package app.inkstone.ios.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.model.reader.novel.ProseSlice
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.rules.ViewportReport
import platform.UIKit.UIPasteboard
import kotlin.math.ceil
import kotlin.math.min

/**
 * A novel in the reader's own look: the font, size, line height, margins, justify, indent and page colours of the settings, as a
 * scrolling column or as pages that turn. Marks and find hits are drawn over the text; with Show Actions On Long Tap a long press
 * selects a word and a drag widens it, and a bar offers Highlight, Note, Copy and Share.
 */
@Composable
internal fun NovelReader(
    text: NovelText,
    settings: NovelReaderSettings,
    navigation: ChapterNavigationSettings,
    appIsDark: Boolean,
    selectable: Boolean,
    command: ReaderCommandRequest?,
    autoScroll: ReaderAutoScroll,
    resume: ReaderLanding?,
    canPrevious: Boolean,
    progress: Double,
    send: (ReaderEvent) -> Unit,
    insets: PaddingValues,
) {
    val latest by rememberUpdatedState(send)
    val look = remember(settings, appIsDark) { NovelLook.of(settings, appIsDark) }
    val selection = remember(text.chapterId) { NovelSelectionState { latest(it) } }
    val marks = remember(text.paragraphs, text.marks) { NovelDecor.marksOf(text.paragraphs, text.marks) }
    val decor = NovelDecor.build(marks, text.matches, text.currentMatch, selection.range)
    val density = LocalDensity.current.density
    val paged = settings.readingMode.isPaged
    val pull = remember(density, paged) { ChapterPull(density, paged) }
    pull.horizontal = paged
    pull.forwardSign = if (paged && settings.readingMode.isRtl) 1f else -1f
    pull.configure(navigation, canPrevious, canNext = text.nextLabel != null)
    val activity = remember { ActivityThrottle { latest(it) } }
    var noting by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(look.page)
            .touchWatch { down ->
                latest(ReaderEvent.TouchingPages(down))
                if (down) activity.touch() else pull.lift { latest(it) }
            }.pointerInput(selectable) {
                detectTapGestures(
                    onTap = { at ->
                        if (selection.range != null) {
                            selection.clear()
                        } else {
                            latest(ReaderEvent.Tap(at.x.toDouble() / size.width, at.y.toDouble() / size.height))
                        }
                    },
                    onLongPress =
                        if (selectable) {
                            null
                        } else {
                            { at -> latest(ReaderEvent.Tap(at.x.toDouble() / size.width, at.y.toDouble() / size.height, longTap = true)) }
                        },
                )
            },
    ) {
        if (paged) {
            NovelPagedBody(text, look, settings, decor, selection, selectable, command, resume, pull, insets) { latest(it) }
        } else {
            NovelScrollBody(text, look, settings, decor, selection, selectable, command, autoScroll, resume, pull, insets, progress) {
                latest(it)
            }
        }
        if (settings.dimmerEnabled) {
            val alpha = (settings.dimmerOpacity / PERCENT).toFloat().coerceIn(0f, MAX_DIM)
            Box(Modifier.fillMaxSize().background(Color(settings.dimmerColor.argb).copy(alpha = alpha)))
        }
        ChapterPullHint(pull.hint, text.nextLabel, text.previousLabel, insets)
        val range = selection.range
        if (range != null && !noting) {
            SelectionBar(
                insets = insets,
                onHighlight = {
                    latest(ReaderEvent.AddHighlight)
                    selection.clear()
                },
                onNote = { noting = true },
                onCopy = {
                    UIPasteboard.generalPasteboard.string = quoteOf(text, range)
                    selection.clear()
                },
                onShare = {
                    PageImages.shareText(quoteOf(text, range))
                    selection.clear()
                },
                onClose = { selection.clear() },
            )
        }
        if (noting) {
            NoteDialog(
                insets = insets,
                onSave = { note ->
                    latest(ReaderEvent.AddNote(note))
                    noting = false
                    selection.clear()
                },
                onCancel = { noting = false },
            )
        }
    }
}

private fun quoteOf(
    text: NovelText,
    range: SelectionRange,
): String {
    val paragraph = text.paragraphs.getOrNull(range.paragraph) ?: return ""
    return paragraph.substring(range.start.coerceIn(0, paragraph.length), range.end.coerceIn(0, paragraph.length))
}

// ---- Scroll ----

private const val HEADER_ITEMS = 1
private const val MIN_EXTENT = 1.0
private const val LINES_PER_STEP = 3
private const val LINE_RATIO = 1.55f
private const val NANOS_PER_SECOND = 1_000_000_000.0
private const val PERCENT = 100.0
private const val MAX_DIM = 0.9f

@Composable
private fun NovelScrollBody(
    text: NovelText,
    look: NovelLook,
    settings: NovelReaderSettings,
    decor: NovelDecor,
    selection: NovelSelectionState,
    selectable: Boolean,
    command: ReaderCommandRequest?,
    autoScroll: ReaderAutoScroll,
    resume: ReaderLanding?,
    pull: ChapterPull,
    insets: PaddingValues,
    progress: Double,
    send: (ReaderEvent) -> Unit,
) {
    val list = rememberLazyListState()
    val document = remember(text.paragraphs) { ProseDocument(text.paragraphs) }
    val density = LocalDensity.current.density
    var landed by remember(text.chapterId) { mutableStateOf(false) }

    LaunchedEffect(text.landing?.id, text.chapterId) {
        val landing = text.landing
        if (landing != null) {
            if (landing.chapterId == text.chapterId) land(list, document, landing.fraction ?: 0.0)
            send(ReaderEvent.LandingHandled(landing.id))
        } else if (resume != null && resume.chapterId == text.chapterId && !landed) {
            land(list, document, resume.fraction ?: 0.0)
        }
        landed = true
    }

    LaunchedEffect(command?.id) {
        val request = command ?: return@LaunchedEffect
        val view =
            list.layoutInfo.viewportSize.height
                .toFloat()
        when (val c = request.command) {
            is ReaderCommand.ScrollViewport -> {
                list.animateScrollBy((if (c.forward) 1f else -1f) * view * c.fraction.toFloat())
            }

            is ReaderCommand.TurnPage -> {
                list.animateScrollBy((if (c.forward) 1f else -1f) * view * TURN_SHARE)
            }

            is ReaderCommand.ScrollLine -> {
                list.animateScrollBy((if (c.forward) 1f else -1f) * look.sizeSp * density * LINE_RATIO * LINES_PER_STEP)
            }

            is ReaderCommand.ScrollToFraction -> {
                if (c.chapterId == text.chapterId) land(list, document, c.fraction)
            }

            else -> {}
        }
        send(ReaderEvent.CommandHandled(request.id))
    }

    LaunchedEffect(autoScroll.playing, autoScroll.pointsPerSecond) {
        if (!autoScroll.playing || autoScroll.pointsPerSecond <= 0.0) return@LaunchedEffect
        var last = 0L
        var carry = 0.0
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) carry += autoScroll.pointsPerSecond * density * (now - last) / NANOS_PER_SECOND
                last = now
            }
            val whole = carry.toInt()
            if (whole != 0) {
                carry -= whole
                list.dispatchRawDelta(whole.toFloat())
            }
        }
    }

    LaunchedEffect(text.chapterId, landed, document) {
        if (!landed) return@LaunchedEffect
        val reporter = NovelReporter(send)
        snapshotFlow { positionOf(list, document, density) }.collectLatest { next ->
            if (!reporter.offer(next, settled = false)) {
                delay(ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS)
                reporter.offer(next, settled = true)
            }
        }
    }

    LaunchedEffect(text.currentMatch, text.matches) {
        val hit = text.matches.getOrNull(text.currentMatch) ?: return@LaunchedEffect
        list.animateScrollToItem(hit.paragraph + HEADER_ITEMS)
    }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().nestedScroll(pull.connection),
        contentPadding =
            PaddingValues(
                top = insets.calculateTopPadding() + look.topDp.dp,
                bottom = insets.calculateBottomPadding() + look.bottomDp.dp,
            ),
    ) {
        item(key = "title") {
            Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                BasicText(
                    text.title,
                    style = look.titleStyle,
                    modifier =
                        Modifier
                            .widthIn(max = look.measureDp.dp)
                            .fillMaxWidth()
                            .padding(horizontal = look.sideDp.dp)
                            .padding(bottom = (look.paragraphSpacingDp * 2).dp),
                )
            }
        }
        itemsIndexed(text.paragraphs, key = { index, _ -> "p$index" }) { index, paragraph ->
            Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                ProseParagraph(
                    paragraph = index,
                    text = paragraph,
                    decorations = decor.of(index),
                    style = look.indentedStyle,
                    selection = selection,
                    selectable = selectable,
                    modifier =
                        Modifier
                            .widthIn(max = look.measureDp.dp)
                            .fillMaxWidth()
                            .padding(horizontal = look.sideDp.dp)
                            .padding(bottom = look.paragraphSpacingDp.dp),
                )
            }
        }
        item(key = "end") {
            Column(
                Modifier.fillMaxWidth().padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                text.nextLabel?.let { InkButton("Next: $it", { send(ReaderEvent.NextChapter) }) }
                text.previousLabel?.let { InkButton("Back to $it", { send(ReaderEvent.PreviousChapter) }, kind = InkButtonKind.Ghost) }
            }
        }
    }
    if (settings.showReadingStatus) {
        Box(Modifier.fillMaxSize().padding(insets), Alignment.BottomCenter) {
            BasicText("${(progress * PERCENT).toInt()}%", style = TextStyle(color = look.muted, fontSize = FOOT_SP.sp))
        }
    }
}

private const val TURN_SHARE = 0.9f

// The place the viewport is at: the first paragraph in view and how far into it, the share of the chapter, and how far it scrolls.
private fun positionOf(
    list: LazyListState,
    document: ProseDocument,
    density: Float,
): ReaderEvent.NovelViewport {
    val info = list.layoutInfo
    val paragraphs = document.paragraphs
    val index = list.firstVisibleItemIndex
    val paragraph = (index - HEADER_ITEMS).coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0))
    val sizes = info.visibleItemsInfo
    val first = sizes.firstOrNull()?.size ?: 0
    val within = if (index >= HEADER_ITEMS && first > 0) list.firstVisibleItemScrollOffset.toDouble() / first else 0.0
    val offset = (within * (paragraphs.getOrNull(paragraph)?.length ?: 0)).toInt()
    val atEnd = !list.canScrollForward
    val average = if (sizes.isEmpty()) 0.0 else sizes.sumOf { it.size }.toDouble() / sizes.size
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).toDouble()
    val total = average * info.totalItemsCount
    val extentPx = (total - viewport).coerceAtLeast(0.0)
    val extent = if (atEnd && index == 0 && list.firstVisibleItemScrollOffset == 0) 0.0 else extentPx / density
    val scrolled = if (atEnd) extent else (index * average + list.firstVisibleItemScrollOffset) / density
    val fraction = if (atEnd) 1.0 else document.fractionOf(ProseAnchor(paragraph, offset))
    return ReaderEvent.NovelViewport(
        paragraph = paragraph,
        offset = offset,
        fraction = fraction,
        page = -1,
        pageCount = 0,
        extent = if (extent < MIN_EXTENT) 0.0 else extent,
        scrollOffset = scrolled,
    )
}

private suspend fun land(
    list: LazyListState,
    document: ProseDocument,
    fraction: Double,
) {
    if (fraction <= 0.0) {
        list.scrollToItem(0)
        return
    }
    val anchor = document.anchorAt(fraction)
    list.scrollToItem(anchor.paragraph + HEADER_ITEMS)
    val length = document.paragraphs.getOrNull(anchor.paragraph)?.length ?: 0
    val size =
        list.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == anchor.paragraph + HEADER_ITEMS }
            ?.size ?: 0
    if (length > 0 && size > 0) list.scrollBy(size * (anchor.offset.toFloat() / length))
}

// ---- Paged ----

private const val SPREAD_MIN_WIDTH_DP = 900.0
private const val GUTTER_DP = 48.0
private const val MIN_COLUMN_DP = 120.0
private const val FOOT_SP = 12
private const val FOOT_PADDING = 10

private class Paging(
    val pages: List<List<ProseSlice>>,
    val perScreen: Int,
) {
    val screens: Int get() = ceil(pages.size.toDouble() / perScreen).toInt().coerceAtLeast(1)

    fun firstPage(screen: Int): Int = (screen * perScreen).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
}

@Composable
private fun NovelPagedBody(
    text: NovelText,
    look: NovelLook,
    settings: NovelReaderSettings,
    decor: NovelDecor,
    selection: NovelSelectionState,
    selectable: Boolean,
    command: ReaderCommandRequest?,
    resume: ReaderLanding?,
    pull: ChapterPull,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val document = remember(text.paragraphs) { ProseDocument(text.paragraphs) }
    val resolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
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
        val shown = paging ?: return@BoxWithConstraints
        PagedScreens(text, look, settings, decor, selection, selectable, shown, document, command, resume, pull, columnWidth, gutter, send)
    }
}

@Composable
private fun PagedScreens(
    text: NovelText,
    look: NovelLook,
    settings: NovelReaderSettings,
    decor: NovelDecor,
    selection: NovelSelectionState,
    selectable: Boolean,
    paging: Paging,
    document: ProseDocument,
    command: ReaderCommandRequest?,
    resume: ReaderLanding?,
    pull: ChapterPull,
    columnWidth: Double,
    gutter: Double,
    send: (ReaderEvent) -> Unit,
) {
    val pager = rememberPagerState { paging.screens }
    // The place the reader is at survives a new layout: a size change finds the same text again.
    var anchor by remember(text.chapterId) { mutableStateOf(ProseAnchor(0, 0)) }
    var landed by remember(text.chapterId) { mutableStateOf(false) }

    suspend fun show(screen: Int) {
        val target = screen.coerceIn(0, paging.screens - 1)
        if (settings.animatePageTransitions) pager.animateScrollToPage(target) else pager.scrollToPage(target)
    }

    LaunchedEffect(paging, text.landing?.id) {
        val landing = text.landing
        val place =
            when {
                landing != null && landing.chapterId == text.chapterId -> document.anchorAt(landing.fraction ?: 0.0)
                !landed && resume != null && resume.chapterId == text.chapterId -> document.anchorAt(resume.fraction ?: 0.0)
                else -> anchor
            }
        pager.scrollToPage((ProsePagination.pageOf(paging.pages, place) / paging.perScreen).coerceIn(0, paging.screens - 1))
        if (landing != null) send(ReaderEvent.LandingHandled(landing.id))
        landed = true
    }

    LaunchedEffect(command?.id) {
        val request = command ?: return@LaunchedEffect
        when (val c = request.command) {
            is ReaderCommand.TurnPage -> {
                val target = pager.currentPage + if (c.forward) 1 else -1
                if (target in 0 until paging.screens) show(target)
            }

            is ReaderCommand.ShowPage -> {
                if (c.chapterId == text.chapterId) show(c.page)
            }

            is ReaderCommand.ScrollToFraction -> {
                if (c.chapterId ==
                    text.chapterId
                ) {
                    show(ProsePagination.pageOf(paging.pages, document.anchorAt(c.fraction)) / paging.perScreen)
                }
            }

            else -> {}
        }
        send(ReaderEvent.CommandHandled(request.id))
    }

    LaunchedEffect(paging, landed, text.chapterId) {
        if (!landed) return@LaunchedEffect
        val reporter = NovelReporter(send)
        snapshotFlow { pager.settledPage }.collectLatest { current ->
            selection.clear()
            val top = ProsePagination.anchorAt(paging.pages, paging.firstPage(current))
            anchor = top
            val next = ReaderEvent.NovelViewport(top.paragraph, top.offset, document.fractionOf(top), current, paging.screens)
            if (!reporter.offer(next, settled = false)) {
                delay(ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS)
                reporter.offer(next, settled = true)
            }
        }
    }

    LaunchedEffect(text.currentMatch, text.matches) {
        val hit = text.matches.getOrNull(text.currentMatch) ?: return@LaunchedEffect
        show(ProsePagination.pageOf(paging.pages, ProseAnchor(hit.paragraph, hit.start)) / paging.perScreen)
    }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize().nestedScroll(pull.connection),
            reverseLayout = settings.readingMode.isRtl,
            beyondViewportPageCount = 1,
        ) { screen ->
            val order = (0 until paging.perScreen).toList().let { if (settings.readingMode.isRtl) it.reversed() else it }
            Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                Row(Modifier.padding(top = look.topDp.dp), horizontalArrangement = Arrangement.spacedBy(gutter.dp)) {
                    for (slot in order) {
                        val slices = paging.pages.getOrNull(screen * paging.perScreen + slot).orEmpty()
                        Column(Modifier.width(columnWidth.dp)) {
                            slices.forEachIndexed { position, slice ->
                                ProseParagraph(
                                    paragraph = slice.paragraph,
                                    text = text.paragraphs[slice.paragraph],
                                    decorations = decor.of(slice.paragraph),
                                    style = if (slice.startsParagraph) look.indentedStyle else look.style,
                                    selection = selection,
                                    selectable = selectable,
                                    start = slice.startOffset,
                                    end = slice.endOffset,
                                    modifier =
                                        Modifier.padding(
                                            top = if (position > 0 && slice.startsParagraph) look.paragraphSpacingDp.dp else 0.dp,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (settings.showPageNumber) {
            BasicText(
                "Page ${pager.currentPage + 1} of ${paging.screens}",
                style = TextStyle(color = look.muted, fontSize = FOOT_SP.sp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = FOOT_PADDING.dp),
            )
        }
    }
}

// The lines of a paragraph as Compose breaks them, which the shared pagination turns into pages.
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

// ---- Paragraph and selection ----

/**
 * One paragraph, or the part of it from [start] to [end] that a page shows. When the text is selectable a long press picks the word
 * under the finger and a drag that follows widens the selection.
 */
@Composable
private fun ProseParagraph(
    paragraph: Int,
    text: String,
    decorations: List<Deco>,
    style: TextStyle,
    selection: NovelSelectionState,
    selectable: Boolean,
    modifier: Modifier = Modifier,
    start: Int = 0,
    end: Int = text.length,
) {
    val annotated = remember(text, decorations, start, end) { decorated(text, decorations).subSequence(start, end) }
    var layout: TextLayoutResult? by remember { mutableStateOf(null) }
    val select =
        if (!selectable) {
            Modifier
        } else {
            Modifier.pointerInput(paragraph, start) {
                var anchorStart = 0
                var anchorEnd = 0
                detectDragGesturesAfterLongPress(
                    onDragStart = { at ->
                        val result = layout ?: return@detectDragGesturesAfterLongPress
                        val word = result.getWordBoundary(result.getOffsetForPosition(at))
                        anchorStart = word.start
                        anchorEnd = word.end
                        selection.select(SelectionRange(paragraph, start + word.start, start + word.end))
                    },
                    onDrag = { change, _ ->
                        val result = layout ?: return@detectDragGesturesAfterLongPress
                        val head = result.getOffsetForPosition(change.position)
                        val from = min(anchorStart, head)
                        val to = maxOf(anchorEnd, head)
                        selection.select(SelectionRange(paragraph, start + from, start + to))
                    },
                )
            }
        }
    BasicText(annotated, modifier.then(select), style = style, onTextLayout = { layout = it })
}

@Composable
private fun SelectionBar(
    insets: PaddingValues,
    onHighlight: () -> Unit,
    onNote: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    val c = Ink.colors
    Box(Modifier.fillMaxSize().padding(insets).padding(top = TOP_CLEARANCE), Alignment.TopCenter) {
        Row(
            Modifier
                .clip(InkShapes.Pill)
                .background(c.tile)
                .border(1.dp, c.hairline, InkShapes.Pill)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            InkButton("Highlight", onHighlight, kind = InkButtonKind.Quiet)
            InkButton("Note", onNote, kind = InkButtonKind.Quiet)
            InkButton("Copy", onCopy, kind = InkButtonKind.Quiet)
            InkButton("Share", onShare, kind = InkButtonKind.Quiet)
            InkButton("Done", onClose, kind = InkButtonKind.Quiet)
        }
    }
}

@Composable
private fun NoteDialog(
    insets: PaddingValues,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var note by remember { mutableStateOf("") }
    val c = Ink.colors
    ReaderDialog(insets, onCancel) {
        BasicText("Add a note", style = InkText.heading(24))
        BasicTextField(
            note,
            { note = it.take(NOTE_MAX) },
            Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .clip(InkShapes.Card)
                .background(c.tile)
                .border(1.dp, c.hairline, InkShapes.Card)
                .padding(12.dp),
            textStyle = InkText.body().copy(color = c.ink),
            cursorBrush = SolidColor(c.seal),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Cancel", onCancel, Modifier.weight(1f), kind = InkButtonKind.Ghost)
            InkButton("Save", { onSave(note.trim()) }, Modifier.weight(1f), enabled = note.isNotBlank())
        }
    }
}

private const val NOTE_MAX = 5000
