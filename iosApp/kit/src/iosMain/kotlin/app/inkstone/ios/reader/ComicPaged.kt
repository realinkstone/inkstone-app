package app.inkstone.ios.reader

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PageFit
import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.PagedFit
import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.SpreadCell
import moe.boundless.core.model.reader.SpreadPlanner
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.ViewportReport

/**
 * A comic one cell at a time: left to right, right to left (the pager laid out backwards) or top to bottom. A cell is one page, two
 * pages side by side in a dual page spread, or half of a wide page that was split, as the shared spread planner says. Paging has no
 * stitching, so it shows one chapter: the one it lands in, else the one in view.
 */
@Composable
internal fun ComicPaged(
    book: ComicBook,
    settings: ComicReaderSettings,
    command: ReaderCommandRequest?,
    resume: ReaderLanding?,
    chapterInView: String?,
    canPrevious: Boolean,
    device: ReaderDevice,
    send: (ReaderEvent) -> Unit,
    insets: PaddingValues,
    ink: Color,
    filter: ColorFilter?,
) {
    val chapter =
        book.landing?.chapterId?.let { id -> book.chapters.firstOrNull { it.chapterId == id } }
            ?: chapterInView?.let { id -> book.chapters.firstOrNull { it.chapterId == id } }
            ?: book.chapters.firstOrNull()
            ?: return
    key(chapter.chapterId, settings.readingMode) {
        PagedChapter(book, chapter, settings, command, resume, canPrevious, device, send, insets, ink, filter)
    }
}

@Composable
private fun PagedChapter(
    book: ComicBook,
    chapter: ComicChapter,
    settings: ComicReaderSettings,
    command: ReaderCommandRequest?,
    resume: ReaderLanding?,
    canPrevious: Boolean,
    device: ReaderDevice,
    send: (ReaderEvent) -> Unit,
    insets: PaddingValues,
    ink: Color,
    filter: ColorFilter?,
) {
    val latest by rememberUpdatedState(send)
    val density = LocalDensity.current.density
    val rtl = settings.readingMode == ComicReadingMode.PagedRtl
    val vertical = settings.readingMode == ComicReadingMode.PagedVertical
    val aspects = remember { PageAspects { latest(it) } }
    val zoom = remember { PageZoom() }
    zoom.minScale = if (settings.disableZoomOut) 1f else ZoomTransform.MIN_SCALE.toFloat()
    val pull = remember(density) { ChapterPull(density, paged = true) }
    pull.horizontal = !vertical
    pull.forwardSign = if (rtl) 1f else -1f
    pull.configure(settings.chapterNavigation, canPrevious, canNext = !chapter.endsSeries)
    val reporter = remember { ComicReporter { latest(it) } }
    val activity = remember { ActivityThrottle { latest(it) } }
    val scope = rememberCoroutineScope()
    val scrolls = remember { HashMap<Int, ScrollState>() }
    var touching by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth
        val heightPx = constraints.maxHeight
        val pairs =
            SpreadPlanner.pairs(
                readingMode = settings.readingMode,
                spread = settings.dualPageSpreadFor(device.isLargeWindow),
                spreadIsDefault = settings.dualPageSpreadIsDefault,
                widthDp = widthPx / density.toDouble(),
                heightDp = heightPx / density.toDouble(),
                verticalFold = false,
                foldableEnabled = false,
            )
        val cells by remember(chapter, pairs, settings.separateFirstPage, settings.splitDoublePages, rtl) {
            derivedStateOf {
                SpreadPlanner.cells(
                    pageCount = chapter.pages.size,
                    pairing = pairs,
                    separateFirstPage = settings.separateFirstPage,
                    splitWide = !pairs && settings.splitDoublePages,
                    rtl = rtl,
                    isWide = { aspects.isWide(chapter.chapterId, it) },
                )
            }
        }
        val pager = rememberPagerState { cells.size }
        var shownPage by remember { mutableIntStateOf(-1) }

        // A wide page found later can change the cells; the page on screen stays on screen.
        LaunchedEffect(cells) {
            if (shownPage < 0 || cells.isEmpty()) return@LaunchedEffect
            val target = SpreadPlanner.cellOfPage(cells, shownPage)
            if (target != pager.currentPage) pager.scrollToPage(target)
        }

        suspend fun show(index: Int) {
            if (cells.isEmpty()) return
            val target = index.coerceIn(0, cells.lastIndex)
            if (settings.animatePageTransitions) pager.animateScrollToPage(target) else pager.scrollToPage(target)
        }

        suspend fun land(landing: ReaderLanding) {
            if (cells.isEmpty()) return
            val page = landing.page
            val target =
                if (page !=
                    null
                ) {
                    SpreadPlanner.cellOfPage(cells, page)
                } else {
                    PagedProgress.cellOf(landing.fraction ?: 0.0, cells.size)
                }
            pager.scrollToPage(target)
        }

        val landing = book.landing
        LaunchedEffect(landing?.id) {
            if (landing != null) {
                if (landing.chapterId == chapter.chapterId) land(landing)
                reporter.reset()
                latest(ReaderEvent.LandingHandled(landing.id))
            } else if (resume != null && resume.chapterId == chapter.chapterId && !ready) {
                land(resume)
            }
            ready = true
        }

        LaunchedEffect(command?.id) {
            val request = command ?: return@LaunchedEffect
            when (val c = request.command) {
                is ReaderCommand.TurnPage -> {
                    if (!(c.auto && (zoom.zoomedIn || touching))) turn(c.forward, pager, scrolls, heightPx, cells.size) { show(it) }
                }

                is ReaderCommand.ShowPage -> {
                    if (c.chapterId == chapter.chapterId) show(SpreadPlanner.cellOfPage(cells, c.page))
                }

                is ReaderCommand.ScrollToFraction -> {
                    if (c.chapterId == chapter.chapterId) show(PagedProgress.cellOf(c.fraction, cells.size))
                }

                is ReaderCommand.ZoomStep -> {
                    zoom.step(c.zoomIn)
                }

                ReaderCommand.ResetZoom -> {
                    zoom.animateTo(1f, zoom.size.width / 2f, zoom.size.height / 2f)
                }

                is ReaderCommand.ScrollViewport, is ReaderCommand.ScrollLine, ReaderCommand.Flash -> {}
            }
            latest(ReaderEvent.CommandHandled(request.id))
        }

        LaunchedEffect(pager.settledPage) { zoom.reset() }

        LaunchedEffect(ready) {
            if (!ready) return@LaunchedEffect
            snapshotFlow {
                val index = pager.settledPage
                val cell = cells.getOrNull(index)
                val last = chapter.pages.size - 1
                val decoded = last < 0 || aspects.of(chapter.chapterId, last) != null
                cell?.let { ReportedCell(index, it, cells.size, decoded) }
            }.collectLatest { shown ->
                val at = shown ?: return@collectLatest
                shownPage = at.cell.firstPage
                val next =
                    ReaderEvent.ComicViewport(
                        chapterId = chapter.chapterId,
                        page = at.cell.firstPage,
                        cell = at.index,
                        cellCount = at.count.coerceAtLeast(1),
                        lastPageDecoded = at.decoded,
                        pageSpan = at.cell.pages.size,
                    )
                if (!reporter.offer(next, settled = true)) {
                    delay(ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS)
                    reporter.offer(next, settled = true)
                }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { zoom.size = it }
                .touchWatch { down ->
                    touching = down
                    latest(ReaderEvent.TouchingPages(down))
                    if (down) activity.touch() else pull.lift { latest(it) }
                }.zoomGestures(
                    zoom,
                    pinch = true,
                    onEnd = { pinched, _ ->
                        if (pinched && zoom.scale < 1f) scope.launch { zoom.animateTo(1f, zoom.size.width / 2f, zoom.size.height / 2f) }
                    },
                ).pointerInput(settings.doubleTapToZoom, cells) {
                    detectTapGestures(
                        onTap = { at -> latest(ReaderEvent.Tap(at.x.toDouble() / size.width, at.y.toDouble() / size.height)) },
                        onDoubleTap =
                            if (settings.doubleTapToZoom) {
                                { at -> scope.launch { zoom.toggle(at, settings.doubleTapAnimationSpeed.millis) } }
                            } else {
                                null
                            },
                        onLongPress = { at ->
                            val cell = cells.getOrNull(pager.currentPage)
                            val page =
                                cell?.let {
                                    if (it.pages.size == 2) {
                                        val left = at.x < size.width / 2
                                        // The left page of a spread is the second one right to left.
                                        if (left != rtl) it.pages[0] else it.pages[1]
                                    } else {
                                        it.firstPage
                                    }
                                }
                            latest(
                                ReaderEvent.Tap(
                                    at.x.toDouble() / size.width,
                                    at.y.toDouble() / size.height,
                                    longTap = true,
                                    chapterId = chapter.chapterId,
                                    page = page,
                                ),
                            )
                        },
                    )
                },
        ) {
            val content: @Composable (Int) -> Unit = { index ->
                val cell = cells.getOrNull(index)
                if (cell != null) {
                    Box(Modifier.fillMaxSize().zoomed(if (index == pager.currentPage) zoom else null)) {
                        CellView(chapter, cell, index, widthPx, heightPx, settings, rtl, vertical, device, aspects, scrolls, filter, ink)
                    }
                }
            }
            val spacing = settings.pageSpacing.toFloat().dp
            val pagerModifier = Modifier.fillMaxSize().nestedScroll(pull.connection)
            if (vertical) {
                VerticalPager(
                    pager,
                    pagerModifier,
                    pageSpacing = spacing,
                    userScrollEnabled = !zoom.zoomedIn,
                    beyondViewportPageCount = 1,
                    key = { cells.getOrNull(it)?.let { c -> "${c.firstPage}:${c.half}" } ?: "$it" },
                ) { content(it) }
            } else {
                HorizontalPager(
                    pager,
                    pagerModifier,
                    pageSpacing = spacing,
                    reverseLayout = rtl,
                    userScrollEnabled = !zoom.zoomedIn,
                    beyondViewportPageCount = 1,
                    key = { cells.getOrNull(it)?.let { c -> "${c.firstPage}:${c.half}" } ?: "$it" },
                ) { content(it) }
            }
            ChapterPullHint(pull.hint, chapter.nextLabel, null, insets)
        }
    }
}

private class ReportedCell(
    val index: Int,
    val cell: SpreadCell,
    val count: Int,
    val decoded: Boolean,
) {
    override fun equals(other: Any?): Boolean =
        other is ReportedCell && other.index == index && other.cell == cell && other.count == count && other.decoded == decoded

    override fun hashCode(): Int = index * 31 + cell.hashCode() + count * 7 + if (decoded) 1 else 0
}

// A page taller than its cell is read down in steps before the next page turns in.
private suspend fun turn(
    forward: Boolean,
    pager: PagerState,
    scrolls: Map<Int, ScrollState>,
    heightPx: Int,
    count: Int,
    show: suspend (Int) -> Unit,
) {
    val scroll = scrolls[pager.currentPage]
    val step = heightPx * PAN_STEP
    if (scroll != null && forward && scroll.canScrollForward) {
        scroll.animateScrollBy(step)
        return
    }
    if (scroll != null && !forward && scroll.canScrollBackward) {
        scroll.animateScrollBy(-step)
        return
    }
    val target = pager.currentPage + if (forward) 1 else -1
    if (target in 0 until count) show(target)
}

@Composable
private fun CellView(
    chapter: ComicChapter,
    cell: SpreadCell,
    index: Int,
    widthPx: Int,
    heightPx: Int,
    settings: ComicReaderSettings,
    rtl: Boolean,
    vertical: Boolean,
    device: ReaderDevice,
    aspects: PageAspects,
    scrolls: HashMap<Int, ScrollState>,
    filter: ColorFilter?,
    ink: Color,
) {
    // The cells are laid out a frame after the chapter changes, so one may still name a page the new chapter does not have.
    if (cell.pages.isEmpty() || cell.pages.any { it !in chapter.pages.indices }) return
    if (cell.pages.size == 2) {
        val order = if (rtl) cell.pages.reversed() else cell.pages
        Row(Modifier.fillMaxSize()) {
            order.forEachIndexed { slot, page ->
                PagePicture(
                    ref = chapter.pages[page],
                    widthPx = widthPx / 2,
                    number = page + 1,
                    onDecoded = { aspects.decoded(chapter.chapterId, page, it) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentScale = ContentScale.Fit,
                    // The two pages meet at the spine.
                    alignment = if (slot == 0) Alignment.CenterEnd else Alignment.CenterStart,
                    filter = filter,
                    ink = ink,
                )
            }
        }
        return
    }
    val page = cell.firstPage
    val ref = chapter.pages.getOrNull(page) ?: return
    val onDecoded = { aspect: Double -> aspects.decoded(chapter.chapterId, page, aspect) }
    if (cell.half != PageHalf.Whole) {
        PagePicture(
            ref,
            widthPx * 2,
            page + 1,
            onDecoded,
            Modifier.fillMaxSize(),
            ContentScale.Fit,
            half = cell.half,
            filter = filter,
            ink = ink,
        )
        return
    }
    val aspect = aspects.of(chapter.chapterId, page)
    val fit =
        if (settings.scaleType == ScaleType.FitWidth || settings.scaleType == ScaleType.SmartFit) {
            PagedFit
                .forPaged(
                    settings.scaleType,
                    aspect,
                    widthPx.toDouble(),
                    heightPx.toDouble(),
                    canPan = !vertical,
                    trim = !device.isLargeWindow,
                ).fit
        } else {
            PagedFit.of(settings.scaleType)
        }
    val tall = fit == PageFit.FitWidth && aspect != null && widthPx / aspect > heightPx
    if (tall) {
        val scroll = rememberScrollState()
        DisposableEffect(index, scroll) {
            scrolls[index] = scroll
            onDispose { if (scrolls[index] === scroll) scrolls.remove(index) }
        }
        val heightDp = with(LocalDensity.current) { (widthPx / aspect).toFloat().toDp() }
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            PagePicture(
                ref,
                widthPx,
                page + 1,
                onDecoded,
                Modifier.fillMaxWidth().height(heightDp),
                ContentScale.FillWidth,
                filter = filter,
                ink = ink,
            )
        }
    } else {
        PagePicture(ref, widthPx, page + 1, onDecoded, Modifier.fillMaxSize(), contentScaleOf(fit), filter = filter, ink = ink)
    }
}

private const val PAN_STEP = 0.9f
