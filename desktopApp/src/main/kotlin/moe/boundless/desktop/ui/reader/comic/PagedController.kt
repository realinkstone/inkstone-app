package moe.boundless.desktop.ui.reader.comic

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.ChapterPullState
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PageFit
import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.PagedFit
import moe.boundless.core.model.reader.PagedPageFit
import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.ReaderBudgets
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.SpreadCell
import moe.boundless.core.model.reader.SpreadPlanner
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.reader.PageDims
import moe.boundless.desktop.reader.ReaderPageFiles
import moe.boundless.desktop.ui.reader.WheelPager
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.comic.input.PagedPan
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The pages of a comic one cell at a time (a page, a spread of two, or half of a wide page): left to right, right to left or top to
 * bottom. The cells slide by the position of the pager, which a drag, a wheel step or a command moves; the page on show zooms and pans.
 * Like the strip, it tells the holder what it must decide on and reads its state while it draws.
 *
 * Everything runs on the main thread.
 */
@Stable
@OptIn(ExperimentalCoroutinesApi::class)
internal class PagedController(
    private val scope: CoroutineScope,
    files: ReaderPageFiles,
    private val device: ReaderDevice,
    private val send: (ReaderEvent) -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    decoding: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(DECODE_THREADS),
) : PageListener {
    private val budgets = ReaderBudgets.of(device.tier)
    private var budgetBytes = budgets.cacheCapBytes

    internal val store = PageStore(files, scope, decoding, { budgetBytes }, this)

    // ---- What the holder says.
    var settings: ComicReaderSettings = ComicReaderSettings()
        private set
    var book: ComicBook = ComicBook(emptyList(), null)
        private set
    private var handledCommand = NONE
    private var handledLanding = NONE
    private var pendingLanding: ReaderLanding? = null
    private var resumePoint: ResumePoint? = null

    // ---- The window.
    var viewportW = 0
        private set
    var viewportH = 0
        private set
    var density = 1f
        private set

    // ---- The cells.
    internal var cells: List<PagedCell> = emptyList()
        private set
    private var chapterId: String? = null
    private val learned = HashMap<String, PageDims>()
    private val shownPages = HashSet<String>()
    private var replanQueued = false

    /** Where the pager is, in cells: 3.0 is the fourth cell on show, 3.5 is half way to the next. */
    var position by mutableFloatStateOf(0f)
        private set

    /** Bumped when the cells or the window change, so the drawing runs again. */
    var layoutVersion by mutableIntStateOf(0)
        private set

    // ---- The page on show.
    var zoomScale by mutableFloatStateOf(1f)
        private set
    var zoomX by mutableFloatStateOf(0f)
        private set
    var zoomY by mutableFloatStateOf(0f)
        private set
    private var settledScale = 1f

    /** The pull hint of a swipe past the first or last cell. */
    var pullState: ChapterPullState? by mutableStateOf(null)
        private set
    var pullLabel: String? by mutableStateOf(null)
        private set

    // ---- Motion.
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var tween: Tween? = null
    private var panTween: PanTween? = null
    private var dragging = false
    private var touching = false
    private val reporter =
        ViewportReporter(nowMillis, { delayMillis, action ->
            scope.launch {
                delay(delayMillis)
                action()
            }
        }, ::sendViewport)
    private val activityThrottle = ActivityThrottle(nowMillis)
    private val pull = PullGesture()
    private var lastCell = -1
    private val autoZoomed = HashSet<String>()
    private val wheelPager = WheelPager(if (HostOs.current == HostOs.MacOs) 1f else WheelPager.PRECISE_STEP)
    private var swipeFrom: Float? = null
    private var swipeEnd: Job? = null

    /** The reading direction flips the cells: right to left lays the next cell on the left. */
    private val reverse: Boolean get() = settings.readingMode == ComicReadingMode.PagedRtl
    private val vertical: Boolean get() = settings.readingMode == ComicReadingMode.PagedVertical

    /** The cell on show. */
    val current: Int get() = if (cells.isEmpty()) 0 else position.roundToInt().coerceIn(0, cells.lastIndex)

    /** Takes what the holder says now. Called after every composition that changed it. */
    fun configure(
        book: ComicBook,
        settings: ComicReaderSettings,
        command: ReaderCommandRequest?,
        resume: ResumePoint?,
    ) {
        val firstTime = cells.isEmpty() && this.book.chapters.isEmpty()
        val before = this.settings
        val bookChanged = this.book !== book && this.book != book
        this.settings = settings
        if (firstTime) resumePoint = resume
        if (bookChanged) {
            val first = book.chapters.firstOrNull()?.chapterId
            if (first !=
                this.book.chapters
                    .firstOrNull()
                    ?.chapterId
            ) {
                shownPages.clear()
                reporter.reset()
                lastCell = -1
                autoZoomed.clear()
                if (book.landing == null && this.book.chapters.isNotEmpty()) resumePoint = ResumePoint(null, 0, 0.0)
            }
        }
        this.book = book
        book.landing?.let { if (it.id != handledLanding) pendingLanding = it }
        if (bookChanged || before.readingMode != settings.readingMode || spreadSettingsChanged(before, settings)) {
            pull.configure(settings.chapterNavigation, canPrevious = true, canNext = book.chapters.lastOrNull()?.endsSeries == false)
            pullLabel = book.chapters.lastOrNull()?.nextLabel
            replan(keepPage = currentPage())
        }
        applyPending()
        command?.let(::handle)
    }

    private fun spreadSettingsChanged(
        before: ComicReaderSettings,
        now: ComicReaderSettings,
    ): Boolean =
        before.dualPageSpread != now.dualPageSpread ||
            before.separateFirstPage != now.separateFirstPage ||
            before.splitDoublePages != now.splitDoublePages

    /** The window was measured. */
    fun resized(
        width: Int,
        height: Int,
        density: Float,
    ) {
        if (width == viewportW && height == viewportH && density == this.density) return
        this.density = density
        viewportW = width
        viewportH = height
        budgetBytes = budgets.imageCache(width, height, settings.sharperPages).bytes
        replan(keepPage = currentPage())
        applyPending()
        resetZoom()
    }

    // ------------------------------------------------------------------ Cells

    private fun currentPage(): Int? = cells.getOrNull(current)?.firstPage

    private fun planCells(chapter: ComicChapter?): List<SpreadCell> {
        chapter ?: return emptyList()
        val s = settings
        val pairs =
            SpreadPlanner.pairs(
                readingMode = s.readingMode,
                spread = s.dualPageSpreadFor(device.isLargeWindow),
                spreadIsDefault = s.dualPageSpreadIsDefault,
                widthDp = viewportW / density.toDouble(),
                heightDp = viewportH / density.toDouble(),
                verticalFold = false,
                foldableEnabled = false,
            )
        return SpreadPlanner.cells(
            pageCount = chapter.pages.size,
            pairing = pairs,
            separateFirstPage = s.separateFirstPage,
            splitWide = !pairs && s.splitDoublePages,
            rtl = reverse,
            isWide = { page -> isWide(chapter.chapterId, page) },
        )
    }

    private fun isWide(
        chapterId: String,
        page: Int,
    ): Boolean = (learned[StripRow.pageKey(chapterId, page)]?.aspect ?: 0.0) > ZoomTransform.WIDE_PAGE_ASPECT

    private fun replan(keepPage: Int?) {
        val chapter = PagedCells.chapterOf(book, chapterId)
        chapterId = chapter?.chapterId
        val wanted = PagedCells.of(chapter, planCells(chapter))
        val same =
            wanted.size == cells.size && wanted.indices.all { wanted[it].pages == cells[it].pages && wanted[it].half == cells[it].half }
        if (!same || chapter?.chapterId != cells.firstOrNull()?.chapterId) {
            cells = wanted
            if (keepPage != null && !dragging) position = PagedCells.cellOfPage(cells, keepPage).toFloat()
            lastCell = -1
        }
        position = position.coerceIn(0f, max(0, cells.lastIndex).toFloat())
        layoutVersion++
    }

    override fun dims(
        slot: PageSlot,
        dims: PageDims,
    ) {
        val before = learned.put(slot.key, dims)
        if (before == dims) return
        val wasWide = (before?.aspect ?: 0.0) > ZoomTransform.WIDE_PAGE_ASPECT
        val isWide = dims.aspect > ZoomTransform.WIDE_PAGE_ASPECT
        if (wasWide != isWide && !replanQueued) {
            replanQueued = true
            scope.launch {
                replanQueued = false
                replan(keepPage = currentPage())
            }
        }
        layoutVersion++
    }

    override fun decoded(slot: PageSlot) {
        val cell = cells.firstOrNull { cell -> cell.pages.any { StripRow.pageKey(cell.chapterId, it) == slot.key } }
        if (cell != null && shownPages.add(slot.key)) {
            val page = cell.pages.first { StripRow.pageKey(cell.chapterId, it) == slot.key }
            val aspect = learned[slot.key]?.aspect ?: slot.page?.let { it.sourceWidth.toDouble() / it.sourceHeight } ?: return
            send(ReaderEvent.PageDecoded(cell.chapterId, page, aspect))
        }
        if (cell == cells.getOrNull(current)) applyAutoZoom()
        measure(settled = false)
    }

    // ------------------------------------------------------------------ Presentation

    /** How the page [index] of the cell [cell] is laid out in its box. */
    internal fun fitOf(
        cell: PagedCell,
        index: Int,
        boxW: Double,
        boxH: Double,
    ): PagedPageFit {
        val aspect = learned[StripRow.pageKey(cell.chapterId, cell.pages[index])]?.aspect
        if (cell.isSpread || cell.half != PageHalf.Whole) return PagedPageFit(PageFit.Contain, null)
        val type = settings.scaleType
        return if (type == ScaleType.FitWidth || type == ScaleType.SmartFit) {
            PagedFit.forPaged(type, aspect, boxW, boxH, canPan = !vertical, trim = !device.isLargeWindow)
        } else {
            PagedPageFit(PagedFit.of(type), null)
        }
    }

    /** The insets of a cell: half the page spacing on its two sides along the paging axis. */
    internal val insetX: Float get() = if (vertical) 0f else settings.pageSpacing.toFloat() / 2 * density
    internal val insetY: Float get() = if (vertical) settings.pageSpacing.toFloat() / 2 * density else 0f

    private fun overflowOfCurrent(): Double {
        val cell = cells.getOrNull(current) ?: return 0.0
        if (cell.isSpread) return 0.0
        val w = (viewportW - 2 * insetX).toDouble()
        val h = (viewportH - 2 * insetY).toDouble()
        return PageFrames.overflow(fitOf(cell, 0, w, h).panHeight, h)
    }

    private fun minScale(): Double = ZoomLimits.minScale(settings.disableZoomOut)

    /** Whether the page on show is zoomed in, which locks the swipe so a drag pans. */
    val zoomedIn: Boolean get() = ZoomLimits.isZoomedIn(zoomScale.toDouble())

    private fun transform() = ZoomTransform(zoomScale.toDouble(), zoomX.toDouble(), zoomY.toDouble())

    private fun applyTransform(t: ZoomTransform) {
        zoomScale = t.scale.toFloat()
        zoomX = t.translateX.toFloat()
        zoomY = t.translateY.toFloat()
    }

    private fun clamped(t: ZoomTransform): ZoomTransform =
        ZoomMath.pagedClamp(t, viewportW.toDouble(), viewportH.toDouble(), overflowOfCurrent(), minScale())

    internal fun resetZoom() {
        applyTransform(ZoomTransform.Identity)
        settledScale = 1f
    }

    /** A wide page may start zoomed in on the side its reading direction begins at. */
    private fun applyAutoZoom() {
        val cell = cells.getOrNull(current) ?: return
        if (cell.isSpread || viewportW <= 0) return
        val key = StripRow.pageKey(cell.chapterId, cell.firstPage)
        val aspect = learned[key]?.aspect ?: return
        if (key in autoZoomed) return
        val wide = WidePages.treatment(settings, false, cell.firstPage, aspect, viewportW < viewportH)
        if (wide != WideTreatment.AutoZoom) return
        autoZoomed += key
        applyTransform(clamped(WidePages.autoZoom(settings, aspect, viewportW.toDouble(), viewportH.toDouble())))
    }

    // ------------------------------------------------------------------ Window of pages

    internal fun refreshWindow() {
        if (cells.isEmpty()) return
        val here = current
        val wanted = HashSet<String>()
        val width = decodeWidth()
        for (offset in WINDOW) {
            val cell = cells.getOrNull(here + offset) ?: continue
            for (page in cell.pages) {
                val key = StripRow.pageKey(cell.chapterId, page)
                wanted += key
                val ref = cell.refs[cell.pages.indexOf(page)]
                store.request(store.slot(key, ref), width, urgent = abs(offset) <= 1)
            }
        }
        store.cancelLoadsOutside(wanted)
        store.trim(wanted)
    }

    private fun decodeWidth(): Int {
        val sharp = kotlin.math.ceil(max(1f, settledScale).toDouble()).toInt()
        return (viewportW * HEADROOM * sharp).coerceAtLeast(1)
    }

    /** Memory is short: every picture off the pages near the one on show goes. */
    fun trimMemory() {
        val keep = HashSet<String>()
        for (offset in -1..1) {
            val cell = cells.getOrNull(current + offset) ?: continue
            for (page in cell.pages) keep += StripRow.pageKey(cell.chapterId, page)
        }
        store.trimAll(keep)
    }

    // ------------------------------------------------------------------ Landing and commands

    private fun applyPending() {
        if (cells.isEmpty() || viewportW <= 0) return
        val landing = pendingLanding
        val point = resumePoint
        when {
            landing != null -> {
                pendingLanding = null
                handledLanding = landing.id
                resumePoint = null
                showCell(PagedCells.cellOfPage(cells, landing.page ?: 0))
                scope.launch { send(ReaderEvent.LandingHandled(landing.id)) }
            }

            point != null -> {
                resumePoint = null
                when {
                    point.page >= 0 -> showCell(PagedCells.cellOfPage(cells, point.page))
                    point.fraction > 0.0 -> showCell(PagedProgress.cellOf(point.fraction, cells.size))
                }
            }
        }
        refreshWindow()
    }

    private fun handle(request: ReaderCommandRequest) {
        if (request.id == handledCommand) return
        handledCommand = request.id
        when (val action = CommandMapper.map(request.command, strip = false)) {
            is ComicAction.Turn -> {
                turn(action)
            }

            is ComicAction.ShowPage -> {
                showCell(PagedCells.cellOfPage(cells, action.page))
            }

            is ComicAction.ToFraction -> {
                showCell(PagedProgress.cellOf(action.fraction, cells.size))
            }

            is ComicAction.Zoom -> {
                zoomStep(action.zoomIn)
            }

            ComicAction.ResetZoom -> {
                animateZoom(ZoomTransform.Identity)
            }

            ComicAction.Flash, is ComicAction.ScrollViewport, is ComicAction.ScrollLine, null -> {
                // The flash is the body's, and a pager has no strip to scroll.
            }
        }
        scope.launch { send(ReaderEvent.CommandHandled(request.id)) }
    }

    private fun turn(action: ComicAction.Turn) {
        if (CommandMapper.dropsAutoTurn(action, zoomedIn, touching)) return
        val cell = cells.getOrNull(current)
        // A page taller than its cell is read down in steps before the next page turns in.
        if (cell != null && !cell.isSpread && !zoomedIn) {
            val overflow = overflowOfCurrent()
            val next = PagedPan.nextOffset(overflow, -zoomY.toDouble(), viewportH.toDouble(), action.forward)
            if (next != null) {
                animateZoom(ZoomTransform(1.0, 0.0, -next))
                return
            }
        }
        val target = current + if (action.forward) 1 else -1
        if (target !in cells.indices) return
        if (settings.animatePageTransitions) animateTo(target.toFloat(), TURN_MILLIS) else showCell(target)
    }

    internal fun showCell(index: Int) {
        if (cells.isEmpty()) return
        tween = null
        position = index.coerceIn(0, cells.lastIndex).toFloat()
        cellChanged()
    }

    private fun animateTo(
        target: Float,
        millis: Int,
    ) {
        tween = Tween(position, target, millis)
        activity()
        wake.trySend(Unit)
    }

    private fun animateZoom(target: ZoomTransform) {
        panTween = PanTween(transform(), clamped(target), ZOOM_MILLIS)
        wake.trySend(Unit)
    }

    private fun cellChanged() {
        val cell = current
        if (cell == lastCell) return
        val previous = lastCell
        lastCell = cell
        if (previous >= 0) {
            resetZoom()
            cells.getOrNull(previous)?.let { old -> autoZoomed.removeAll(old.pages.map { StripRow.pageKey(old.chapterId, it) }.toSet()) }
        }
        applyAutoZoom()
        layoutVersion++
        refreshWindow()
        measure(settled = true)
    }

    // ------------------------------------------------------------------ Input

    private fun activity() {
        if (activityThrottle.due()) send(ReaderEvent.ChromeActivity)
    }

    fun touching(down: Boolean) {
        if (touching == down) return
        touching = down
        send(ReaderEvent.TouchingPages(down))
    }

    /** One wheel step of [unitDp] a notch: pans the page on show if it has more to show that way, else turns the page. */
    fun wheel(
        notches: Float,
        precise: Boolean,
        unitDp: Float = WHEEL_PAN_DP,
    ) {
        activity()
        val cell = cells.getOrNull(current)
        if (cell != null && !cell.isSpread) {
            val t = transform()
            val overflow = overflowOfCurrent()
            if (zoomedIn || overflow > 0) {
                val dy = -notches * unitDp * density
                if (ZoomMath.canPanY(t, viewportH.toDouble(), overflow, dy.toDouble())) {
                    applyTransform(
                        ZoomMath.pagedPan(t, 0.0, dy.toDouble(), viewportW.toDouble(), viewportH.toDouble(), overflow, minScale()),
                    )
                    // The swipe that reached the edge does not also turn the page.
                    if (precise) wheelPager.spend(nowMillis())
                    return
                }
            }
        }
        stepByWheel(notches, precise)
    }

    /**
     * A sideways wheel or swipe. A zoomed page moves across. Otherwise a swipe takes the pages along with the fingers, never more
     * than one on, and a tilted wheel turns a page toward the side the reading goes.
     */
    fun horizontalWheel(
        notches: Float,
        precise: Boolean,
        unitDp: Float = WHEEL_PAN_DP,
    ) {
        activity()
        val dx = -notches * unitDp * density
        if (zoomedIn) {
            val t = transform()
            val overflow = overflowOfCurrent()
            applyTransform(ZoomMath.pagedPan(t, dx.toDouble(), 0.0, viewportW.toDouble(), viewportH.toDouble(), overflow, minScale()))
            return
        }
        if (vertical) return
        if (precise) swipe(dx) else stepByWheel(if (reverse) -notches else notches, precise)
    }

    private fun swipe(dx: Float) {
        val from = swipeFrom ?: position.roundToInt().toFloat().also { swipeFrom = it }
        drag(dx, 0f)
        position = position.coerceIn(from - 1f, from + 1f)
        swipeEnd?.cancel()
        swipeEnd =
            scope.launch {
                delay(SWIPE_QUIET_MILLIS)
                swipeFrom = null
                // A short swipe is enough to turn: past this part of a page it goes on, as a flick would.
                val moved = position - from
                val sign = if (reverse) -1f else 1f
                val flick = if (abs(moved) > SWIPE_TURN_AT) -sign * moved.sign * SWIPE_FLICK else 0f
                dragEnd(flick, 0f, touch = flick != 0f)
            }
    }

    private fun stepByWheel(
        notches: Float,
        precise: Boolean,
    ) {
        val step = wheelPager.feed(notches, precise, nowMillis())
        if (step != 0) send(ReaderEvent.StepPage(forward = step > 0))
    }

    /** A drag with the button down. A zoomed page pans first and hands what it cannot pan over to the pager. */
    fun drag(
        dx: Float,
        dy: Float,
    ) {
        tween = null
        activity()
        val t = transform()
        val w = viewportW.toDouble()
        val h = viewportH.toDouble()
        val overflow = overflowOfCurrent()
        var pagerDelta = if (vertical) dy else dx
        if (t.scale > 1.0 || overflow > 0) {
            val moveX = ZoomMath.canPanX(t, w, dx.toDouble())
            val moveY = ZoomMath.canPanY(t, h, overflow, dy.toDouble())
            val panned =
                ZoomMath.pagedPan(
                    t,
                    if (moveX) dx.toDouble() else 0.0,
                    if (moveY) dy.toDouble() else 0.0,
                    w,
                    h,
                    overflow,
                    minScale(),
                )
            applyTransform(panned)
            pagerDelta = if (vertical) (if (moveY) 0f else dy) else (if (moveX) 0f else dx)
            if (zoomedIn && !(if (vertical) !moveY else !moveX)) return
        }
        if (pagerDelta == 0f) return
        dragging = true
        val extent = (if (vertical) viewportH else viewportW).coerceAtLeast(1)
        val sign = if (reverse) -1f else 1f
        val next = position - sign * pagerDelta / extent
        val last = max(0, cells.lastIndex).toFloat()
        // Past the first or last cell the pager gives way less, and the pull hint grows.
        position = if (next < 0f || next > last) position - sign * pagerDelta / extent * OVERSCROLL_RESISTANCE else next
        if (position < 0f || position > last) {
            pullFor(
                if (position >
                    last
                ) {
                    PullDirection.Next
                } else {
                    PullDirection.Previous
                },
                abs(position - position.coerceIn(0f, last)) * extent / density,
            )
        }
        layoutVersion++
    }

    private fun pullFor(
        direction: PullDirection,
        dp: Float,
    ) {
        val update = pull.update(direction, dp.toDouble())
        pullState = update.state
    }

    /** The drag ended: the pager settles on the nearest cell, one on from where it began if it was thrown that way. */
    fun dragEnd(
        velocityX: Float,
        velocityY: Float,
        touch: Boolean,
    ) {
        if (!dragging) return
        dragging = false
        val last = max(0, cells.lastIndex).toFloat()
        val extent = (if (vertical) viewportH else viewportW).coerceAtLeast(1)
        val velocity = (if (vertical) velocityY else velocityX) * (if (reverse) -1f else 1f)
        val overshoot = position - position.coerceIn(0f, last)
        if (overshoot != 0f) {
            val forward = overshoot > 0
            val end = pull.finish()
            pullState = null
            val distanceDp = abs(overshoot) * extent / density
            if (settings.chapterNavigation.isPull) {
                end.armed?.let {
                    send(ReaderEvent.PullReleased(it, end.distance))
                }
            } else {
                send(ReaderEvent.PagedOverscroll(forward, distanceDp.toDouble()))
            }
        }
        val base = position.coerceIn(0f, last)
        val nearest = base.roundToInt()
        val drift = base - base.toInt()
        val thrown = abs(velocity) > FLICK_SPEED && touch
        val target =
            when {
                thrown && velocity < 0 -> kotlin.math.ceil(base.toDouble()).toFloat()
                thrown && velocity > 0 -> kotlin.math.floor(base.toDouble()).toFloat()
                drift == 0f -> base
                else -> nearest.toFloat()
            }.coerceIn(0f, last)
        animateTo(target, SETTLE_MILLIS)
    }

    /** A click at ([x], [y]): the Retry of a page that failed, or a tap for the holder. */
    fun tap(
        x: Float,
        y: Float,
        secondary: Boolean,
    ) {
        val hit = pageAt(x, y)
        if (hit != null && hit.retry) {
            store.retry(hit.slot)
            return
        }
        val cell = cells.getOrNull(current)
        send(
            TapEvents.tap(
                x,
                y,
                viewportW,
                viewportH,
                secondary = secondary,
                chapterId = hit?.chapterId ?: cell?.chapterId,
                page = hit?.pageNumber ?: cell?.firstPage,
            ),
        )
    }

    private class PageHit(
        val chapterId: String,
        val pageNumber: Int,
        val slot: PageSlot,
        val retry: Boolean,
    )

    /** The page under a point and its slot, and whether the point is on the Retry of a page that failed. */
    private fun pageAt(
        x: Float,
        y: Float,
    ): PageHit? {
        val cell = cells.getOrNull(current) ?: return null
        val count = cell.pages.size
        val half = viewportW / count.toFloat()
        val column = (x / half).toInt().coerceIn(0, count - 1)
        val index = if (reverse && count == 2) count - 1 - column else column
        val page = cell.pages[index]
        val slot = store.existing(StripRow.pageKey(cell.chapterId, page)) ?: return null
        val retry = slot.phase is PagePhase.Failed && PagePlaceholder.onRetry(x - column * half, y, half, viewportH.toFloat(), density)
        return PageHit(cell.chapterId, page, slot, retry)
    }

    fun doubleTap(
        x: Float,
        y: Float,
    ) {
        if (!settings.doubleTapToZoom) return
        val target = ZoomTransform.doubleTap(transform(), x.toDouble(), y.toDouble(), overflowOfCurrent())
        animateZoom(target)
        scheduleSettledScale()
    }

    /** A pinch or a Ctrl wheel about ([x], [y]). */
    fun zoomBy(
        factor: Double,
        x: Double,
        y: Double,
    ) {
        activity()
        val t = transform()
        val moved =
            ZoomMath.pagedScaleAbout(
                t,
                t.scale * factor,
                x,
                y,
                viewportW.toDouble(),
                viewportH.toDouble(),
                overflowOfCurrent(),
                minScale(),
            )
        panTween = null
        applyTransform(moved)
        scheduleSettledScale()
    }

    /** Two fingers moving together pan the page. */
    fun pan(
        dx: Float,
        dy: Float,
    ) {
        val t = transform()
        applyTransform(
            ZoomMath.pagedPan(t, dx.toDouble(), dy.toDouble(), viewportW.toDouble(), viewportH.toDouble(), overflowOfCurrent(), minScale()),
        )
    }

    fun zoomStep(zoomIn: Boolean) {
        val next =
            ZoomTransform.stepTransform(
                transform(),
                viewportW.toDouble(),
                viewportH.toDouble(),
                zoomIn,
                settings.disableZoomOut,
                overflowOfCurrent(),
            )
        animateZoom(next)
        scheduleSettledScale()
    }

    private var settledJob: Job? = null

    private fun scheduleSettledScale() {
        settledJob?.cancel()
        settledJob =
            scope.launch {
                delay(SETTLE_SCALE_MILLIS)
                if (settledScale != zoomScale) {
                    settledScale = zoomScale
                    refreshWindow()
                }
            }
    }

    // ------------------------------------------------------------------ Motion

    private class Tween(
        val from: Float,
        val to: Float,
        val millis: Int,
    ) {
        var elapsed = 0f
    }

    private class PanTween(
        val from: ZoomTransform,
        val to: ZoomTransform,
        val millis: Int,
    ) {
        var elapsed = 0f
    }

    /** Runs the slide of a page turn and the glide of a zoom, a frame at a time while one is going. */
    suspend fun runMotion() {
        for (ignored in wake) {
            var last = 0L
            while (tween != null || panTween != null) {
                withFrameNanos { now ->
                    val millis = if (last == 0L) FIRST_FRAME_MILLIS else minOf((now - last) / NANOS_PER_MILLI, MAX_FRAME_MILLIS)
                    last = now
                    step(millis.toFloat())
                }
            }
        }
    }

    private fun step(millis: Float) {
        tween?.let { move ->
            move.elapsed += millis
            val share = (move.elapsed / move.millis).coerceIn(0f, 1f)
            val eased = 1f - (1f - share) * (1f - share) * (1f - share)
            position = move.from + (move.to - move.from) * eased
            if (share >= 1f) {
                position = move.to
                tween = null
                cellChanged()
            }
        }
        panTween?.let { move ->
            move.elapsed += millis
            val share = (move.elapsed / move.millis).coerceIn(0f, 1f)
            val eased = 1f - exp(-EASE * share)
            applyTransform(ZoomMath.lerp(move.from, move.to, (eased / (1f - exp(-EASE))).toDouble()))
            if (share >= 1f) {
                applyTransform(move.to)
                panTween = null
            }
        }
    }

    // ------------------------------------------------------------------ Reports

    /** Reports the cell on show whenever the pager comes to rest or the cells change. */
    suspend fun track() {
        snapshotFlow { Pair(position, layoutVersion) }.collectLatest {
            cellChanged()
            if (position == position.roundToInt().toFloat()) measure(settled = true)
            delay(SETTLE_REPORT_MILLIS)
            measure(settled = true)
        }
    }

    private fun measure(settled: Boolean) {
        val cell = cells.getOrNull(current) ?: return
        if (tween != null || dragging) return
        val lastPage =
            cell.chapterId.let { id ->
                book.chapters
                    .firstOrNull { it.chapterId == id }
                    ?.pages
                    ?.size ?: 0
            }
        val decoded = lastPage == 0 || StripRow.pageKey(cell.chapterId, lastPage - 1) in shownPages
        reporter.offer(ViewportMath.paged(cell.chapterId, cell.firstPage, current, cells.size, decoded, cell.pages.size), settled)
    }

    private fun sendViewport(report: ReaderEvent.ComicViewport) = send(report)

    /** The strip's twin for the zoom buttons: which of the two answer. */
    val buttons: ZoomButtonState get() = ZoomLimits.buttons(zoomScale.toDouble(), settings.disableZoomOut)

    /** Whether a click at the given shares of the window only shows or hides the controls. */
    fun togglesChrome(
        x: Float,
        y: Float,
    ): Boolean = TapZones.togglesChrome(settings, x.toDouble() / viewportW.coerceAtLeast(1), y.toDouble() / viewportH.coerceAtLeast(1))

    /** Stops the loads and frees the pictures. */
    fun release() {
        store.release()
    }

    /** The aspect of the page [key] once its header was read. */
    internal fun learnedAspect(key: String): Double? = learned[key]?.aspect

    internal val isReverse: Boolean get() = reverse
    internal val isVertical: Boolean get() = vertical

    private companion object {
        const val NONE = -1L
        const val DECODE_THREADS = 2
        const val HEADROOM = 2
        val WINDOW = intArrayOf(0, 1, -1, 2, -2)
        const val TURN_MILLIS = 220
        const val SETTLE_MILLIS = 180
        const val ZOOM_MILLIS = 200
        const val EASE = 4f
        const val FLICK_SPEED = 600f
        const val OVERSCROLL_RESISTANCE = 0.35f
        const val WHEEL_PAN_DP = 96f
        const val SWIPE_QUIET_MILLIS = 120L
        const val SWIPE_TURN_AT = 0.15f
        const val SWIPE_FLICK = 100_000f
        const val SETTLE_SCALE_MILLIS = 220L
        const val SETTLE_REPORT_MILLIS = 120L
        const val NANOS_PER_MILLI = 1_000_000L
        const val FIRST_FRAME_MILLIS = 8L
        const val MAX_FRAME_MILLIS = 100L
    }
}
