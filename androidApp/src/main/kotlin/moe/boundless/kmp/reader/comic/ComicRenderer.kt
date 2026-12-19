package moe.boundless.kmp.reader.comic

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.RectF
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import coil3.network.okhttp.asNetworkClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ImageBackground
import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.core.model.reader.ReaderBudgets
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.SpreadCell
import moe.boundless.core.model.reader.SpreadPlanner
import moe.boundless.core.model.reader.StripGeometry
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.core.model.reader.curl.CurlEdgePull
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.comic.flow.StitchedStrip
import moe.boundless.feature.reader.comic.input.PagedPan
import moe.boundless.kmp.reader.ScrollDirection
import moe.boundless.kmp.reader.curl.CurlHost
import moe.boundless.kmp.reader.curl.CurlPaper
import moe.boundless.kmp.reader.curl.PageCurl
import moe.boundless.kmp.reader.curl.pageCurlOrNull
import okhttp3.OkHttpClient
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The comic body made of views (ADR 0016). It owns the list, the zoom layer over it, the dimmer and the flash, and turns what the
 * holder says (the book, the settings, a command, the auto scroll) into scrolling, and what the views measure (the viewport, a
 * decoded page, a tap, a pull) into the events the holder decides on. The renderer scrolls and the holder decides.
 *
 * It runs on the main thread. Decoding is the loader's, off the main thread; nothing here waits for it.
 */
@SuppressLint("NewApi") // The page curl is reached only through `curl`, which is null below Android 13.
@OptIn(ExperimentalCoroutinesApi::class)
internal class ComicRenderer(
    private val context: Context,
    private val deps: ComicDeps,
    private val overlay: ComicOverlayState,
    private val send: (ReaderEvent) -> Unit,
) : RowMetrics,
    ZoomCallbacks,
    CurlHost {
    private data class ModeKey(
        val strip: Boolean,
        val vertical: Boolean,
        val reverse: Boolean,
    )

    internal val density: Float = context.resources.displayMetrics.density
    internal val scope = CoroutineScope(SupervisorJob() + deps.dispatchers.main)
    internal val budgets = ReaderBudgets.of(deps.device.tier)
    private val list = ComicRecyclerView(context)
    internal val zoom = ZoomLayout(context, list)
    private val dimmer = DimmerView(context)
    private val flash = FlashView(context)
    private val choreographer = Choreographer.getInstance()

    /** The view the composable hosts. */
    val root: FrameLayout =
        FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(zoom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(dimmer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(flash, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

    // The page curl needs the AGSL shaders of Android 13; before that a turn is the plain slide.
    private val curl: PageCurl? =
        pageCurlOrNull(this, ViewConfiguration.get(context).scaledTouchSlop * CURL_SLOP_SHARE)

    private val tilePool =
        TilePool(budgets.maxDirectPageBytes * TILE_POOL_PAGES, scope, deps.dispatchers.io.limitedParallelism(TILE_THREADS))
    internal val analyzer = PageAnalyzer(scope, deps.dispatchers.default)
    private val loader =
        PageLoader(
            context = context,
            imageLoader = deps.imageLoader,
            resolver = { deps.resolver.value },
            gateway = { deps.gateway.value },
            client = lazy { OkHttpClient.Builder().build().asNetworkClient() },
            dispatchers = deps.dispatchers,
            budgets = budgets,
            maxTextureSide = { deps.device.maxTextureSide },
            tilePool = tilePool,
        )
    internal val translator = PageTranslator(scope, deps.translation, send)
    internal val upscaler = PageUpscaler(scope, deps.upscaler)
    private val binder = PageBinder(this, loader, context)
    private val adapter = ComicAdapter(context, binder)
    private val snap = PagerSnapHelper()
    private val pull = PullTracker(this, overlay, send)
    private val reporter =
        ViewportReporter(
            nowMillis = SystemClock::uptimeMillis,
            postDelayed = { delay, action -> list.postDelayed(action, delay) },
            send = send,
        )
    internal val spinner = SpinnerTicker(list)
    private val activityThrottle = ActivityThrottle(SystemClock::uptimeMillis)

    private var current =
        ComicInput(ComicBook(emptyList(), null), ComicReaderSettings(), null, ReaderAutoScroll(), true, Color.BLACK, Color.WHITE)
    private var updated = false
    private var modeKey: ModeKey? = null
    private var layoutManager: ComicLayoutManager? = null
    private var rows: List<StripRow> = emptyList()
    private var cells: List<PagedCell> = emptyList()
    private var geometry: StripGeometry? = null
    private var geometryRows: List<ComicRow>? = null
    private val learned = HashMap<String, PageDims>()
    private val shownPages = HashSet<String>()
    private val extraHeights = HashMap<String, Int>()
    private var geometryScheduled = false
    private var reportScheduled = false
    private var deferredReports = 0
    private var firstChapterId: String? = null
    private var handledLanding = NONE
    private var handledCommand = NONE
    private var rowsPending = false
    private var pendingLanding: ReaderLanding? = null
    private var pendingRestore: Pair<String, Int>? = null
    private var touching = false
    private var lastCell = -1
    private var sampledCurrent: Int? = null
    private var filterMatrix: FloatArray? = null
    private var backdropAnimator: ValueAnimator? = null
    private var autoRunning = false
    private var lastFrameNanos = 0L
    private val pacer = AutoScrollPacer()
    private val scratch = RectF()

    /** The settings now in force. */
    internal val settings get() = current.settings

    /** Which pages Live Translation shows translated. */
    internal val translationUi get() = current.translation

    /** Whether the long strip is on, against a paged layout. */
    internal var strip: Boolean = true
        private set
    private var vertical = false
    internal var reverse = false
        private set

    /** Whether the list scrolls up and down: a strip, or the vertical pager. */
    internal val verticalList: Boolean get() = strip || vertical

    internal val viewportWidth: Int get() = zoom.width
    internal val viewportHeight: Int get() = zoom.height
    internal var sideInsetPx = 0
        private set
    internal var autoInsetPx = 0
        private set
    internal var gapPx = 0
        private set
    internal var cellInsetX = 0
        private set
    internal var cellInsetY = 0
        private set
    private var columnWidthPx = 1

    /** The colour behind the pages and the ink drawn on it. */
    internal var pageColors: ImageBackground.PageColors = ImageBackground.PageColors(Color.BLACK, Color.WHITE)
        private set

    /** The colour filter every page is drawn with, or null. */
    internal var colorFilter: ColorFilter? = null
        private set

    internal val isLargeWindow: Boolean get() = deps.device.isLargeWindow

    private val direction = ScrollDirection(context) { up -> send(ReaderEvent.ScrollReveal(up)) }

    init {
        list.adapter = adapter
        list.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) {
                    refreshTiles()
                    scheduleReport()
                    if (!strip) cellMayHaveChanged()
                    // A reader's scroll or fling keeps the controls up; the auto scroll and a jump leave the list at rest, so they do not.
                    if (recyclerView.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
                        activity()
                        if (strip && settings.showControlsOnScrollUp) direction.scrolled(dy)
                    }
                }

                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        if (!strip) cellMayHaveChanged()
                        measureViewport(settled = true)
                    }
                }
            },
        )
        zoom.callbacks = this
        zoom.curlTouch = curl
        curl?.install(root.indexOfChild(dimmer))
        scope.launch { FoldWatcher.verticalFold(context).collect { verticalFold = it } }
        zoom.currentPage = { if (strip) null else cellViewAt(currentCell())?.zoomTarget }
        zoom.pagedOverflow = { currentPagedOverflow() }
        zoom.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) sizeChanged()
        }
        root.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = syncAutoScroll()

                override fun onViewDetachedFromWindow(v: View) {
                    syncAutoScroll()
                    spinner.stop()
                }
            },
        )
    }

    // Input from the composable

    /** Takes what the holder says now. Called on every composition that changed it. */
    fun update(next: ComicInput) {
        val before = current
        val first = !updated
        updated = true
        current = next
        val settingsChanged = first || before.settings != next.settings
        val bookChanged = first || (before.book !== next.book && before.book != next.book)
        if (settingsChanged) applySettings(first)
        applyCutout(next.cutout)
        if (bookChanged) bookReplaced(before.book, next.book)
        if (bookChanged || settingsChanged || rowsStale) rebuildRows()
        if (before.translation != next.translation) binder.translationChanged()
        if (!first && before.settings.upscaleWebtoonPages != next.settings.upscaleWebtoonPages) binder.upscalingChanged()
        // Made again over a reader that stayed open, with no landing of the holder's own: back where the reader was, not the top.
        if (first && next.book.landing == null) next.resume?.let { pendingLanding = it }
        next.book.landing?.let { if (it.id != handledLanding) pendingLanding = it }
        applyPendingLanding()
        applyBackground(animate = !first && !settingsChanged)
        handleCommand(next.command)
        syncAutoScroll()
    }

    private var rowsStale = false

    private var cutout = CutoutInsets.None

    // The pages stay clear of a cutout they may not draw into. Only the zoom layer moves, so the root's background fills the room in
    // the page's own colour and the dimmer still covers it.
    private fun applyCutout(next: CutoutInsets) {
        if (next == cutout) return
        cutout = next
        val params = zoom.layoutParams as FrameLayout.LayoutParams
        params.setMargins(next.left, next.top, next.right, next.bottom)
        zoom.layoutParams = params
    }

    private fun applySettings(first: Boolean) {
        val s = settings
        configureMode()
        zoom.minScale = ZoomLimits.minScale(s.disableZoomOut)
        zoom.pinchEnabled = if (strip) s.longStripPinchZoom else true
        zoom.doubleTapEnabled = s.doubleTapToZoom && (!strip || s.longStripPinchZoom)
        zoom.animationMillis = ZoomMath.animationMillis(s.doubleTapAnimationSpeed, animationsOn(), s.einkActive(deps.device.supportsEink))
        list.overScrollMode = if (ShortContent.overscrolls(s)) View.OVER_SCROLL_ALWAYS else View.OVER_SCROLL_IF_CONTENT_SCROLLS
        list.smoothWheel = strip && s.smoothWheelScroll
        list.setItemViewCacheSize(RecyclerTuning.viewCacheSize(deps.device.tier, strip))
        dimmer.show(OverlayPlan.dimmer(s))
        val matrix = PageColorMatrix.of(s)
        if (!matrix.contentEqualsNullable(filterMatrix)) {
            filterMatrix = matrix
            colorFilter = matrix?.let { ColorMatrixColorFilter(it) }
        }
        overlay.pullVertical = strip
        overlay.pullReverse = reverse
        pull.configure()
        updateCurlMode()
        recomputeInsets()
        if (!first) {
            geometryChanged()
            restyleRows()
        }
    }

    private fun configureMode() {
        val mode = settings.readingMode
        val key = ModeKey(mode.isLongStrip, mode == ComicReadingMode.PagedVertical, mode == ComicReadingMode.PagedRtl)
        if (key == modeKey) return
        val firstTime = modeKey == null
        modeKey = key
        strip = key.strip
        vertical = key.vertical
        reverse = key.reverse
        // A switch of layout keeps the place: the chapter and page that were in view become the landing of the new layout.
        if (!firstTime && pendingLanding == null) reporter.lastSent?.let { pendingRestore = it.chapterId to it.page }
        snap.attachToRecyclerView(null)
        zoom.mode = if (strip) ZoomMode.Strip else ZoomMode.Paged
        val orientation = if (strip || vertical) RecyclerView.VERTICAL else RecyclerView.HORIZONTAL
        val manager =
            ComicLayoutManager(
                context = context,
                orientation = orientation,
                reverse = reverse,
                metrics = this,
                extraSpace = {
                    when {
                        strip -> (RecyclerTuning.STRIP_LOOKAHEAD_DP * density).toInt()
                        vertical -> viewportHeight
                        else -> viewportWidth
                    }
                },
                onLaidOut = ::laidOut,
            )
        layoutManager = manager
        list.layoutManager = manager
        list.edgeEffectFactory = PullEdgeEffectFactory(pull)
        if (!strip) snap.attachToRecyclerView(list)
        lastCell = -1
        rowsStale = true
        geometry = null
        overlay.zoom = ZoomLimits.buttons(1.0, settings.disableZoomOut)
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
            lastCell = -1
            if (new.landing == null && old.chapters.isNotEmpty()) scrollToTopAfterCommit = true
        }
        pull.bookChanged(new)
    }

    private var scrollToTopAfterCommit = false

    // Rows
    private fun rebuildRows() {
        rowsStale = false
        val book = current.book
        val items: List<ComicRow> =
            if (strip) {
                StripRows.of(book, settings)
            } else {
                val chapter = PagedCells.chapterOf(book, reporter.lastSent?.chapterId)
                PagedCells.of(chapter, planCells(chapter))
            }
        rowsPending = true
        adapter.submitList(items) {
            rowsPending = false
            committed()
        }
    }

    private fun committed() {
        val items = adapter.currentList
        if (strip) {
            rows = items.filterIsInstance<StripRow>()
            cells = emptyList()
            rebuildGeometry()
        } else {
            cells = items.filterIsInstance<PagedCell>()
            rows = emptyList()
            geometry = null
        }
        if (scrollToTopAfterCommit) {
            scrollToTopAfterCommit = false
            layoutManager?.scrollToPositionWithOffset(0, 0)
        }
        applyPendingLanding()
        scheduleReport()
    }

    private fun applyPendingLanding() {
        val manager = layoutManager ?: return
        if (viewportWidth <= 0 || viewportHeight <= 0) return
        if (adapter.itemCount == 0 || rowsPending) return
        val landing = pendingLanding
        val restore = pendingRestore
        when {
            landing != null -> {
                pendingLanding = null
                pendingRestore = null
                handledLanding = landing.id
                land(manager, landing)
                list.post { send(ReaderEvent.LandingHandled(landing.id)) }
            }

            restore != null -> {
                pendingRestore = null
                showPage(restore.first, restore.second)
            }
        }
    }

    // A page shows that page (the top of it in a strip), a share scrolls the strip to it, and neither is the top of the chapter.
    private fun land(
        manager: LinearLayoutManager,
        landing: ReaderLanding,
    ) {
        if (!strip) {
            manager.scrollToPositionWithOffset(PagedCells.cellOfPage(cells, landing.page ?: 0), 0)
            return
        }
        val page = landing.page
        val fraction = landing.fraction
        when {
            page != null -> showPage(landing.chapterId, page)
            fraction != null -> scrollToFraction(landing.chapterId, fraction)
            else -> showPage(landing.chapterId, 0)
        }
    }

    // Spreads and split pages

    /** Whether the layout shows two pages at a time in this window, which turns on with the setting and the window. */
    private fun pairing(): Boolean {
        val s = settings
        return SpreadPlanner.pairs(
            readingMode = s.readingMode,
            spread = s.dualPageSpreadFor(deps.device.isLargeWindow),
            spreadIsDefault = s.dualPageSpreadIsDefault,
            widthDp = viewportWidth / density.toDouble(),
            heightDp = viewportHeight / density.toDouble(),
            verticalFold = verticalFold,
            foldableEnabled = s.dualPageOnFoldable,
        )
    }

    /** True while a vertical fold or hinge splits the window, from the foldable's own report. */
    internal var verticalFold: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!strip) replanSoon()
        }

    /** The cells of [chapter]: a page each, or pairs and halves when the settings and the window ask. Pages whose size is not known yet are not wide. */
    private fun planCells(chapter: ComicChapter?): List<SpreadCell> {
        chapter ?: return emptyList()
        val s = settings
        val pairs = pairing()
        return SpreadPlanner.cells(
            pageCount = chapter.pages.size,
            pairing = pairs,
            separateFirstPage = s.separateFirstPage,
            splitWide = !pairs && s.splitDoublePages,
            rtl = reverse,
            isWide = { page -> dimsOf(chapter.chapterId, page)?.let(::isWide) == true },
        )
    }

    private var replanScheduled = false

    // The cells are asked for again a frame later, once, and only change when the plan did, keeping the page that is in view.
    private fun replanSoon() {
        if (strip || replanScheduled) return
        replanScheduled = true
        list.post {
            replanScheduled = false
            if (strip || cells.isEmpty() || viewportWidth <= 0) return@post
            val chapter = PagedCells.chapterOf(current.book, reporter.lastSent?.chapterId)
            val wanted = planCells(chapter)
            if (wanted == cells.map { SpreadCell(it.pages, it.half) }) return@post
            val page = cells.getOrNull(currentCell().coerceIn(0, cells.lastIndex))?.firstPage ?: 0
            if (pendingRestore == null && chapter != null) pendingRestore = chapter.chapterId to page
            rowsStale = true
            rebuildRows()
        }
    }

    // Geometry
    private fun recomputeInsets() {
        val widthDp = viewportWidth / density.toDouble()
        val heightDp = viewportHeight / density.toDouble()
        val auto = StripLayout.autoInsetDp(widthDp, heightDp, deps.device.isLargeWindow)
        val side = StripLayout.sideInsetDp(settings.longStripSidePadding, auto)
        autoInsetPx = (auto * density).roundToInt()
        sideInsetPx = (side * density).roundToInt()
        gapPx = StripLayout.gapPx(settings, density)
        columnWidthPx = StripLayout.columnWidthPx(viewportWidth, sideInsetPx)
        val spacing = (settings.pageSpacing / 2 * density).roundToInt()
        cellInsetX = if (vertical) 0 else spacing
        cellInsetY = if (vertical) spacing else 0
    }

    private fun sizeChanged() {
        curl?.cancel()
        recomputeInsets()
        if (!strip) replanSoon()
        // The geometry is rebuilt now, not on the next frame, because a landing by share reads it straight away.
        rebuildGeometry()
        list.requestLayout()
        restyleRows()
        applyPendingLanding()
        scheduleReport()
    }

    // Every row that is bound takes the look again; the pictures stay. A change cannot be notified while the list is laying out or
    // scrolling, and this is asked for from both, so it waits for the next frame, once.
    private fun restyleRows() {
        if (restyleScheduled) return
        restyleScheduled = true
        list.postOnAnimation {
            restyleScheduled = false
            if (adapter.itemCount > 0) adapter.notifyItemRangeChanged(0, adapter.itemCount, ComicAdapter.PAYLOAD_STYLE)
        }
    }

    private var restyleScheduled = false

    private fun geometryChanged() {
        if (geometryScheduled) return
        geometryScheduled = true
        list.postOnAnimation {
            geometryScheduled = false
            rebuildGeometry()
            list.requestLayout()
        }
    }

    private fun rebuildGeometry() {
        if (!strip || rows.isEmpty() || viewportWidth <= 0) {
            geometry = null
            return
        }
        val fit = StripLayout.fit(settings)
        val portrait = viewportWidth < viewportHeight
        geometry =
            StripLayout.geometry(
                rows = rows,
                columnWidthPx = columnWidthPx,
                gapPx = gapPx,
                aspectOf = { row ->
                    val dims = learned[row.key]
                    val rotated = WidePages.treatment(settings, true, row.page, dims?.aspect, portrait) == WideTreatment.Rotate
                    StripLayout.effectiveAspect(fit, dims, columnWidthPx, rotated)
                },
                heightOf = { row -> extraHeights[row.key] ?: estimate(row) },
            )
        geometryRows = adapter.currentList
    }

    private fun estimate(row: StripRow): Int =
        (
            (if (row is StripRow.Divider) StripLayout.DIVIDER_ESTIMATE_DP else StripLayout.END_ESTIMATE_DP) *
                density
        ).roundToInt()

    override fun width(position: Int): Int = viewportWidth

    override fun height(position: Int): Int {
        if (!strip) return viewportHeight
        val items = adapter.currentList
        val g = geometry
        val row = items.getOrNull(position)
        if (row !is StripRow.Page) return -1
        if (g == null || geometryRows !== items) return (columnWidthPx / StripGeometry.DEFAULT_FALLBACK_ASPECT).roundToInt()
        return StripLayout.slot(g, position)
    }

    override fun measured(
        position: Int,
        heightPx: Int,
    ) {
        val row = adapter.currentList.getOrNull(position) as? StripRow ?: return
        // The geometry adds the gap after every row, and these rows carry it as padding, so it is taken off the measured height here.
        val height = (heightPx - gapPx).coerceAtLeast(1)
        if (extraHeights[row.key] == height) return
        extraHeights[row.key] = height
        geometryChanged()
    }

    /** Teaches the strip the size of a page, so its row takes its real height. */
    internal fun learn(
        chapterId: String,
        page: Int,
        dims: PageDims,
    ) {
        val key = StripRow.pageKey(chapterId, page)
        val before = learned[key]
        if (before == dims) return
        learned[key] = dims
        if (strip) {
            geometryChanged()
        } else if (isWide(dims) != (before?.let(::isWide) == true)) {
            // A wide page turned up where the cells did not know it: a spread stands alone, a split page becomes two cells.
            replanSoon()
        }
    }

    private fun isWide(dims: PageDims): Boolean = dims.aspect > ZoomTransform.WIDE_PAGE_ASPECT

    internal fun dimsOf(
        chapterId: String,
        page: Int,
    ): PageDims? = learned[StripRow.pageKey(chapterId, page)]

    /** A page picture is on screen for the first time: the holder hears its aspect once, and the last page decoding is reported. */
    internal fun decoded(
        chapterId: String,
        page: Int,
        aspect: Double,
    ) {
        if (!shownPages.add(StripRow.pageKey(chapterId, page))) return
        send(ReaderEvent.PageDecoded(chapterId, page, aspect))
        scheduleReport()
    }

    internal fun decodeWidthPx(): Int =
        when {
            settings.scaleType == ScaleType.OriginalSize -> ORIGINAL_SIZE_TARGET
            strip -> max(1, columnWidthPx)
            else -> max(1, viewportWidth.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels) * PAGED_HEADROOM
        }

    // The part of the list on screen in the page's own pixels, for the tiles.
    internal fun visibleBoundsFor(view: PageView): RectF? {
        val row = view.parent as? View ?: return null
        zoom.visibleListRect(scratch)
        scratch.offset(-(row.left + view.left).toFloat(), -(row.top + view.top).toFloat())
        return scratch
    }

    private fun refreshTiles() {
        for (i in 0 until list.childCount) {
            val page = pageViewOf(list.getChildAt(i)) ?: continue
            if (page.isTiled) page.refreshTiles()
        }
    }

    // Viewport reports
    private fun laidOut() {
        deferredReports = 0
        scheduleReport()
        refreshTiles()
        if (!strip) cellMayHaveChanged()
        if (spinner.wanted()) spinner.start()
    }

    private fun scheduleReport() {
        if (reportScheduled) return
        reportScheduled = true
        list.postOnAnimation {
            reportScheduled = false
            measureViewport(settled = list.scrollState == RecyclerView.SCROLL_STATE_IDLE)
        }
    }

    private fun measureViewport(settled: Boolean) {
        val manager = layoutManager ?: return
        if (adapter.itemCount == 0 || viewportHeight <= 0 || curl?.holdsReports == true) return
        // A layout is on its way (a landing, a new height): what the views hold now is about to change, so the report waits for it. A
        // request that no pass answers holds it back for a few frames only.
        if (list.isLayoutRequested && deferredReports < RecyclerTuning.MAX_REPORT_DEFERRALS) {
            deferredReports++
            scheduleReport()
            return
        }
        deferredReports = 0
        val report = if (strip) stripReport(manager) else pagedReport(manager)
        report?.let { reporter.offer(it, settled) }
    }

    private fun stripReport(manager: LinearLayoutManager): ReaderEvent.ComicViewport? {
        val g = geometry ?: return null
        if (geometryRows !== adapter.currentList || rows.isEmpty()) return null
        val first = manager.findFirstVisibleItemPosition()
        if (first < 0) return null
        val top = manager.findViewByPosition(first)?.top ?: return null
        val offset = ViewportMath.stripOffsetPx(g, first, top)
        // What shows of the list is the viewport over the zoom, so a zoomed in strip reaches its end sooner and a zoomed out one later.
        val shown = viewportHeight / zoom.scale
        val extent = ViewportMath.stripExtentPx(g, shown.roundToInt())
        val starts = StripRows.chapterStarts(rows)
        if (starts.isEmpty()) return null
        val tops = starts.map { g.offsetForPage(it) }
        val inView = StripChapters.inView(tops, offset)
        val chapterId = rows[starts[inView]].chapterId
        val centreRow = g.pageForOffset(offset + shown / 2.0)
        val row = if (rows.getOrNull(centreRow)?.chapterId == chapterId) centreRow else g.pageForOffset(offset)
        // A stitched strip measures the chapter in view on its own, so the dock starts each chapter at 0 percent.
        val range = StitchedStrip.chapterRange(tops, inView, g.totalExtent, shown.roundToInt().toDouble())
        return ViewportMath.strip(chapterId, StripRows.pageAt(rows, row), extent, offset, density, lastPageDecoded(chapterId), range)
    }

    private fun pagedReport(manager: LinearLayoutManager): ReaderEvent.ComicViewport? {
        if (cells.isEmpty()) return null
        val cell = currentCell().coerceIn(0, cells.lastIndex)
        val item = cells[cell]
        return ViewportMath.paged(item.chapterId, item.firstPage, cell, cells.size, lastPageDecoded(item.chapterId), item.pages.size)
    }

    private fun lastPageDecoded(chapterId: String): Boolean {
        val count =
            current.book.chapters
                .firstOrNull { it.chapterId == chapterId }
                ?.pages
                ?.size ?: return false
        return count == 0 || StripRow.pageKey(chapterId, count - 1) in shownPages
    }

    // The pager's cell
    internal fun currentCell(): Int {
        val manager = layoutManager ?: return 0
        val view = snap.findSnapView(manager)
        return if (view != null) manager.getPosition(view) else manager.findFirstVisibleItemPosition().coerceAtLeast(0)
    }

    private fun cellViewAt(position: Int): PagedCellView? = layoutManager?.findViewByPosition(position) as? PagedCellView

    private fun pageViewAt(position: Int): PageView? = cellViewAt(position)?.page

    private fun cellMayHaveChanged() {
        val cell = currentCell()
        if (cell == lastCell) return
        val previous = lastCell
        lastCell = cell
        if (previous >= 0) {
            cellViewAt(previous)?.let { old ->
                binder.leave(old.page)
                binder.leave(old.second)
                old.resetZoom()
            }
        }
        val view = cellViewAt(cell)
        val page = view?.page
        // A spread shows its pages whole, so the wide page rules do not apply to it.
        if (view?.spread != true) binder.applyAutoZoom(page)
        zoomChanged(view?.zoomTarget?.zoom?.scale ?: 1.0)
        sampledCurrent = page?.let { binder.pageOf(it) }?.let { analyzer.samples.get("${it.first}:${it.second}") }
        applyBackground(animate = true)
    }

    internal fun pageShownInPaged(view: PageView) {
        val cell = cellViewAt(currentCell())
        if (cell != null && (view === cell.page || view === cell.second)) {
            if (!cell.spread) binder.applyAutoZoom(view)
            zoomChanged(cell.zoomTarget.zoom.scale)
        }
        scheduleReport()
    }

    internal fun sampleReady(
        chapterId: String,
        page: Int,
    ) {
        if (strip) return
        val view = binder.viewOf(chapterId, page)
        if (view != null && view === pageViewAt(currentCell())) {
            sampledCurrent = analyzer.samples.get("$chapterId:$page")
            applyBackground(animate = true)
        }
    }

    private fun currentPagedOverflow(): Double {
        val cell = cellViewAt(currentCell()) ?: return 0.0
        if (cell.spread) return 0.0
        val page = cell.page
        return PageFrames.overflow(page.presentation.panHeight, page.height.toDouble())
    }

    // Background and overlays
    private fun applyBackground(animate: Boolean) {
        val colors = PageBackdrop.root(settings, strip, sampledCurrent, current.themeBackground, current.themeForeground)
        val changed = colors != pageColors
        val from = pageColors.background
        pageColors = colors
        backdropAnimator?.cancel()
        val dynamic = settings.imageBackground.isDynamic && !strip
        if (animate && dynamic && animationsOn() && from != colors.background) {
            backdropAnimator =
                ValueAnimator.ofObject(ArgbEvaluator(), from, colors.background).apply {
                    duration = BACKDROP_MILLIS
                    addUpdateListener { root.setBackgroundColor(it.animatedValue as Int) }
                    start()
                }
        } else {
            root.setBackgroundColor(colors.background)
        }
        if (changed) restyleRows()
    }

    // Commands
    private fun handleCommand(request: ReaderCommandRequest?) {
        request ?: return
        if (request.id == handledCommand) return
        handledCommand = request.id
        CommandMapper.map(request.command, strip)?.let(::perform)
        list.post { send(ReaderEvent.CommandHandled(request.id)) }
    }

    private fun perform(action: ComicAction) {
        when (action) {
            is ComicAction.Turn -> turn(action)
            is ComicAction.ScrollViewport -> smoothBy(ScrollTargets.viewportPx(action.forward, action.share, viewportHeight))
            is ComicAction.ScrollLine -> list.scrollBy(0, ScrollTargets.linePx(action.forward, density))
            is ComicAction.ShowPage -> showPage(action.chapterId, action.page)
            is ComicAction.ToFraction -> scrollToFraction(action.chapterId, action.fraction)
            is ComicAction.Zoom -> zoom.zoomStep(action.zoomIn)
            ComicAction.ResetZoom -> zoom.resetZoom()
            ComicAction.Flash -> flash.flash(OverlayPlan.flash(settings))
        }
    }

    private fun turn(action: ComicAction.Turn) {
        val zoomedIn = ZoomLimits.isZoomedIn(zoom.scale)
        if (CommandMapper.dropsAutoTurn(action, zoomedIn, touching)) return
        val cell = currentCell()
        val page = pageViewAt(cell)?.takeUnless { cellViewAt(cell)?.spread == true }
        // A page taller than its cell is read down in steps before the next page turns in.
        if (page != null && !zoomedIn && page.height > 0) {
            val overflow = PageFrames.overflow(page.presentation.panHeight, page.height.toDouble())
            val next = PagedPan.nextOffset(overflow, -page.zoom.translateY, page.height.toDouble(), action.forward)
            if (next != null) {
                zoom.animatePagedTo(page, ZoomTransform(1.0, 0.0, -next))
                return
            }
        }
        val target = cell + if (action.forward) 1 else -1
        if (target !in cells.indices) return
        if (curl?.turn(action.forward) == true) return
        if (settings.animatePageTransitions &&
            animationsOn()
        ) {
            list.smoothScrollToPosition(target)
        } else {
            layoutManager?.scrollToPositionWithOffset(target, 0)
        }
    }

    private fun smoothBy(pixels: Int) {
        val scaled = (pixels / zoom.scale).roundToInt()
        if (animationsOn()) list.smoothScrollBy(0, scaled, DecelerateInterpolator(), SCROLL_MILLIS) else list.scrollBy(0, scaled)
    }

    private fun showPage(
        chapterId: String,
        page: Int,
    ) {
        val manager = layoutManager ?: return
        if (strip) {
            val row = StripRows.indexOfPage(rows, chapterId, page)
            if (row >= 0) manager.scrollToPositionWithOffset(row, 0)
        } else if (cells.isNotEmpty()) {
            manager.scrollToPositionWithOffset(PagedCells.cellOfPage(cells, page), 0)
        }
    }

    private fun scrollToFraction(
        chapterId: String,
        fraction: Double,
    ) {
        val manager = layoutManager ?: return
        if (!strip) {
            if (cells.isNotEmpty()) manager.scrollToPositionWithOffset(PagedProgress.cellOf(fraction, cells.size), 0)
            return
        }
        val g = geometry ?: return
        val starts = StripRows.chapterStarts(rows)
        val index = starts.indexOfFirst { rows[it].chapterId == chapterId }
        if (index < 0) return
        val shown = (viewportHeight / zoom.scale).roundToInt()
        // The inverse of the report: a chapter of a stitched strip is scrolled over its own range, a lone chapter over the strip.
        val range = StitchedStrip.chapterRange(starts.map { g.offsetForPage(it) }, index, g.totalExtent, shown.toDouble())
        val offset =
            if (range == null) {
                ScrollTargets.fractionOffsetPx(fraction, ViewportMath.stripExtentPx(g, shown))
            } else {
                range.start + ScrollTargets.fractionOffsetPx(fraction, range.extent)
            }
        val place = ScrollTargets.placeAt(g, offset)
        manager.scrollToPositionWithOffset(place.row, -place.intoRow)
    }

    // Auto scroll
    private val autoCallback = Choreographer.FrameCallback { nanos -> autoTick(nanos) }

    private fun syncAutoScroll() {
        val s = settings
        val want =
            strip && root.isAttachedToWindow &&
                AutoScrollPacer.runs(current.autoScroll.playing, touching, current.chromeVisible, s.autoScrollPauseWithChrome)
        if (want && !autoRunning) {
            autoRunning = true
            lastFrameNanos = 0L
            pacer.reset()
            choreographer.postFrameCallback(autoCallback)
        } else if (!want && autoRunning) {
            autoRunning = false
            choreographer.removeFrameCallback(autoCallback)
        }
    }

    private fun autoTick(nanos: Long) {
        if (!autoRunning) return
        if (lastFrameNanos != 0L) {
            val pixels = pacer.step(nanos - lastFrameNanos, current.autoScroll.pointsPerSecond, density)
            if (pixels != 0) list.scrollBy(0, pixels)
        }
        lastFrameNanos = nanos
        choreographer.postFrameCallback(autoCallback)
    }

    // ZoomCallbacks
    override fun zoomChanged(scale: Double) {
        val buttons = ZoomLimits.buttons(scale, settings.disableZoomOut)
        if (overlay.zoom != buttons) overlay.zoom = buttons
        refreshTiles()
    }

    override fun moved() {
        activity()
    }

    private fun activity() {
        if (activityThrottle.due()) send(ReaderEvent.ChromeActivity)
    }

    override fun touching(touching: Boolean) {
        if (this.touching == touching) return
        this.touching = touching
        send(ReaderEvent.TouchingPages(touching))
        syncAutoScroll()
    }

    override fun tapped(
        x: Float,
        y: Float,
        longTap: Boolean,
        secondary: Boolean,
        touch: Boolean,
    ) {
        pull.touch = touch
        var chapterId: String? = null
        var page: Int? = null
        if (strip) {
            val hit = stripHit(x, y) ?: return
            if (hit.retry) return
            chapterId = hit.chapterId
            page = hit.page
        } else {
            val cell = currentCell().coerceIn(0, max(0, cells.lastIndex))
            cells.getOrNull(cell)?.let {
                chapterId = it.chapterId
                page = it.firstPage
            }
            if (pageViewAt(cell)?.let { onRetry(it, x, y) } == true) return
        }
        send(TapEvents.tap(x, y, viewportWidth, viewportHeight, longTap, secondary, chapterId, page))
    }

    private class StripHit(
        val chapterId: String,
        val page: Int,
        val retry: Boolean,
    )

    // The page row under a point of the zoom layer, mapped back through the matrix. Nothing is hit on a divider or the end block.
    private fun stripHit(
        x: Float,
        y: Float,
    ): StripHit? {
        val t = zoom.stripTransform
        val s = t.scale.toFloat()
        val lx = (x - t.translateX.toFloat()) / s
        val ly = y / s
        val child = list.findChildViewUnder(lx, ly) as? PageRowView ?: return null
        val row = rows.getOrNull(list.getChildAdapterPosition(child)) as? StripRow.Page ?: return null
        return StripHit(row.chapterId, row.page, child.page.isOnRetry(lx - child.left - child.page.left, ly - child.top - child.page.top))
    }

    private fun onRetry(
        view: PageView,
        x: Float,
        y: Float,
    ): Boolean {
        val here = IntArray(2)
        val there = IntArray(2)
        zoom.getLocationInWindow(here)
        view.getLocationInWindow(there)
        return view.isOnRetry(x - (there[0] - here[0]), y - (there[1] - here[1]))
    }

    /** One step of the zoom buttons: the same as the `ZoomStep` command. */
    fun zoomStep(zoomIn: Boolean) {
        zoom.zoomStep(zoomIn)
    }

    // Chapter navigation from the end block
    internal fun nextChapter() {
        send(ReaderEvent.NextChapter)
    }

    // Misc
    private fun animationsOn(): Boolean = ValueAnimator.areAnimatorsEnabled() && !settings.einkActive(deps.device.supportsEink)

    // The page curl

    /** Hands the paging to the curl while it is wanted, and gives it back to the list when it is not. */
    private fun updateCurlMode() {
        if (curl == null) return
        if (!curlWanted) curl.cancel()
        (layoutManager as? ComicLayoutManager)?.pagingLocked = curlWanted
    }

    override val curlRoot: FrameLayout get() = root
    override val curlWanted: Boolean get() = curl != null && !strip && !vertical && settings.pageCurl && animationsOn()
    override val curlRtl: Boolean get() = reverse
    override val curlCount: Int get() = cells.size
    override val curlBackground: Int get() = pageColors.background
    override val curlPaper: FloatArray
        get() =
            when (settings.imageBackground) {
                ImageBackground.White -> CurlPaper.light
                ImageBackground.Dim -> CurlPaper.dark
                ImageBackground.Black -> CurlPaper.black
                else -> CurlPaper.derived(pageColors.background)
            }

    override fun curlCurrent(): Int = currentCell()

    override fun curlGo(index: Int) {
        layoutManager?.scrollToPositionWithOffset(index, 0)
    }

    override fun curlIsZoomed(): Boolean = ZoomLimits.isZoomedIn(zoom.scale)

    override fun curlCell(index: Int): View? = cellViewAt(index)

    override fun curlSpread(index: Int): Boolean = cells.getOrNull(index)?.isSpread == true

    override fun curlPage(index: Int): RectF? {
        val cell = cellViewAt(index) ?: return null
        // The second page is the leaf of a spread: the right one going left to right, the left one going right to left.
        val turning = if (cell.spread) cell.second else cell.page
        val bounds = turning.pictureBounds() ?: return null
        val inCell = IntArray(2)
        val cellAt = IntArray(2)
        turning.getLocationInWindow(inCell)
        cell.getLocationInWindow(cellAt)
        bounds.offset((inCell[0] - cellAt[0]).toFloat(), (inCell[1] - cellAt[1]).toFloat())
        return bounds
    }

    override fun curlIsReady(index: Int): Boolean {
        val cell = cellViewAt(index) ?: return false
        val views = listOfNotNull(cell.page, cell.second.takeIf { cell.spread })
        return views.isNotEmpty() &&
            views.all { view -> binder.pageOf(view)?.let { (chapter, page) -> StripRow.pageKey(chapter, page) in shownPages } == true }
    }

    override fun curlSettled() {
        cellMayHaveChanged()
        measureViewport(settled = true)
    }

    override fun curlEdgeDrag(pull: CurlEdgePull?) = this.pull.curlPulled(pull)

    override fun curlEdge(
        forward: Boolean,
        distanceDp: Double,
    ) {
        this.pull.curlPulled(null)
        send(ReaderEvent.PagedOverscroll(forward, distanceDp))
    }

    private fun pageViewOf(child: View): PageView? = (child as? PageRowView)?.page ?: (child as? PagedCellView)?.page

    /** Memory is short: the tall pages kept decoded and the decoded tiles go; the pages on screen decode again as they are drawn. */
    fun trimMemory() {
        binder.trimTall()
        tilePool.clear()
    }

    /** Frees everything: the loads, the tiles, the animations. Called when the body leaves the composition. */

    fun release() {
        curl?.release()
        choreographer.removeFrameCallback(autoCallback)
        autoRunning = false
        backdropAnimator?.cancel()
        spinner.stop()
        analyzer.cancel()
        binder.release()
        translator.release()
        upscaler.release()
        list.adapter = null
        tilePool.clear()
        scope.cancel()
    }

    private fun FloatArray?.contentEqualsNullable(other: FloatArray?): Boolean =
        if (this == null ||
            other == null
        ) {
            this === other
        } else {
            this.contentEquals(other)
        }

    private companion object {
        const val NONE = -1L
        const val TILE_THREADS = 2

        // The decoded tiles of every tiled page share this many pages' worth of the direct page budget: room for the sharp tiles of the screen
        // at a zoom and for the page above and the page below, so a tile on screen is never let go for want of room and drawn blurry.
        const val TILE_POOL_PAGES = 6L
        const val PAGED_HEADROOM = 2
        const val ORIGINAL_SIZE_TARGET = Int.MAX_VALUE / 8
        const val BACKDROP_MILLIS = 220L
        const val SCROLL_MILLIS = 220

        /** The curl takes a drag at half the slop the list waits for, so it always sees the start of a drag first. */
        const val CURL_SLOP_SHARE = 0.5f
    }
}
