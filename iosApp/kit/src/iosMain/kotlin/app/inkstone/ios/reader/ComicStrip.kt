package app.inkstone.ios.reader

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.comic.flow.StitchedStrip
import moe.boundless.feature.reader.rules.ViewportReport
import kotlin.math.max
import kotlin.math.roundToInt

private sealed interface StripRow {
    val key: String
    val chapterId: String

    data class Page(
        override val chapterId: String,
        val page: Int,
        val count: Int,
        val ref: ImageRef,
        val slot: String = chapterId,
    ) : StripRow {
        override val key: String get() = "p:$slot:$page"
    }

    // Between two stitched chapters.
    data class Divider(
        override val chapterId: String,
        val text: String,
        val slot: String = chapterId,
    ) : StripRow {
        override val key: String get() = "d:$slot"
    }

    // After the last chapter of the strip.
    data class End(
        override val chapterId: String,
        val slot: String = chapterId,
    ) : StripRow {
        override val key: String get() = "e:$slot"
    }
}

private fun rowsOf(book: ComicBook): List<StripRow> {
    val out = ArrayList<StripRow>()
    val seen = HashSet<String>()
    book.chapters.forEachIndexed { index, chapter ->
        // A list needs every key once. A chapter stitched in twice keeps its rows, under a key of its own.
        val slot = if (seen.add(chapter.chapterId)) chapter.chapterId else "${chapter.chapterId}#$index"
        chapter.pages.forEachIndexed { page, ref -> out += StripRow.Page(chapter.chapterId, page, chapter.pages.size, ref, slot) }
        val next = book.chapters.getOrNull(index + 1)
        out +=
            if (next ==
                null
            ) {
                StripRow.End(chapter.chapterId, slot)
            } else {
                StripRow.Divider(chapter.chapterId, StitchedStrip.dividerText(chapter.label, next.label), slot)
            }
    }
    return out
}

// Where each row starts, in pixels. Every row's height is known before it draws: a page from its aspect (or the placeholder's),
// the divider and the end block fixed, so the strip's extent and offset are exact.
private class StripGeometry(
    val tops: List<Int>,
    val total: Int,
    val chapterTops: List<Double>,
)

/**
 * A comic as one long strip, pages edge to edge (with the gaps of the gaps layout). It scrolls itself and reports geometry: its
 * extent and offset in points, the page in view and, stitched over several chapters, where the chapter in view runs.
 */
@Composable
internal fun ComicStrip(
    book: ComicBook,
    settings: ComicReaderSettings,
    command: ReaderCommandRequest?,
    autoScroll: ReaderAutoScroll,
    resume: ReaderLanding?,
    canPrevious: Boolean,
    send: (ReaderEvent) -> Unit,
    insets: PaddingValues,
    ink: Color,
    filter: ColorFilter?,
) {
    val latest by rememberUpdatedState(send)
    val density = LocalDensity.current.density
    val list = rememberLazyListState()
    val zoom = remember { PageZoom() }
    zoom.minScale = if (settings.disableZoomOut) 1f else ZoomTransform.MIN_SCALE.toFloat()
    val aspects = remember { PageAspects { latest(it) } }
    val pull = remember(density) { ChapterPull(density, paged = false) }
    pull.configure(settings.chapterNavigation, canPrevious, canNext = book.chapters.lastOrNull()?.endsSeries == false)
    val reporter = remember { ComicReporter { latest(it) } }
    val activity = remember { ActivityThrottle { latest(it) } }
    val scope = rememberCoroutineScope()
    val rows = remember(book.chapters) { rowsOf(book) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth
        val widthDp = widthPx / density
        val sideDp = settings.longStripSidePadding.coerceAtMost(max(0.0, (widthDp - MIN_COLUMN_DP) / 2.0)).coerceAtLeast(0.0)
        val sidePx = (sideDp * density).roundToInt()
        val columnPx = (widthPx - 2 * sidePx).coerceAtLeast(1)
        val gapPx = (settings.stripGap * density).roundToInt().coerceAtLeast(0)
        val dividerPx = (DIVIDER_DP * density).roundToInt()
        val endPx = (END_DP * density).roundToInt()

        val geometry by remember(rows, columnPx, gapPx, dividerPx, endPx) {
            derivedStateOf {
                val tops = ArrayList<Int>(rows.size)
                val chapterTops = ArrayList<Double>()
                var at = 0
                var chapter: String? = null
                for (row in rows) {
                    tops += at
                    if (row.chapterId != chapter) {
                        chapter = row.chapterId
                        chapterTops += at.toDouble()
                    }
                    at += heightOf(row, aspects, columnPx, gapPx, dividerPx, endPx)
                }
                StripGeometry(tops, at, chapterTops)
            }
        }

        suspend fun scrollToOffset(offset: Double) {
            val tops = geometry.tops
            if (tops.isEmpty()) return
            val target = offset.coerceAtLeast(0.0).toInt()
            var index = tops.indexOfLast { it <= target }.coerceAtLeast(0)
            if (index > tops.lastIndex) index = tops.lastIndex
            list.scrollToItem(index, target - tops[index])
        }

        suspend fun toFraction(
            chapterId: String,
            fraction: Double,
        ) {
            val g = geometry
            val index = book.chapters.indexOfFirst { it.chapterId == chapterId }
            if (index < 0) return
            val view =
                list.layoutInfo.viewportSize.height
                    .toDouble()
            // Progress is counted in pages: the page it names, and how far down that page.
            val pages = book.chapters[index].pages.size
            val f = fraction.coerceIn(0.0, 1.0)
            if (pages > 0 && f < 1.0) {
                val at = f * pages
                val page = at.toInt().coerceAtMost(pages - 1)
                val row = rows.indexOfFirst { it is StripRow.Page && it.chapterId == chapterId && it.page == page }
                val top = g.tops.getOrNull(row)
                if (top != null) {
                    scrollToOffset(top + (at - page) * (bottomOf(g, row) - top))
                    return
                }
            }
            val range = StitchedStrip.chapterRange(g.chapterTops, index, g.total.toDouble(), view)
            val extent = max(0.0, g.total - view)
            scrollToOffset(
                if (range ==
                    null
                ) {
                    fraction.coerceIn(0.0, 1.0) * extent
                } else {
                    range.start + fraction.coerceIn(0.0, 1.0) * range.extent
                },
            )
        }

        suspend fun showPage(
            chapterId: String,
            page: Int,
        ) {
            val index = rows.indexOfFirst { it is StripRow.Page && it.chapterId == chapterId && it.page == page }
            if (index >= 0) list.scrollToItem(index)
        }

        suspend fun land(landing: ReaderLanding) {
            snapshotFlow { list.layoutInfo.viewportSize.height }.first { it > 0 }
            val page = landing.page
            if (page != null) showPage(landing.chapterId, page) else toFraction(landing.chapterId, landing.fraction ?: 0.0)
        }

        val landing = book.landing
        LaunchedEffect(landing?.id) {
            if (landing == null) return@LaunchedEffect
            land(landing)
            reporter.reset()
            latest(ReaderEvent.LandingHandled(landing.id))
        }
        // A strip made again over an open reader (the reading mode changed) starts where the reader was.
        LaunchedEffect(Unit) {
            if (book.landing == null && resume != null) land(resume)
        }

        LaunchedEffect(command?.id) {
            val request = command ?: return@LaunchedEffect
            val view =
                list.layoutInfo.viewportSize.height
                    .toFloat()
            when (val c = request.command) {
                is ReaderCommand.ScrollViewport -> {
                    list.animateScrollBy((if (c.forward) 1f else -1f) * view * c.fraction.toFloat() / zoom.scale)
                }

                is ReaderCommand.ScrollLine -> {
                    list.animateScrollBy((if (c.forward) 1f else -1f) * LINE_DP * density)
                }

                is ReaderCommand.ShowPage -> {
                    showPage(c.chapterId, c.page)
                }

                is ReaderCommand.ScrollToFraction -> {
                    toFraction(c.chapterId, c.fraction)
                }

                is ReaderCommand.ZoomStep -> {
                    zoom.step(c.zoomIn)
                }

                ReaderCommand.ResetZoom -> {
                    zoom.animateTo(1f, zoom.size.width / 2f, zoom.size.height / 2f)
                }

                is ReaderCommand.TurnPage, ReaderCommand.Flash -> {}
            }
            latest(ReaderEvent.CommandHandled(request.id))
        }

        // Auto scroll moves the strip at the holder's speed while it plays.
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

        LaunchedEffect(rows, geometry) {
            snapshotFlow { report(list, rows, geometry, aspects, density, book) }.collectLatest { next ->
                if (next == null) return@collectLatest
                if (!reporter.offer(next, settled = false)) {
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
                    latest(ReaderEvent.TouchingPages(down))
                    if (down) activity.touch() else pull.lift { latest(it) }
                }.zoomGestures(
                    zoom,
                    pinch = settings.longStripPinchZoom,
                    onOverflow = { left -> list.dispatchRawDelta(-left.y / zoom.scale) },
                    onEnd = { pinched, velocity ->
                        if (pinched && zoom.scale < 1f) {
                            scope.launch { zoom.animateTo(1f, zoom.size.width / 2f, zoom.size.height / 2f) }
                        } else if (!pinched && velocity.y != 0f) {
                            scope.launch { fling(list, -velocity.y / zoom.scale) }
                        }
                    },
                ).pointerInput(settings.doubleTapToZoom, settings.longStripPinchZoom) {
                    detectTapGestures(
                        onTap = { at -> latest(ReaderEvent.Tap(at.x.toDouble() / size.width, at.y.toDouble() / size.height)) },
                        onDoubleTap =
                            if (settings.doubleTapToZoom && settings.longStripPinchZoom) {
                                { at -> scope.launch { zoom.toggle(at, settings.doubleTapAnimationSpeed.millis) } }
                            } else {
                                null
                            },
                        onLongPress = { at ->
                            // The page under the finger, found in the list's own space under the zoom.
                            val y = ((at.y - zoom.y) / zoom.scale).toInt()
                            val item = list.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
                            val row = item?.let { rows.getOrNull(it.index) } as? StripRow.Page
                            latest(
                                ReaderEvent.Tap(
                                    at.x.toDouble() / size.width,
                                    at.y.toDouble() / size.height,
                                    longTap = true,
                                    chapterId = row?.chapterId,
                                    page = row?.page,
                                ),
                            )
                        },
                    )
                },
        ) {
            LazyColumn(
                state = list,
                userScrollEnabled = !zoom.zoomedIn,
                modifier = Modifier.fillMaxSize().zoomed(zoom).nestedScroll(pull.connection),
            ) {
                items(rows, key = { it.key }) { row ->
                    when (row) {
                        is StripRow.Page -> {
                            val height = heightOf(row, aspects, columnPx, gapPx, dividerPx, endPx) - gapPx
                            val heightDp = (height / density).dp
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = sideDp.toFloat().dp)
                                    .padding(bottom = (gapPx / density).dp),
                            ) {
                                BandedPage(
                                    ref = row.ref,
                                    widthPx = columnPx,
                                    number = row.page + 1,
                                    onDecoded = { aspects.decoded(row.chapterId, row.page, it) },
                                    // The picture starts at the top of its row, so the row's place on screen is the picture's.
                                    visible = {
                                        val info = list.layoutInfo
                                        val view = info.viewportSize.height
                                        info.visibleItemsInfo
                                            .firstOrNull { it.key == row.key }
                                            ?.let { item -> (-item.offset - view / 2)..(-item.offset + view + view / 2) }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(heightDp),
                                    filter = filter,
                                    ink = ink,
                                )
                            }
                        }

                        is StripRow.Divider -> {
                            Box(Modifier.fillMaxWidth().height(DIVIDER_DP.dp).padding(horizontal = 24.dp), Alignment.Center) {
                                BasicText(
                                    row.text,
                                    style = InkText.small().copy(color = ink.copy(alpha = 0.7f), textAlign = TextAlign.Center),
                                )
                            }
                        }

                        is StripRow.End -> {
                            StripEnd(book, row.chapterId, ink, send)
                        }
                    }
                }
            }
            ChapterPullHint(pull.hint, book.chapters.lastOrNull()?.nextLabel, null, insets)
        }
    }
}

@Composable
private fun StripEnd(
    book: ComicBook,
    chapterId: String,
    ink: Color,
    send: (ReaderEvent) -> Unit,
) {
    val chapter = book.chapters.firstOrNull { it.chapterId == chapterId }
    Column(
        Modifier.fillMaxWidth().height(END_DP.dp).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText("End of ${chapter?.label ?: "the chapter"}", style = InkText.title().copy(color = ink, textAlign = TextAlign.Center))
        val next = chapter?.nextLabel
        when {
            chapter?.endsSeries == true -> {
                BasicText("You are caught up.", style = InkText.body().copy(color = ink.copy(alpha = 0.7f)))
            }

            next != null -> {
                InkButton("Next: $next", { send(ReaderEvent.NextChapter) })
            }

            else -> {}
        }
    }
}

private fun heightOf(
    row: StripRow,
    aspects: PageAspects,
    columnPx: Int,
    gapPx: Int,
    dividerPx: Int,
    endPx: Int,
): Int =
    when (row) {
        is StripRow.Page -> {
            // A page not drawn yet takes the shape of the pages around it, never shorter than the placeholder.
            val aspect =
                aspects.of(row.chapterId, row.page)
                    ?: aspects.typical(row.chapterId)?.coerceAtMost(PLACEHOLDER_ASPECT)
                    ?: PLACEHOLDER_ASPECT
            (columnPx / aspect.coerceAtLeast(MIN_ASPECT)).roundToInt().coerceAtLeast(1) + gapPx
        }

        is StripRow.Divider -> {
            dividerPx
        }

        is StripRow.End -> {
            endPx
        }
    }

// The report of where the strip is: the page at the middle of the screen, the extent and offset in points, and for a stitched strip the
// range of the chapter in view.
private fun report(
    list: LazyListState,
    rows: List<StripRow>,
    g: StripGeometry,
    aspects: PageAspects,
    density: Float,
    book: ComicBook,
): ReaderEvent.ComicViewport? {
    val view = list.layoutInfo.viewportSize.height
    if (rows.isEmpty() || view <= 0 || g.tops.isEmpty()) return null
    val offset = ((g.tops.getOrNull(list.firstVisibleItemIndex) ?: 0) + list.firstVisibleItemScrollOffset).toDouble()
    val extent = max(0.0, (g.total - view).toDouble())
    val inView = StitchedStrip.chapterInView(g.chapterTops, offset)
    val chapterId = book.chapters.getOrNull(inView)?.chapterId ?: rows.first().chapterId
    val middle = rowAt(g, offset + view / 2.0)
    val row = rows.getOrNull(middle)?.takeIf { it.chapterId == chapterId } ?: rows.getOrNull(rowAt(g, offset)) ?: rows.first()
    val count =
        book.chapters
            .firstOrNull { it.chapterId == chapterId }
            ?.pages
            ?.size ?: 0
    val page = if (row is StripRow.Page) row.page else (count - 1).coerceAtLeast(0)
    val decoded = count == 0 || aspects.of(chapterId, count - 1) != null
    val range = StitchedStrip.chapterRange(g.chapterTops, inView, g.total.toDouble(), view.toDouble())
    return ReaderEvent.ComicViewport(
        chapterId = chapterId,
        page = page,
        cell = 0,
        cellCount = 0,
        extent = extent / density,
        offset = offset.coerceAtMost(extent) / density,
        lastPageDecoded = decoded,
        chapterStart = range?.let { it.start / density } ?: -1.0,
        chapterExtent = range?.let { it.extent / density } ?: -1.0,
        pageFraction = pageFraction(g, rows, chapterId, count, offset, view),
    )
}

// How far through a chapter the screen is, in pages: the page at the top of the screen plus how far down it. Every page before it
// counts one whatever its height, so pages further on that load taller cannot pull it back. Full once the last page's foot is on screen.
private fun pageFraction(
    g: StripGeometry,
    rows: List<StripRow>,
    chapterId: String,
    count: Int,
    offset: Double,
    view: Int,
): Double {
    if (count <= 0) return -1.0
    val last = rows.indexOfLast { it is StripRow.Page && it.chapterId == chapterId }
    if (last < 0) return -1.0
    if (offset + view >= bottomOf(g, last) - 1) return 1.0
    val at = rowAt(g, offset)
    val row = rows.getOrNull(at) as? StripRow.Page
    if (row == null || row.chapterId != chapterId) return if (at > last) 1.0 else 0.0
    val top = g.tops.getOrNull(at) ?: return -1.0
    val height = (bottomOf(g, at) - top).coerceAtLeast(1)
    val within = ((offset - top) / height).coerceIn(0.0, 1.0)
    return ((row.page + within) / count).coerceIn(0.0, 1.0)
}

private fun bottomOf(
    g: StripGeometry,
    row: Int,
): Int = g.tops.getOrNull(row + 1) ?: g.total

private fun rowAt(
    g: StripGeometry,
    offset: Double,
): Int = g.tops.indexOfLast { it <= offset }.coerceAtLeast(0)

private suspend fun fling(
    list: LazyListState,
    velocity: Float,
) {
    list.scroll {
        var last = 0f
        AnimationState(initialValue = 0f, initialVelocity = velocity).animateDecay(exponentialDecay()) {
            scrollBy(value - last)
            last = value
        }
    }
}

private const val PLACEHOLDER_ASPECT = 0.7
private const val MIN_ASPECT = 0.05
private const val MIN_COLUMN_DP = 480.0
private const val DIVIDER_DP = 120f
private const val END_DP = 240f
private const val LINE_DP = 64f
private const val NANOS_PER_SECOND = 1_000_000_000.0
