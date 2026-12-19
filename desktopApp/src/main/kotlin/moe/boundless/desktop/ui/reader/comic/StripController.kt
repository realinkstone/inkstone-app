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
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.ReaderBudgets
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.SmoothWheel
import moe.boundless.core.model.reader.StripGeometry
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.desktop.reader.PageDecoder
import moe.boundless.desktop.reader.PageDims
import moe.boundless.desktop.reader.ReaderPageFiles
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.comic.flow.StitchedStrip
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * The long strip of a comic: the pages of the book in one column, scrolled by the wheel, the keys, a drag and the holder's commands.
 * It owns the geometry, the scroll, the zoom and the pages' loading, and it tells the holder only what the holder decides on (the
 * viewport, a decoded page, a tap, a pull). The view draws what it holds ([StripDraw]) and reads the scroll, the zoom and the pan
 * while it draws, so moving the strip redraws it and recomposes nothing.
 *
 * Everything runs on the main thread.
 */
@Stable
@OptIn(ExperimentalCoroutinesApi::class)
internal class StripController(
    private val scope: CoroutineScope,
    files: ReaderPageFiles,
    private val device: ReaderDevice,
    private val send: (ReaderEvent) -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    decoding: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(DECODE_THREADS),
) : PageListener {
    private val budgets = ReaderBudgets.of(device.tier)

    // The picture budget of the window, in bytes: a number of screens, as the shared budgets say.
    private var budgetBytes = budgets.cacheCapBytes

    internal val store = PageStore(files, scope, decoding, { budgetBytes }, this)

    // ---- What the holder says. Set by [configure].
    var settings: ComicReaderSettings = ComicReaderSettings()
        private set
    var book: ComicBook = ComicBook(emptyList(), null)
        private set
    private var autoScroll = ReaderAutoScroll()
    private var chromeVisible = true
    private var handledCommand = NONE
    private var handledLanding = NONE
    private var pendingLanding: ReaderLanding? = null
    private var resumePoint: ResumePoint? = null
    private var firstChapterId: String? = null

    // ---- The window.
    var viewportW = 0
        private set
    var viewportH = 0
        private set
    var density = 1f
        private set

    // ---- The layout.
    internal var rows: List<StripRow> = emptyList()
        private set
    internal var geometry: StripGeometry? = null
        private set
    private var chapterStarts: List<Int> = emptyList()
    private var chapterTops: List<Double> = emptyList()
    private val learned = HashMap<String, PageDims>()
    private val shownPages = HashSet<String>()
    internal var sideInsetPx = 0
        private set
    internal var gapPx = 0
        private set
    internal var columnWidthPx = 1
        private set
    private var rebuildQueued = false

    /** Bumped whenever the layout changes, so the drawing and the overlays that depend on it run again. */
    var layoutVersion by mutableIntStateOf(0)
        private set

    // ---- The view, read while drawing.
    var scroll by mutableFloatStateOf(0f)
        private set
    var scale by mutableFloatStateOf(1f)
        private set
    var panX by mutableFloatStateOf(0f)
        private set

    /** How far the strip is held past its end by a pull, in screen pixels: the rubber band. */
    var pullShift by mutableFloatStateOf(0f)
        private set

    /** The pull hint to draw, or null. */
    var pullState: ChapterPullState? by mutableStateOf(null)
        private set

    /** The chapter the pull opens, for the hint. */
    var pullLabel: String? by mutableStateOf(null)
        private set

    /** The buttons of the zoom (the strip has none, but the keys and the commands ask the same limits). */
    val zoomedIn: Boolean get() = ZoomLimits.isZoomedIn(scale.toDouble())

    // ---- Motion.
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var glide = 0f
    private var fling = 0f
    private var tween: Tween? = null
    private var releasingPull = false
    private val pacer = AutoScrollPacer()
    private var autoRunning = false
    private var touching = false
    private var settledScale = 1f
    private val reporter =
        ViewportReporter(nowMillis, { delayMillis, action ->
            scope.launch {
                delay(delayMillis)
                action()
            }
        }, ::sendViewport)
    private val activityThrottle = ActivityThrottle(nowMillis)
    private val pull = PullGesture()
    private var pullPx = 0f
    private var pullEdge = PullDirection.Next
    private var wheelRelease: Job? = null

    /** Takes what the holder says now. Called after every composition that changed it. */
    fun configure(
        book: ComicBook,
        settings: ComicReaderSettings,
        autoScroll: ReaderAutoScroll,
        chromeVisible: Boolean,
        command: ReaderCommandRequest?,
        resume: ResumePoint?,
    ) {
        val firstTime = rows.isEmpty() && this.book.chapters.isEmpty()
        val before = this.settings
        val bookChanged = this.book !== book && this.book != book
        this.settings = settings
        this.autoScroll = autoScroll
        this.chromeVisible = chromeVisible
        if (firstTime) resumePoint = resume
        if (bookChanged) bookReplaced(this.book, book)
        this.book = book
        book.landing?.let { if (it.id != handledLanding) pendingLanding = it }
        if (bookChanged || before != settings) {
            pull.configure(settings.chapterNavigation, canPrevious = true, canNext = book.chapters.lastOrNull()?.endsSeries == false)
            pullLabelFor(book)
            relayout(rebuildRows = true)
        }
        applyPending()
        syncAutoScroll()
        command?.let(::handle)
    }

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
        relayout(rebuildRows = false)
        applyPending()
        layoutVersion++
    }

    private fun bookReplaced(
        old: ComicBook,
        new: ComicBook,
    ) {
        val first = new.chapters.firstOrNull()?.chapterId
        if (first != firstChapterId) {
            // Another chapter opens: every row is new, so nothing of the old one counts as decoded or reported.
            firstChapterId = first
            shownPages.clear()
            reporter.reset()
            if (new.landing == null && old.chapters.isNotEmpty()) {
                scroll = 0f
                resumePoint = null
            }
        }
    }

    private fun pullLabelFor(book: ComicBook) {
        pullLabel = book.chapters.lastOrNull()?.nextLabel
    }

    // ------------------------------------------------------------------ Layout

    private fun relayout(rebuildRows: Boolean) {
        val oldGeometry = geometry
        val oldRows = rows
        var anchorKey: String? = null
        var into = 0f
        if (oldGeometry != null && oldRows.isNotEmpty()) {
            val index = oldGeometry.pageForOffset(scroll.toDouble()).coerceIn(0, oldRows.lastIndex)
            anchorKey = oldRows[index].key
            into = scroll - oldGeometry.offsetForPage(index).toFloat()
        }
        if (rebuildRows) rows = StripRows.of(book, settings)
        if (viewportW <= 0 || viewportH <= 0) {
            geometry = null
            layoutVersion++
            return
        }
        val widthDp = viewportW / density.toDouble()
        val heightDp = viewportH / density.toDouble()
        val auto = StripLayout.autoInsetDp(widthDp, heightDp, device.isLargeWindow)
        val side = StripLayout.sideInsetDp(settings.longStripSidePadding, auto, widthDp)
        sideInsetPx = (side * density).toInt()
        gapPx = StripLayout.gapPx(settings, density)
        columnWidthPx = StripLayout.columnWidthPx(viewportW, sideInsetPx)
        val fit = StripLayout.fit(settings)
        val portrait = viewportW < viewportH
        val dividerPx = (StripLayout.DIVIDER_ESTIMATE_DP * density).toInt()
        val endPx = (StripLayout.END_ESTIMATE_DP * density).toInt()
        val made =
            StripLayout.geometry(
                rows = rows,
                columnWidthPx = columnWidthPx,
                gapPx = gapPx,
                aspectOf = { row ->
                    val dims = learned[row.key]
                    val rotated = WidePages.treatment(settings, true, row.page, dims?.aspect, portrait) == WideTreatment.Rotate
                    StripLayout.effectiveAspect(fit, dims, columnWidthPx, rotated)
                },
                heightOf = { row -> if (row is StripRow.Divider) dividerPx else endPx },
            )
        geometry = made
        chapterStarts = StripRows.chapterStarts(rows)
        chapterTops = chapterStarts.map { made.offsetForPage(it) }
        if (anchorKey != null) {
            val index = rows.indexOfFirst { it.key == anchorKey }
            if (index >= 0) scroll = made.offsetForPage(index).toFloat() + into
        }
        clampScroll()
        panX =
            ZoomMath
                .stripClamp(
                    ZoomTransform(scale.toDouble(), panX.toDouble(), 0.0),
                    viewportW.toDouble(),
                    minScale(),
                ).translateX
                .toFloat()
        layoutVersion++
    }

    override fun dims(
        slot: PageSlot,
        dims: PageDims,
    ) {
        if (learned[slot.key] == dims) return
        learned[slot.key] = dims
        if (rebuildQueued) return
        rebuildQueued = true
        scope.launch {
            rebuildQueued = false
            relayout(rebuildRows = false)
            measure(settled = false)
        }
    }

    override fun decoded(slot: PageSlot) {
        val dims = learned[slot.key]
        val row = rows.firstOrNull { it.key == slot.key } as? StripRow.Page ?: return
        if (shownPages.add(slot.key)) {
            val aspect = dims?.aspect ?: slot.page?.let { it.sourceWidth.toDouble() / it.sourceHeight } ?: return
            send(ReaderEvent.PageDecoded(row.chapterId, row.page, aspect))
        }
        measure(settled = false)
    }

    private fun minScale(): Double = ZoomLimits.minScale(settings.disableZoomOut)

    internal val shown: Double get() = viewportH / scale.toDouble()

    private val maxScroll: Float
        get() {
            val g = geometry ?: return 0f
            return max(0.0, g.totalExtent - shown).toFloat()
        }

    private fun clampScroll() {
        scroll = scroll.coerceIn(0f, maxScroll)
    }

    // ------------------------------------------------------------------ Window of pages

    /** Asks for the pages near the viewport and lets go of the ones far from it. */
    internal fun refreshWindow() {
        val g = geometry ?: return
        if (rows.isEmpty()) return
        val view = shown
        val top = scroll.toDouble()
        val first = g.pageForOffset(top - view * BEHIND)
        val last = g.pageForOffset(top + view * (1 + AHEAD))
        val wanted = HashSet<String>()
        val width = decodeWidth()
        val centre = g.pageForOffset(top + view / 2)
        // Nearest the middle of the screen first, so the page being read is never queued behind one that is not.
        var distance = 0
        while (centre - distance >= first || centre + distance <= last) {
            for (index in intArrayOf(centre + distance, centre - distance).distinct()) {
                if (index !in first..last) continue
                val row = rows.getOrNull(index) as? StripRow.Page ?: continue
                wanted += row.key
                val onScreen = g.offsetForPage(index) < top + view && g.offsetForPage(index) + StripLayout.slot(g, index) > top
                store.request(store.slot(row.key, row.ref), width, urgent = onScreen)
            }
            distance++
        }
        store.cancelLoadsOutside(wanted)
        store.trim(wanted)
    }

    private fun decodeWidth(): Int {
        if (settings.scaleType == ScaleType.OriginalSize) return PageDecoder.MAX_WIDTH
        val sharp = ceil(max(1f, settledScale)).toInt()
        val width = columnWidthPx * sharp
        return ((width + DECODE_STEP - 1) / DECODE_STEP) * DECODE_STEP
    }

    /** Memory is short: every picture off the screen goes. */
    fun trimMemory() {
        val g = geometry ?: return
        val keep = HashSet<String>()
        val first = g.pageForOffset(scroll.toDouble())
        val last = g.pageForOffset(scroll + shown)
        for (index in first..last) (rows.getOrNull(index) as? StripRow.Page)?.let { keep += it.key }
        store.trimAll(keep)
    }

    // ------------------------------------------------------------------ Landing and commands

    private fun applyPending() {
        val g = geometry ?: return
        if (rows.isEmpty() || viewportW <= 0) return
        val landing = pendingLanding
        val point = resumePoint
        when {
            landing != null -> {
                pendingLanding = null
                handledLanding = landing.id
                resumePoint = null
                val page = landing.page
                val fraction = landing.fraction
                when {
                    page != null -> showPage(landing.chapterId, page)
                    fraction != null -> scrollToFraction(landing.chapterId, fraction)
                    else -> showPage(landing.chapterId, 0)
                }
                scope.launch { send(ReaderEvent.LandingHandled(landing.id)) }
            }

            point != null -> {
                // The reader came back from a page pushed over it, or switched layout: the strip stands where it stood.
                resumePoint = null
                val id =
                    point.chapterId?.takeIf { wanted -> book.chapters.any { it.chapterId == wanted } }
                        ?: book.chapters.firstOrNull()?.chapterId
                if (id != null) {
                    when {
                        point.page >= 0 -> showPage(id, point.page)
                        point.fraction > 0.0 && book.chapters.size == 1 -> scrollToFraction(id, point.fraction)
                    }
                }
            }
        }
        if (g.pageCount > 0) refreshWindow()
    }

    private fun handle(request: ReaderCommandRequest) {
        if (request.id == handledCommand) return
        handledCommand = request.id
        when (val action = CommandMapper.map(request.command, strip = true)) {
            is ComicAction.ScrollViewport -> {
                animateBy(ScrollTargets.viewportPx(action.forward, action.share, viewportH).toFloat() / scale, SCROLL_MILLIS)
            }

            is ComicAction.ScrollLine -> {
                animateBy(ScrollTargets.linePx(action.forward, density).toFloat() / scale, LINE_MILLIS)
            }

            is ComicAction.ShowPage -> {
                showPage(action.chapterId, action.page)
            }

            is ComicAction.ToFraction -> {
                scrollToFraction(action.chapterId, action.fraction)
            }

            is ComicAction.Zoom -> {
                zoomStep(action.zoomIn)
            }

            ComicAction.ResetZoom -> {
                zoomTo(1.0, viewportW / 2.0, viewportH / 2.0)
            }

            ComicAction.Flash, is ComicAction.Turn, null -> {
                // The flash is the body's, and a strip has no page to turn.
            }
        }
        scope.launch { send(ReaderEvent.CommandHandled(request.id)) }
    }

    /** The strip scrolls so that [page] of [chapterId] is at the top. */
    internal fun showPage(
        chapterId: String,
        page: Int,
    ) {
        val g = geometry ?: return
        val row = StripRows.indexOfPage(rows, chapterId, page)
        if (row < 0) return
        stop()
        scroll = g.offsetForPage(row).toFloat()
        clampScroll()
        afterJump()
    }

    private fun scrollToFraction(
        chapterId: String,
        fraction: Double,
    ) {
        val g = geometry ?: return
        val index = chapterStarts.indexOfFirst { rows[it].chapterId == chapterId }
        if (index < 0) return
        val view = shown.toInt()
        // The inverse of the report: a chapter of a stitched strip is scrolled over its own range, a lone chapter over the strip.
        val range = StitchedStrip.chapterRange(chapterStarts.map { g.offsetForPage(it) }, index, g.totalExtent, view.toDouble())
        val offset =
            if (range == null) {
                ScrollTargets.fractionOffsetPx(fraction, ViewportMath.stripExtentPx(g, view))
            } else {
                range.start + ScrollTargets.fractionOffsetPx(fraction, range.extent)
            }
        stop()
        scroll = offset.toFloat()
        clampScroll()
        afterJump()
    }

    private fun afterJump() {
        refreshWindow()
        layoutVersion++
        measure(settled = true)
    }

    // ------------------------------------------------------------------ Input

    /** A wheel notch or a touch pad swipe: [notches] positive scrolls down. */
    fun wheel(
        notches: Float,
        smooth: Boolean,
    ) {
        if (notches == 0f) return
        activity()
        val pixels = notches * SmoothWheel.NOTCH_DP.toFloat() * density
        if (smooth && settings.smoothWheelScroll) {
            glide =
                SmoothWheel
                    .queue(
                        glide.toDouble(),
                        -notches.toDouble(),
                        SmoothWheel.NOTCH_DP * density.toDouble(),
                        SmoothWheel.QUEUE_LIMIT_DP * density.toDouble(),
                    ).toFloat()
            fling = 0f
            tween = null
            wake.trySend(Unit)
        } else {
            scrollByScreen(pixels)
        }
    }

    /** Moves a zoomed strip sideways by [dxDp], right when positive. A strip that fits stays where it is. */
    fun panAcross(dxDp: Float) {
        if (scale <= 1.0f) return
        activity()
        panX =
            ZoomMath
                .stripPan(
                    ZoomTransform(scale.toDouble(), panX.toDouble(), 0.0),
                    (dxDp * density).toDouble(),
                    viewportW.toDouble(),
                    minScale(),
                ).translateX
                .toFloat()
        layoutVersion++
    }

    /** Moves the strip by [dy] screen pixels, down when positive. What the strip cannot move is a pull. */
    internal fun scrollByScreen(dy: Float) {
        val wanted = dy / scale
        val before = scroll
        scroll = (before + wanted).coerceIn(0f, maxScroll)
        val moved = scroll - before
        val overflow = (wanted - moved) * scale
        if (abs(overflow) > OVERFLOW_EPSILON) {
            pullBy(overflow)
        } else if (releasingPull.not() && pullPx != 0f && abs(moved) > 0f) {
            pullEnd()
        }
    }

    private fun scrollByContent(dy: Float) {
        val before = scroll
        scroll = (before + dy).coerceIn(0f, maxScroll)
    }

    private fun animateBy(
        delta: Float,
        millis: Int,
    ) {
        animateTo((scroll + delta).coerceIn(0f, maxScroll), millis)
    }

    private fun animateTo(
        target: Float,
        millis: Int,
    ) {
        activity()
        glide = 0f
        fling = 0f
        tween = Tween(scroll, target, millis)
        wake.trySend(Unit)
    }

    /** Stops every motion: the strip is about to be placed. */
    internal fun stop() {
        glide = 0f
        fling = 0f
        tween = null
    }

    fun touching(down: Boolean) {
        if (touching == down) return
        touching = down
        send(ReaderEvent.TouchingPages(down))
        if (down) stop()
        syncAutoScroll()
    }

    /** A drag of the pointer: the strip follows it, and a zoomed strip moves sideways too. */
    fun drag(
        dx: Float,
        dy: Float,
    ) {
        stop()
        activity()
        if (scale > 1.0f) {
            panX =
                ZoomMath
                    .stripPan(
                        ZoomTransform(scale.toDouble(), panX.toDouble(), 0.0),
                        dx.toDouble(),
                        viewportW.toDouble(),
                        minScale(),
                    ).translateX
                    .toFloat()
        }
        scrollByScreen(-dy)
    }

    /** The drag ended at [velocity] screen pixels a second, down positive. A mouse drag stops where it was let go. */
    fun dragEnd(
        velocity: Float,
        glideOn: Boolean,
    ) {
        pullEnd()
        if (!glideOn || abs(velocity) < FLING_MIN) return
        fling = -velocity / scale
        wake.trySend(Unit)
    }

    /** A pinch or a Ctrl wheel: the strip zooms by [factor] about ([x], [y]). */
    fun zoomBy(
        factor: Double,
        x: Double,
        y: Double,
    ) = zoomTo(scale * factor, x, y)

    /** Zooms to [target] about a point of the screen, keeping what is under it where it is. */
    fun zoomTo(
        target: Double,
        x: Double,
        y: Double,
    ) {
        if (viewportW <= 0) return
        activity()
        val current = ZoomTransform(scale.toDouble(), panX.toDouble(), 0.0)
        val result = ZoomMath.stripScaleAbout(current, target, x, y, viewportW.toDouble(), minScale())
        scale = result.transform.scale.toFloat()
        panX = result.transform.translateX.toFloat()
        scroll = (scroll + result.scrollBy.toFloat()).coerceIn(0f, maxScroll)
        layoutVersion++
        scheduleSettledScale()
    }

    private var settledJob: Job? = null

    private fun scheduleSettledScale() {
        settledJob?.cancel()
        settledJob =
            scope.launch {
                delay(SETTLE_MILLIS)
                if (settledScale != scale) {
                    settledScale = scale
                    refreshWindow()
                }
            }
    }

    /** The plus and minus keys and the zoom command: one step about the middle of the window. */
    fun zoomStep(zoomIn: Boolean) {
        val target = ZoomTransform.stepScale(scale.toDouble(), zoomIn, minScale())
        zoomTo(target, viewportW / 2.0, viewportH / 2.0)
    }

    /** The double click: out when zoomed in, else in about the pointer. */
    fun doubleTap(
        x: Double,
        y: Double,
    ) {
        if (!settings.doubleTapToZoom || !settings.longStripPinchZoom) return
        val target = if (scale > ZoomTransform.DOUBLE_TAP_OUT_ABOVE) 1.0 else ZoomTransform.DOUBLE_TAP_SCALE
        zoomTo(target, x, y)
    }

    private fun activity() {
        if (activityThrottle.due()) send(ReaderEvent.ChromeActivity)
    }

    // ------------------------------------------------------------------ Taps

    /** What a click at ([x], [y]) hit. */
    internal fun hit(
        x: Float,
        y: Float,
    ): StripHit? {
        val g = geometry ?: return null
        if (rows.isEmpty()) return null
        val cx = (x - panX) / scale
        val cy = y / scale + scroll
        val index = g.pageForOffset(cy.toDouble())
        val row = rows.getOrNull(index) as? StripRow.Page ?: return null
        val top = g.offsetForPage(index)
        val height = StripLayout.slot(g, index) - gapPx
        if (cy > top + height) return null
        val slot = store.existing(row.key)
        val failed = slot?.phase is PagePhase.Failed
        val retry =
            failed &&
                PagePlaceholder.onRetry(
                    x = cx - sideInsetPx,
                    y = (cy - top).toFloat(),
                    width = columnWidthPx.toFloat(),
                    height = height.toFloat(),
                    density = density,
                    viewTop = (scroll - top).toFloat(),
                    viewBottom = (scroll + shown - top).toFloat(),
                )
        return StripHit(row, slot, retry)
    }

    internal class StripHit(
        val row: StripRow.Page,
        val slot: PageSlot?,
        val retry: Boolean,
    )

    /** A click that is a page's Retry, or a tap for the holder. */
    fun tap(
        x: Float,
        y: Float,
        secondary: Boolean,
    ) {
        val hit = hit(x, y)
        if (hit?.retry == true) {
            hit.slot?.let(store::retry)
            return
        }
        send(
            TapEvents.tap(
                x,
                y,
                viewportW,
                viewportH,
                longTap = false,
                secondary = secondary,
                chapterId = hit?.row?.chapterId,
                page = hit?.row?.page,
            ),
        )
    }

    // ------------------------------------------------------------------ Pull

    private fun pullBy(overflow: Float) {
        val edge = if (overflow > 0) PullDirection.Next else PullDirection.Previous
        if (edge != pullEdge) {
            pull.cancel()
            pullPx = 0f
        }
        pullEdge = edge
        // The pull is the way past the end, so it grows as the push goes on and gives back as the push turns round.
        pullPx = (pullPx + abs(overflow)).coerceAtMost(PULL_LIMIT_PX * density)
        releasingPull = false
        pullShift = (if (edge == PullDirection.Next) -1f else 1f) * pullPx * PULL_ELASTIC
        val dp = pullPx / density.toDouble()
        val update = pull.update(edge, dp)
        pullState = update.state
        wheelRelease?.cancel()
        wheelRelease =
            scope.launch {
                delay(WHEEL_RELEASE_MILLIS)
                pullEnd()
            }
    }

    private fun pullEnd() {
        wheelRelease?.cancel()
        if (pullPx == 0f && pullState == null) return
        val end = pull.finish()
        pullPx = 0f
        pullState = null
        releasingPull = true
        wake.trySend(Unit)
        end.armed?.let { send(ReaderEvent.PullReleased(it, end.distance)) }
    }

    // ------------------------------------------------------------------ Motion

    private class Tween(
        val from: Float,
        val to: Float,
        val millis: Int,
    ) {
        var elapsed = 0f
    }

    private fun motionActive(): Boolean = glide != 0f || fling != 0f || tween != null || autoRunning || (releasingPull && pullShift != 0f)

    /** Runs the glide of the wheel, the fling of a drag, the animated scrolls and the auto scroll, a frame at a time while any is going. */
    suspend fun runMotion() {
        for (ignored in wake) {
            var last = 0L
            while (motionActive()) {
                withFrameNanos { now ->
                    val dt = if (last == 0L) FIRST_FRAME_NANOS else min(now - last, MAX_FRAME_NANOS)
                    last = now
                    step(dt)
                }
            }
        }
    }

    private fun step(nanos: Long) {
        val millis = nanos / NANOS_PER_MILLI
        tween?.let { move ->
            move.elapsed += millis
            val share = (move.elapsed / move.millis).coerceIn(0f, 1f)
            val eased = 1f - (1f - share) * (1f - share) * (1f - share)
            scroll = (move.from + (move.to - move.from) * eased).coerceIn(0f, maxScroll)
            if (share >= 1f) tween = null
        }
        if (glide != 0f) {
            val moved = SmoothWheel.step(glide.toDouble(), millis.toDouble()).toFloat()
            glide -= moved
            if (SmoothWheel.finished(glide.toDouble())) glide = 0f
            scrollByScreen(moved)
            if ((scroll <= 0f && moved < 0f) || (scroll >= maxScroll && moved > 0f)) glide = 0f
        }
        if (fling != 0f) {
            scrollByContent(fling * millis / MILLIS_PER_SECOND)
            fling *= exp(-millis / FLING_TAU_MILLIS)
            if (abs(fling) < FLING_STOP || scroll <= 0f || scroll >= maxScroll) fling = 0f
        }
        if (autoRunning) {
            val pixels = pacer.step(nanos, autoScroll.pointsPerSecond, density)
            if (pixels != 0) {
                val before = scroll
                scrollByContent(pixels.toFloat())
                if (scroll == before) autoRunning = false
            }
        }
        if (releasingPull) {
            pullShift *= exp(-millis / PULL_RETURN_MILLIS)
            if (abs(pullShift) < 0.5f) {
                pullShift = 0f
                releasingPull = false
            }
        }
    }

    private fun syncAutoScroll() {
        val want = AutoScrollPacer.runs(autoScroll.playing, touching, chromeVisible, settings.autoScrollPauseWithChrome)
        if (want && !autoRunning) {
            autoRunning = true
            pacer.reset()
            wake.trySend(Unit)
        } else if (!want && autoRunning) {
            autoRunning = false
        }
    }

    // ------------------------------------------------------------------ Reports

    /** Reports the viewport whenever the strip moves, and once more when it comes to rest. Runs for as long as the strip is shown. */
    suspend fun track() {
        snapshotFlow { Triple(scroll, scale, layoutVersion) }.collectLatest {
            refreshWindow()
            measure(settled = false)
            delay(SETTLE_REPORT_MILLIS)
            measure(settled = true)
        }
    }

    private fun measure(settled: Boolean) {
        val report = report() ?: return
        reporter.offer(report, settled)
    }

    private fun sendViewport(report: ReaderEvent.ComicViewport) = send(report)

    private fun report(): ReaderEvent.ComicViewport? {
        val g = geometry ?: return null
        if (rows.isEmpty() || viewportH <= 0 || chapterStarts.isEmpty()) return null
        val offset = scroll.toDouble()
        val view = shown
        val extent = max(0.0, g.totalExtent - view)
        val inView = StripChapters.inView(chapterTops, offset)
        val chapterId = rows[chapterStarts[inView]].chapterId
        val centreRow = g.pageForOffset(offset + view / 2.0)
        val row = if (rows.getOrNull(centreRow)?.chapterId == chapterId) centreRow else g.pageForOffset(offset)
        // A stitched strip measures the chapter in view on its own, so the dock starts each chapter at 0 percent.
        val range = StitchedStrip.chapterRange(chapterTops, inView, g.totalExtent, view)
        return ViewportMath.strip(chapterId, StripRows.pageAt(rows, row), extent, offset, density, lastPageDecoded(chapterId), range)
    }

    private fun lastPageDecoded(chapterId: String): Boolean {
        val count =
            book.chapters
                .firstOrNull { it.chapterId == chapterId }
                ?.pages
                ?.size ?: return false
        return count == 0 || StripRow.pageKey(chapterId, count - 1) in shownPages
    }

    /** The rows whose overlays (a break between two chapters, the end of the last) are in the window now. */
    internal fun specialRowsInView(): List<Int> {
        val g = geometry ?: return emptyList()
        if (rows.isEmpty()) return emptyList()
        val first = g.pageForOffset(scroll.toDouble())
        val last = g.pageForOffset(scroll + shown)
        var found: ArrayList<Int>? = null
        for (index in first..last) {
            if (rows.getOrNull(index) is StripRow.Page) continue
            val list = found ?: ArrayList<Int>(2).also { found = it }
            list += index
        }
        return found ?: emptyList()
    }

    /** The Next card of the end block. */
    fun nextChapter() = send(ReaderEvent.NextChapter)

    /** The aspect of the page [key] once its header was read. */
    internal fun learnedAspect(key: String): Double? = learned[key]?.aspect

    /** Where the row at [index] starts, in content pixels. */
    internal fun rowTop(index: Int): Float = geometry?.offsetForPage(index)?.toFloat() ?: 0f

    /** The pixels the row at [index] is high, without the gap after it. */
    internal fun rowHeight(index: Int): Float {
        val g = geometry ?: return 0f
        return (StripLayout.slot(g, index) - gapPx).toFloat()
    }

    /** Stops the loads and frees the pictures. */
    fun release() {
        store.release()
    }

    private companion object {
        const val NONE = -1L
        const val DECODE_THREADS = 2
        const val DECODE_STEP = 128
        const val BEHIND = 0.75
        const val AHEAD = 1.5
        const val SCROLL_MILLIS = 260
        const val LINE_MILLIS = 140
        const val SETTLE_MILLIS = 220L
        const val SETTLE_REPORT_MILLIS = 120L
        const val OVERFLOW_EPSILON = 0.5f
        const val FLING_MIN = 200f
        const val FLING_STOP = 24f
        const val FLING_TAU_MILLIS = 325f
        const val MILLIS_PER_SECOND = 1000f
        const val NANOS_PER_MILLI = 1_000_000L
        const val FIRST_FRAME_NANOS = 8_000_000L
        const val MAX_FRAME_NANOS = 100_000_000L
        const val PULL_LIMIT_PX = 240f
        const val PULL_ELASTIC = 0.4f
        const val PULL_RETURN_MILLIS = 70f
        const val WHEEL_RELEASE_MILLIS = 260L
    }
}
