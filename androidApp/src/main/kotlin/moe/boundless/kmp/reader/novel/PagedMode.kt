package moe.boundless.kmp.reader.novel

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.curl.CurlEdgePull
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.model.reader.novel.ProseSlice
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.kmp.reader.comic.ActivityThrottle
import moe.boundless.kmp.reader.comic.PullEdgeEffectFactory
import moe.boundless.kmp.reader.comic.PullEnd
import moe.boundless.kmp.reader.curl.CurlHost
import moe.boundless.kmp.reader.curl.CurlPaper
import moe.boundless.kmp.reader.curl.PageCurl
import moe.boundless.kmp.reader.curl.pageCurlOrNull
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The paged novel (design 11): a pager of screens, each one page or a spread of two, every page a text view of the slices the shared
 * `ProsePagination.paginate` cut. Pagination runs off the main thread and is one pass from the first paragraph, so a first open
 * shows the loading state until it is done, and a reflow keeps the old page on screen until the new pagination is ready for it, then
 * lands on the page that holds the same place in the text (`reflowedPageIndex`). A screen is the unit the holder counts: `page` and
 * `pageCount` of the report are screens.
 */
@SuppressLint("NewApi") // The page curl is reached only through `curl`, which is null below Android 13.
internal class PagedMode(
    private val host: NovelRenderer,
) : NovelMode,
    CurlHost {
    private val context = host.context
    private val density = host.density
    private val list = NovelRecyclerView(context)
    private val manager =
        object : LinearLayoutManager(context, RecyclerView.HORIZONTAL, false) {
            // The page curl does the paging, so the list does not scroll sideways on its own.
            override fun canScrollHorizontally(): Boolean = !curlWanted && super.canScrollHorizontally()

            // The screens on both sides are laid out too, so the one a turn lifts is a view the curl can take a picture of.
            override fun calculateExtraLayoutSpace(
                state: RecyclerView.State,
                extraLayoutSpace: IntArray,
            ) {
                val room = if (curlWanted) width else 0
                extraLayoutSpace[0] = room
                extraLayoutSpace[1] = room
            }
        }
    private val curl: PageCurl? =
        pageCurlOrNull(this, ViewConfiguration.get(context).scaledTouchSlop * CURL_SLOP_SHARE)
    private val snap = PagerSnapHelper()
    private val adapter = ScreenAdapter()
    private val activity = ActivityThrottle(SystemClock::uptimeMillis)
    private val reporter =
        NovelViewportReporter(
            nowMillis = SystemClock::uptimeMillis,
            postDelayed = { delay, action -> list.postDelayed(action, delay) },
            send = { host.send(it) },
        )
    private val paginator = NovelPaginator(host.scope, host.deps.dispatchers.default, host.deps.tracer)
    private val pull =
        NovelPullTracker(
            view = list,
            ui = host.ui,
            density = density,
            vertical = false,
            navigation = { host.input.navigation },
            reversed = { rtl },
            onEnd = ::pullEnded,
        )
    private val measurers = LinkedHashMap<MeasurerKey, StaticLayoutMeasurer>()

    private data class MeasurerKey(
        val font: NovelFont,
        val textSizePx: Float,
        val lineSpacing: Float,
        val justify: Boolean,
    )

    private var display: PagedDisplay? = null
    private var requested: PageLayoutKey? = null
    private var currentScreen = 0
    private var rtl = false
    private var pendingLanding: ReaderLanding? = null
    private var pendingFraction: Double? = null
    private var handledLanding = NONE
    private var handledCommand = NONE
    private var reportScheduled = false
    private var touching = false
    private var selectable = false

    override val view: View get() = list

    init {
        list.layoutManager = manager
        list.adapter = adapter
        list.setItemViewCacheSize(VIEW_CACHE)
        list.edgeEffectFactory = PullEdgeEffectFactory(pull)
        snap.attachToRecyclerView(list)
        curl?.install(0)
        host.root.curlTouch = curl
        list.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) list.post { layoutChanged() }
        }
        list.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) {
                    followSnap()
                    scheduleReport()
                    if (recyclerView.scrollState != RecyclerView.SCROLL_STATE_IDLE && activity.due()) host.send(ReaderEvent.ChromeActivity)
                }

                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        followSnap()
                        measure(settled = true)
                    }
                }
            },
        )
    }

    override fun update(
        previous: NovelInput?,
        next: NovelInput,
    ) {
        val settings = next.settings
        rtl = settings.readingMode.isRtl
        if (manager.reverseLayout != rtl) manager.reverseLayout = rtl
        if (!curlWanted) curl?.cancel()
        list.overScrollMode =
            if (NovelOverlays.overscrollsShortContent(next.navigation)) View.OVER_SCROLL_ALWAYS else View.OVER_SCROLL_IF_CONTENT_SCROLLS
        pull.configure()
        val nowSelectable = host.selectable
        val selectableChanged = nowSelectable != selectable
        selectable = nowSelectable
        (next.text.landing ?: host.takeResume())?.let { if (it.id != handledLanding && it.id != pendingLanding?.id) pendingLanding = it }
        refresh(force = selectableChanged)
        applyLanding()
        handleCommand(next)
        followReading(previous, next)
    }

    // Turns to the page that holds the sentence Read Aloud has reached, unless the reader is dragging.
    private fun followReading(
        previous: NovelInput?,
        next: NovelInput,
    ) {
        val reading = next.reading ?: return
        if (reading == previous?.reading || list.scrollState == RecyclerView.SCROLL_STATE_DRAGGING) return
        val shown = display ?: return
        if (shown.key != requested || shown.screens <= 0) return
        val screen =
            (ProsePagination.pageOf(shown.pages, ProseAnchor(reading.paragraph, reading.start)) / shown.screen.perScreen).coerceIn(
                0,
                shown.screens - 1,
            )
        if (screen != currentScreen) showScreen(screen, smooth = true)
    }

    override fun layoutChanged() {
        curl?.cancel()
        refresh(force = false)
    }

    // Looks at the input and the size and starts a pagination when a key changed, or restyles the pages shown when only colours did.
    private fun refresh(force: Boolean) {
        val input = host.input
        val w = list.width
        val h = list.height
        if (w <= 0 || h <= 0) return
        val settings = input.settings
        val text = input.text
        val geometry =
            NovelMetrics.paged(
                widthDp = w / density.toDouble(),
                heightDp = h / density.toDouble(),
                settings = settings,
                largeWindow = host.deps.device.isLargeWindow,
                cutoutTopDp = host.cutoutTopPx / density.toDouble(),
            )
        val columnPx = floor(geometry.columnWidth * density).toInt().coerceAtLeast(1)
        val textHeightPx = (geometry.textHeight * density).toInt().coerceAtLeast(1)
        val gapPx = (settings.paragraphSpacing * density).roundToInt()
        val spec = host.spec()
        val key =
            PageLayoutKey(
                text.chapterId,
                text.paragraphs,
                settings.font,
                spec.textSizePx,
                spec.lineSpacing,
                spec.justify,
                columnPx,
                textHeightPx,
                gapPx,
                geometry.perScreen,
            )
        val screen = screenOf(geometry, columnPx, input)
        val ink = input.page.foreground
        val dark = input.page.isDark
        val shown = display
        if (shown != null && shown.key.chapterId != key.chapterId) {
            // Another chapter: its pages are not these, so the old ones go and the loading state shows until the new ones are ready.
            curl?.cancel()
            display = null
            adapter.notifyDataSetChanged()
            reporter.reset()
            currentScreen = 0
        }
        val current = display
        if (key == requested) {
            if (current != null && key == current.key) restyle(current, screen, ink, dark, force)
            return
        }
        requested = key
        if (current != null && key == current.key) {
            // Back to what is already shown: a pass in flight for something else is stale.
            paginator.cancel()
            restyle(current, screen, ink, dark, force)
            host.ui.loading = false
            return
        }
        host.ui.loading = display == null
        val typeface = host.typeface()
        val measurer = measurerFor(settings.font, spec, typeface)
        paginator.request(
            PaginationRequest(
                text.paragraphs,
                measurer,
                columnPx / density.toDouble(),
                textHeightPx / density.toDouble(),
                gapPx / density.toDouble(),
            ),
        ) { pages -> paginated(key, screen, ProseStyle(typeface, spec, ink, dark, columnPx, gapPx), pages) }
    }

    private fun screenOf(
        geometry: PageGeometry,
        columnPx: Int,
        input: NovelInput,
    ): ScreenPx {
        val settings = input.settings
        val look =
            if (geometry.spread && settings.spine != SpineStyle.Off) {
                SpineLook(
                    settings.spine,
                    settings.spineWidth,
                    settings.pageEdges,
                    BookSpineTone.of(input.page.background),
                    settings.readingMode.isRtl,
                    geometry.gutter,
                    geometry.side,
                )
            } else {
                null
            }
        return ScreenPx(
            perScreen = geometry.perScreen,
            columnWidthPx = columnPx,
            gutterPx = (geometry.gutter * density).roundToInt(),
            sidePx = (geometry.side * density).roundToInt(),
            insetTopPx = (geometry.insets.top * density).roundToInt(),
            rtl = settings.readingMode.isRtl,
            spine = look,
        )
    }

    // The text is the same and no line moved: only colours, the spine or the direction changed, so the pages are bound again.
    private fun restyle(
        shown: PagedDisplay,
        screen: ScreenPx,
        ink: Int,
        dark: Boolean,
        force: Boolean,
    ) {
        val recolored = shown.style.ink != ink || shown.style.darkPage != dark
        if (!recolored && screen == shown.screen && !force) return
        display = shown.with(style = if (recolored) shown.style.recolored(ink, dark) else shown.style, screen = screen)
        adapter.notifyDataSetChanged()
    }

    private fun measurerFor(
        font: NovelFont,
        spec: LayoutSpec,
        typeface: Typeface,
    ): StaticLayoutMeasurer {
        val key = MeasurerKey(font, spec.textSizePx, spec.lineSpacing, spec.justify)
        measurers.remove(key)?.let {
            measurers[key] = it
            return it
        }
        val made = StaticLayoutMeasurer(NovelLayouts.measuringPaint(typeface, spec), spec, density)
        measurers[key] = made
        while (measurers.size > MEASURERS) measurers.remove(measurers.keys.first())
        return made
    }

    // A pagination finished: the old pages are replaced and the screen that holds the same place is shown.
    private fun paginated(
        key: PageLayoutKey,
        screen: ScreenPx,
        style: ProseStyle,
        pages: List<List<ProseSlice>>,
    ) {
        if (key != requested) return
        val old = display
        val fresh = PagedDisplay(key, style, screen, pages, ProseDocument(key.paragraphs))
        val landing = pendingLanding?.takeIf { it.chapterId == key.chapterId }
        val fraction = pendingFraction
        val target =
            when {
                landing != null -> {
                    screenOfLanding(fresh, landing).also { consume(landing) }
                }

                fraction != null -> {
                    screenOfFraction(fresh, fraction).also { pendingFraction = null }
                }

                old != null && old.key.chapterId == key.chapterId -> {
                    ProsePagination.reflowedPageIndex(old.pages, old.firstColumn(currentScreen), pages) / screen.perScreen
                }

                else -> {
                    0
                }
            }.coerceIn(0, fresh.screens - 1)
        val newChapter = old == null || old.key.chapterId != key.chapterId
        curl?.cancel()
        display = fresh
        host.ui.loading = false
        currentScreen = target
        adapter.notifyDataSetChanged()
        manager.scrollToPositionWithOffset(target, 0)
        if (newChapter) reporter.reset()
        list.post { scheduleReport() }
    }

    private fun screenOfLanding(
        shown: PagedDisplay,
        landing: ReaderLanding,
    ): Int {
        landing.page?.let { return it.coerceIn(0, shown.screens - 1) }
        landing.fraction?.let { return screenOfFraction(shown, it) }
        return 0
    }

    private fun screenOfFraction(
        shown: PagedDisplay,
        fraction: Double,
    ): Int {
        val anchor = shown.document.anchorAt(if (fraction.isNaN()) 0.0 else fraction)
        return ProsePagination.pageOf(shown.pages, anchor) / shown.screen.perScreen
    }

    private fun consume(landing: ReaderLanding) {
        pendingLanding = null
        handledLanding = landing.id
        list.post { host.send(ReaderEvent.LandingHandled(landing.id)) }
    }

    // A landing that arrives when the pages are ready is placed at once; one that arrives first waits for the pagination.
    private fun applyLanding() {
        val shown = display ?: return
        if (shown.key != requested || paginator.busy) return
        val landing = pendingLanding
        if (landing != null && landing.chapterId == shown.key.chapterId) {
            val target = screenOfLanding(shown, landing)
            consume(landing)
            showScreen(target, smooth = false)
            return
        }
        pendingFraction?.let {
            pendingFraction = null
            showScreen(screenOfFraction(shown, it), smooth = false)
        }
    }

    private fun showScreen(
        index: Int,
        smooth: Boolean,
    ) {
        val shown = display ?: return
        val target = index.coerceIn(0, shown.screens - 1)
        curl?.cancel()
        currentScreen = target
        if (smooth && host.animates()) list.smoothScrollToPosition(target) else manager.scrollToPositionWithOffset(target, 0)
        scheduleReport()
    }

    // Commands
    private fun handleCommand(input: NovelInput) {
        val request = input.command ?: return
        if (request.id == handledCommand) return
        handledCommand = request.id
        when (val action = NovelCommands.map(request.command, paged = true)) {
            is NovelAction.Turn -> turn(action)
            is NovelAction.ShowPage -> if (action.chapterId == input.text.chapterId) showScreen(action.page, smooth = false)
            is NovelAction.ToFraction -> toFraction(action)
            NovelAction.Flash -> host.flash()
            else -> Unit
        }
        list.post { host.send(ReaderEvent.CommandHandled(request.id)) }
    }

    private fun turn(action: NovelAction.Turn) {
        val shown = display ?: return
        if (NovelCommands.dropsAutoTurn(action, touching)) return
        val target = (currentScreen + if (action.forward) 1 else -1).coerceIn(0, shown.screens - 1)
        if (target == currentScreen) return
        if (curl?.turn(action.forward) == true) return
        showScreen(target, smooth = true)
    }

    private fun toFraction(action: NovelAction.ToFraction) {
        val shown = display
        if (shown == null || shown.key != requested || shown.key.chapterId != action.chapterId) {
            pendingFraction = action.fraction
            return
        }
        showScreen(screenOfFraction(shown, action.fraction), smooth = false)
    }

    // Viewport reports
    private fun followSnap() {
        val centre = snap.findSnapView(manager) ?: return
        val position = manager.getPosition(centre)
        if (position >= 0) currentScreen = position
    }

    private fun scheduleReport() {
        if (reportScheduled) return
        reportScheduled = true
        list.postOnAnimation {
            reportScheduled = false
            measure(settled = list.scrollState == RecyclerView.SCROLL_STATE_IDLE)
        }
    }

    private fun measure(settled: Boolean) {
        val shown = display ?: return
        if (shown.key.chapterId != host.input.text.chapterId || curl?.holdsReports == true) return
        // A layout is on its way (a landing, a new height): what the views hold now is about to change, so the report waits for it.
        if (list.isLayoutRequested) {
            scheduleReport()
            return
        }
        if (list.scrollState == RecyclerView.SCROLL_STATE_IDLE) followSnap()
        val screen = currentScreen.coerceIn(0, shown.screens - 1)
        val anchor = ProsePagination.anchorAt(shown.pages, shown.firstColumn(screen))
        val fraction = shown.document.fractionOf(anchor)
        reporter.offer(ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, fraction, screen, shown.screens), settled)
    }

    // A swipe past the first or last screen was let go.
    private fun pullEnded(end: PullEnd) {
        val forward = NovelPullTracker.forward(end) ?: return
        if (end.distance >= NovelPullTracker.MIN_SWIPE_DP) host.send(ReaderEvent.PagedOverscroll(forward, end.distance))
    }

    override fun markAt(
        x: Float,
        y: Float,
    ): String? {
        val screen = list.findChildViewUnder(x, y) as? ScreenView ?: return null
        val lx = x - screen.left
        val ly = y - screen.top
        val page = screen.pageViewAt(lx, ly) ?: return null
        return page.markAt(lx - page.left, ly - page.top)
    }

    override fun currentPage(): Int = currentScreen

    override fun touching(touching: Boolean) {
        this.touching = touching
    }

    override fun gestureStarted() = pull.startGesture()

    override fun gestureEnded(dragged: Boolean) = Unit

    override fun pointer(touch: Boolean) {
        pull.touch = touch
    }

    override fun redecorate() {
        val set = host.decorations
        for (i in 0 until list.childCount) (list.getChildAt(i) as? ScreenView)?.redecorate(set)
    }

    override fun release() {
        curl?.release()
        host.root.curlTouch = null
        paginator.cancel()
        pull.cancel()
        list.adapter = null
        measurers.clear()
    }

    // The page curl

    override val curlWanted: Boolean
        get() = curl != null && display != null && host.input.settings.pageCurl && host.motion()

    override val curlRoot: FrameLayout get() = host.root
    override val curlRtl: Boolean get() = rtl
    override val curlCount: Int get() = display?.screens ?: 0
    override val curlBackground: Int get() = host.input.page.background
    override val curlPaper: FloatArray get() = CurlPaper.derived(host.input.page.background)

    override fun curlCurrent(): Int = currentScreen

    override fun curlGo(index: Int) {
        currentScreen = index
        manager.scrollToPositionWithOffset(index, 0)
    }

    override fun curlIsZoomed(): Boolean = false

    override fun curlCell(index: Int): View? = (list.findViewHolderForAdapterPosition(index) as? ScreenHolder)?.screen

    override fun curlIsReady(index: Int): Boolean = curlCell(index) != null

    override fun curlSpread(index: Int): Boolean = (display?.screen?.perScreen ?: 1) >= 2

    override fun curlSettled() {
        followSnap()
        measure(settled = true)
    }

    override fun curlEdgeDrag(pull: CurlEdgePull?) = this.pull.curlPulled(pull)

    override fun curlEdge(
        forward: Boolean,
        distanceDp: Double,
    ) {
        pull.curlPulled(null)
        host.send(ReaderEvent.PagedOverscroll(forward, distanceDp))
    }

    private inner class ScreenAdapter : RecyclerView.Adapter<ScreenHolder>() {
        override fun getItemCount(): Int = display?.screens ?: 0

        override fun getItemViewType(position: Int): Int = display?.screen?.perScreen ?: 1

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): ScreenHolder {
            val screen = ScreenView(context, viewType, host.prose)
            screen.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            return ScreenHolder(screen)
        }

        override fun onBindViewHolder(
            holder: ScreenHolder,
            position: Int,
        ) {
            display?.let { holder.screen.bind(it, position, host.decorations, selectable) }
        }

        override fun onViewRecycled(holder: ScreenHolder) {
            holder.screen.unbind()
        }
    }

    private class ScreenHolder(
        val screen: ScreenView,
    ) : RecyclerView.ViewHolder(screen)

    private companion object {
        const val NONE = -1L
        const val VIEW_CACHE = 1
        const val MEASURERS = 3

        /** The curl takes a drag at half the slop the list waits for, so it always sees the start of a drag first. */
        const val CURL_SLOP_SHARE = 0.5f
    }
}
