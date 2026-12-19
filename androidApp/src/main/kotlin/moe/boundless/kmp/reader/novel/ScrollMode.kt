package moe.boundless.kmp.reader.novel

import android.graphics.Rect
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.rules.NovelBreakGeometry
import moe.boundless.kmp.reader.ScrollDirection
import moe.boundless.kmp.reader.comic.ActivityThrottle
import moe.boundless.kmp.reader.comic.AutoScrollPacer
import moe.boundless.kmp.reader.comic.PullEdgeEffectFactory
import moe.boundless.kmp.reader.comic.PullEnd
import moe.boundless.kmp.reader.comic.ScrollTargets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The scrolling novel (design 11): a list of paragraph views, one `TextView` per paragraph at the same width and with the same layout
 * spec the paginator measures with. Only the paragraphs near the viewport have views; the extent and the offset come from a pass off
 * the main thread that measures every paragraph ([HeightsPass]), and the place reported is the first visible line's character
 * offset, so the progress is a share of the characters and does not move with the layout.
 */
internal class ScrollMode(
    private val host: NovelRenderer,
) : NovelMode {
    private val context = host.context
    private val density = host.density
    private val list = NovelRecyclerView(context)
    private val manager = LinearLayoutManager(context, RecyclerView.VERTICAL, false)
    private val adapter = ParagraphAdapter()
    private val activity = ActivityThrottle(SystemClock::uptimeMillis)
    private val direction = ScrollDirection(list.context) { up -> host.send(ReaderEvent.ScrollReveal(up)) }
    private val reporter =
        NovelViewportReporter(
            nowMillis = SystemClock::uptimeMillis,
            postDelayed = { delay, action -> list.postDelayed(action, delay) },
            send = { host.send(it) },
        )
    private val heightsPass = HeightsPass(host.scope, host.deps.dispatchers.default)
    private val pull =
        NovelPullTracker(
            view = list,
            ui = host.ui,
            density = density,
            vertical = true,
            navigation = { host.input.navigation },
            reversed = { false },
            onEnd = ::pullEnded,
        )
    private val choreographer = Choreographer.getInstance()
    private val pacer = AutoScrollPacer()

    /** Everything a paragraph view is set up from, replaced whole when the layout changes. */
    private class ScrollLayout(
        val key: ScrollKey,
        val document: ProseDocument,
        val style: ProseStyle,
        val sidePx: Int,
        val insetTopPx: Int,
        val insetBottomPx: Int,
        val bleed: PageBleed,
        val bleedXPx: Int,
        val bleedTopPx: Int,
        val bleedBottomPx: Int,
    ) {
        val paragraphs: List<String> get() = key.paragraphs
    }

    private data class ScrollKey(
        val chapterId: String,
        val paragraphs: List<String>,
        val textSizePx: Float,
        val lineSpacing: Float,
        val justify: Boolean,
        val font: NovelFont,
        val widthPx: Int,
        val gapPx: Int,
        val insetTopPx: Int,
        val insetBottomPx: Int,
    )

    private var layout: ScrollLayout? = null
    private var heights: ScrollHeights? = null
    private var measuredFor: ScrollKey? = null
    private var pendingLanding: ReaderLanding? = null
    private var pendingFraction: Double? = null
    private var handledLanding = NONE
    private var handledCommand = NONE
    private var reportScheduled = false
    private var touching = false
    private var selectable = false
    private var dragging = false
    private var restSent = false
    private var autoRunning = false
    private var lastFrameNanos = 0L
    private var scratch: TextPaint? = null

    override val view: View get() = list

    init {
        host.root.flinging = { list.scrollState == RecyclerView.SCROLL_STATE_SETTLING }
        list.layoutManager = manager
        list.adapter = adapter
        list.setItemViewCacheSize(VIEW_CACHE)
        list.edgeEffectFactory = PullEdgeEffectFactory(pull)
        list.addItemDecoration(SpacingDecoration())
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
                    scheduleReport()
                    syncReveal()
                    if (recyclerView.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
                        if (activity.due()) host.send(ReaderEvent.ChromeActivity)
                        if (host.input.scrollReveal) direction.scrolled(dy)
                    }
                }

                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    if (newState == RecyclerView.SCROLL_STATE_DRAGGING) dragging = true
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        measure(settled = true)
                        sendRestAtEnd()
                    }
                }
            },
        )
    }

    override fun update(
        previous: NovelInput?,
        next: NovelInput,
    ) {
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
        syncAutoScroll()
    }

    // Keeps the sentence being read on screen: when it moves out of the middle of the viewport the list scrolls it a quarter of the way down.
    private fun followReading(
        previous: NovelInput?,
        next: NovelInput,
    ) {
        val reading = next.reading ?: return
        if (reading == previous?.reading || list.scrollState == RecyclerView.SCROLL_STATE_DRAGGING) return
        val shown = layout ?: return
        if (shown.paragraphs.isEmpty()) return
        val paragraph = reading.paragraph.coerceIn(0, shown.paragraphs.size - 1)
        val lineTop = lineTopPx(shown, paragraph, reading.start)
        val inset = if (paragraph == 0) shown.insetTopPx else 0
        val view = manager.findViewByPosition(paragraph)
        if (view != null) {
            val top = view.top + lineTop + inset
            if (top >= list.height / 10 && top <= list.height * 8 / 10) return
        }
        manager.scrollToPositionWithOffset(paragraph, list.height / 4 - lineTop - inset)
    }

    override fun layoutChanged() {
        refresh(force = false)
        applyLanding()
    }

    // Looks at the input and the size, and puts a new layout under the list when anything that moves a line changed.
    private fun refresh(force: Boolean) {
        val input = host.input
        val w = list.width
        val h = list.height
        if (w <= 0 || h <= 0) return
        val settings = input.settings
        val text = input.text
        val geometry =
            NovelMetrics.scrolled(
                w / density.toDouble(),
                settings,
                host.deps.device.isLargeWindow,
                host.cutoutTopPx / density.toDouble(),
                withCard = !input.navigation.isPull,
            )
        val sidePx = (geometry.side * density).roundToInt()
        val widthPx = (w - 2 * sidePx).coerceAtLeast(1)
        val gapPx = (settings.paragraphSpacing * density).roundToInt()
        val insetTopPx = (geometry.insets.top * density).roundToInt()
        val insetBottomPx = (geometry.insets.bottom * density).roundToInt()
        val spec = host.spec()
        val key =
            ScrollKey(
                text.chapterId,
                text.paragraphs,
                spec.textSizePx,
                spec.lineSpacing,
                spec.justify,
                settings.font,
                widthPx,
                gapPx,
                insetTopPx,
                insetBottomPx,
            )
        val ink = input.page.foreground
        val dark = input.page.isDark
        val shown = layout
        if (shown != null && shown.key == key && !force) {
            if (shown.style.ink != ink || shown.style.darkPage != dark) {
                layout =
                    ScrollLayout(
                        shown.key,
                        shown.document,
                        shown.style.recolored(ink, dark),
                        sidePx,
                        insetTopPx,
                        insetBottomPx,
                        shown.bleed,
                        shown.bleedXPx,
                        shown.bleedTopPx,
                        shown.bleedBottomPx,
                    )
                adapter.notifyDataSetChanged()
            }
            return
        }
        // The first visible place is kept across the change and put back after it, so a new size or a new face keeps the reader's line.
        val anchor = if (shown != null && shown.key.chapterId == key.chapterId) currentAnchor() else null
        val typeface = host.typeface()
        val bleed = fontBleed(typeface, spec)
        val style = ProseStyle(typeface, spec, ink, dark, widthPx, gapPx)
        layout =
            ScrollLayout(
                key,
                if (shown != null && shown.key.paragraphs === text.paragraphs) shown.document else ProseDocument(text.paragraphs),
                style,
                sidePx,
                insetTopPx,
                insetBottomPx,
                bleed,
                Bleed.px(bleed.horizontal, density),
                Bleed.px(bleed.top, density),
                Bleed.px(bleed.bottom, density),
            )
        if (shown == null || shown.key.chapterId != key.chapterId) {
            reporter.reset()
            pendingFraction = null
            host.ui.reveal = 0f
            host.ui.roomTop = null
        }
        heights = null
        measuredFor = null
        adapter.notifyDataSetChanged()
        list.invalidateItemDecorations()
        startHeights(key, spec, typeface, widthPx, gapPx, insetTopPx, insetBottomPx)
        if (anchor != null) scrollToAnchor(anchor) else manager.scrollToPositionWithOffset(0, 0)
        list.post { scheduleReport() }
    }

    private fun fontBleed(
        typeface: Typeface,
        spec: LayoutSpec,
    ): PageBleed {
        val metrics = NovelLayouts.measuringPaint(typeface, spec).fontMetrics
        return Bleed.ofFont(metrics.ascent, metrics.top, metrics.descent, metrics.bottom, density)
    }

    private fun startHeights(
        key: ScrollKey,
        spec: LayoutSpec,
        typeface: Typeface,
        widthPx: Int,
        gapPx: Int,
        insetTopPx: Int,
        insetBottomPx: Int,
    ) {
        val measurer = StaticLayoutMeasurer(NovelLayouts.measuringPaint(typeface, spec), spec, density)
        heightsPass.request(key.paragraphs, measurer, widthPx / density.toDouble()) { measured ->
            if (layout?.key != key) return@request
            heights =
                ScrollHeights(measured, gapPx / density.toDouble(), insetTopPx / density.toDouble(), insetBottomPx / density.toDouble())
            measuredFor = key
            syncReveal()
            scheduleReport()
        }
    }

    // Landing
    private fun applyLanding() {
        val shown = layout ?: return
        val landing = pendingLanding
        if (landing != null && landing.chapterId == shown.key.chapterId) {
            pendingLanding = null
            handledLanding = landing.id
            val fraction = landing.fraction
            if (fraction != null) toFraction(shown, fraction) else manager.scrollToPositionWithOffset(0, 0)
            list.post { host.send(ReaderEvent.LandingHandled(landing.id)) }
            return
        }
        pendingFraction?.let {
            pendingFraction = null
            toFraction(shown, it)
        }
    }

    private fun toFraction(
        shown: ScrollLayout,
        fraction: Double,
    ) {
        scrollToAnchor(shown.document.anchorAt(if (fraction.isNaN()) 0.0 else fraction), shown)
        scheduleReport()
    }

    // Scrolls so the line holding [anchor] is at the top of the viewport; the very start of the chapter shows its top inset.
    private fun scrollToAnchor(
        anchor: ProseAnchor,
        shown: ScrollLayout? = layout,
    ) {
        val current = shown ?: return
        val paragraph = anchor.paragraph.coerceIn(0, max(0, current.paragraphs.size - 1))
        if (paragraph == 0 && anchor.offset <= 0) {
            manager.scrollToPositionWithOffset(0, 0)
            return
        }
        val lineTop = lineTopPx(current, paragraph, anchor.offset)
        val inset = if (paragraph == 0) current.insetTopPx else 0
        manager.scrollToPositionWithOffset(paragraph, -(lineTop + inset))
    }

    private fun lineTopPx(
        shown: ScrollLayout,
        paragraph: Int,
        offset: Int,
    ): Int {
        val text = shown.paragraphs.getOrNull(paragraph).orEmpty()
        if (text.isEmpty()) return 0
        val paint =
            scratch?.takeIf { it.typeface === shown.style.typeface && it.textSize == shown.style.spec.textSizePx }
                ?: NovelLayouts.measuringPaint(shown.style.typeface, shown.style.spec).also { scratch = it }
        val built = NovelLayouts.build(text, paint, shown.style.widthPx, shown.style.spec)
        return built.getLineTop(built.getLineForOffset(offset.coerceIn(0, text.length)))
    }

    // The first visible line as a place in the text, or null before anything is laid out.
    private fun currentAnchor(): ProseAnchor? {
        val shown = layout ?: return null
        val first = manager.findFirstVisibleItemPosition()
        if (first < 0 || first >= shown.paragraphs.size) return null
        val child = manager.findViewByPosition(first) as? ProsePageView ?: return null
        val offsetY = -(child.top + child.paddingTop)
        val textLayout = child.layout ?: return ProseAnchor(first, 0)
        if (offsetY <= 0) return ProseAnchor(first, 0)
        // Only the gap under this paragraph shows at the top: the first visible line is the next paragraph's first.
        if (offsetY >= textLayout.height && first < shown.paragraphs.lastIndex) return ProseAnchor(first + 1, 0)
        val line = textLayout.getLineForVertical(offsetY.coerceAtMost(textLayout.height - 1))
        return ProseAnchor(first, textLayout.getLineStart(line))
    }

    // Commands
    private fun handleCommand(input: NovelInput) {
        val request = input.command ?: return
        if (request.id == handledCommand) return
        handledCommand = request.id
        when (val action = NovelCommands.map(request.command, paged = false)) {
            is NovelAction.ScrollViewport -> {
                smoothBy(ScrollTargets.viewportPx(action.forward, action.share, list.height))
            }

            is NovelAction.ScrollLine -> {
                list.scrollBy(0, NovelCommands.linePx(action.forward, density))
            }

            is NovelAction.ToFraction -> {
                val shown = layout
                if (shown == null ||
                    shown.key.chapterId != action.chapterId
                ) {
                    pendingFraction = action.fraction
                } else {
                    toFraction(shown, action.fraction)
                }
            }

            NovelAction.Flash -> {
                host.flash()
            }

            else -> {
                // The other commands are the paged layout's.
            }
        }
        list.post { host.send(ReaderEvent.CommandHandled(request.id)) }
    }

    private fun smoothBy(pixels: Int) {
        if (host.motion()) list.smoothScrollBy(0, pixels, DecelerateInterpolator(), SCROLL_MILLIS) else list.scrollBy(0, pixels)
    }

    // Auto scroll
    private val autoCallback = Choreographer.FrameCallback { nanos -> autoTick(nanos) }

    private fun syncAutoScroll() {
        val want = list.isAttachedToWindow && AutoScrollPacer.runs(host.input.autoScroll.playing, touching, host.input.chromeVisible, false)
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
            val pixels = pacer.step(nanos - lastFrameNanos, host.input.autoScroll.pointsPerSecond, density)
            if (pixels != 0) list.scrollBy(0, pixels)
        }
        lastFrameNanos = nanos
        choreographer.postFrameCallback(autoCallback)
    }

    // Viewport reports
    private fun scheduleReport() {
        if (reportScheduled) return
        reportScheduled = true
        list.postOnAnimation {
            reportScheduled = false
            measure(settled = list.scrollState == RecyclerView.SCROLL_STATE_IDLE)
        }
    }

    // The break card comes up as the room under the last line scrolls into view (NovelBreakGeometry), so it moves with the text.
    private fun syncReveal() {
        val shown = layout ?: return
        val measured = heights?.takeIf { measuredFor == shown.key } ?: return
        if (list.height <= 0) return
        val extent = measured.extent(list.height / density.toDouble())
        val offset =
            when {
                !list.canScrollVertically(1) -> {
                    extent
                }

                !list.canScrollVertically(-1) -> {
                    0.0
                }

                else -> {
                    val first = manager.findFirstVisibleItemPosition()
                    val child = manager.findViewByPosition(first) ?: return
                    measured.scrollOffset(first, (child.top + child.paddingTop) / density.toDouble())
                }
            }
        val reveal = NovelBreakGeometry.reveal(offset, extent).toFloat()
        if (reveal == 0f || reveal == 1f || abs(reveal - host.ui.reveal) >= REVEAL_STEP) host.ui.reveal = reveal
        val top = NovelBreakGeometry.roomTop(measured.total, offset, list.height / density.toDouble())?.toFloat()
        if (top != host.ui.roomTop) host.ui.roomTop = top
    }

    private fun measure(settled: Boolean) {
        syncReveal()
        val shown = layout ?: return
        if (shown.paragraphs.isEmpty() || list.height <= 0) return
        if (shown.key.chapterId != host.input.text.chapterId) return
        // A layout is on its way (a landing, a new width): what the views hold now is about to change, so the report waits for it.
        if (list.isLayoutRequested) {
            scheduleReport()
            return
        }
        val anchor = currentAnchor() ?: return
        val first = anchor.paragraph
        val child = manager.findViewByPosition(first) as? ProsePageView ?: return
        val viewportDp = list.height / density.toDouble()
        val measured = heights?.takeIf { measuredFor == shown.key }
        val extent: Double
        var offset: Double
        if (measured != null) {
            extent = measured.extent(viewportDp)
            offset = measured.scrollOffset(first, (child.top + child.paddingTop) / density.toDouble())
        } else {
            extent = max(0, list.computeVerticalScrollRange() - list.computeVerticalScrollExtent()) / density.toDouble()
            offset = list.computeVerticalScrollOffset() / density.toDouble()
        }
        // The two ends are known for certain whatever the sums say.
        if (!list.canScrollVertically(1)) offset = extent
        if (!list.canScrollVertically(-1)) offset = 0.0
        val fraction = shown.document.fractionOf(anchor)
        reporter.offer(
            ReaderEvent.NovelViewport(
                anchor.paragraph,
                anchor.offset,
                fraction,
                page = -1,
                pageCount = 0,
                extent = extent,
                scrollOffset = offset.coerceIn(0.0, max(extent, 0.0)),
            ),
            settled,
        )
    }

    // A drag past an end was let go.
    private fun pullEnded(end: PullEnd) {
        val direction = end.direction ?: return
        if (end.distance > 0.0) host.send(ReaderEvent.PullReleased(direction, end.distance))
    }

    override fun gestureStarted() {
        pull.startGesture()
        dragging = false
        restSent = false
    }

    override fun gestureEnded(dragged: Boolean) {
        list.post { sendRestAtEnd() }
    }

    // A drag that comes to rest with the text at its end, without going past it, is a release of distance 0: Auto Advance reads it.
    // It is for a drag only, never for a wheel, a key or a jump, and it goes once however many times the list settles.
    private fun sendRestAtEnd() {
        if (!dragging || restSent || pull.ended || pull.pulling || layout == null) return
        if (list.scrollState != RecyclerView.SCROLL_STATE_IDLE || list.canScrollVertically(1) || !list.canScrollVertically(-1)) return
        restSent = true
        host.send(ReaderEvent.PullReleased(PullDirection.Next, 0.0))
    }

    override fun markAt(
        x: Float,
        y: Float,
    ): String? {
        val child = list.findChildViewUnder(x, y) as? ProsePageView ?: return null
        return child.markAt(x - child.left, y - child.top)
    }

    override fun currentPage(): Int? = null

    override fun touching(touching: Boolean) {
        this.touching = touching
        syncAutoScroll()
    }

    override fun pointer(touch: Boolean) {
        pull.touch = touch
    }

    override fun redecorate() {
        val set = host.decorations
        for (i in 0 until list.childCount) (list.getChildAt(i) as? ProsePageView)?.redecorate(set)
    }

    override fun release() {
        host.root.flinging = { false }
        choreographer.removeFrameCallback(autoCallback)
        autoRunning = false
        heightsPass.cancel()
        pull.cancel()
        list.adapter = null
    }

    // The gap between two paragraphs, and the insets above the first and below the last.
    private inner class SpacingDecoration : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(
            outRect: Rect,
            view: View,
            parent: RecyclerView,
            state: RecyclerView.State,
        ) {
            val shown = layout ?: return
            val position = parent.getChildAdapterPosition(view)
            if (position < 0) return
            if (position == 0) outRect.top = shown.insetTopPx
            outRect.bottom = if (position == shown.paragraphs.lastIndex) shown.insetBottomPx else shown.style.paragraphGapPx
        }
    }

    private inner class ParagraphAdapter : RecyclerView.Adapter<ParagraphHolder>() {
        override fun getItemCount(): Int = layout?.paragraphs?.size ?: 0

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): ParagraphHolder {
            val paragraph = ProsePageView(context, host.prose)
            paragraph.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return ParagraphHolder(paragraph)
        }

        override fun onBindViewHolder(
            holder: ParagraphHolder,
            position: Int,
        ) {
            val shown = layout ?: return
            val params = holder.paragraph.layoutParams as RecyclerView.LayoutParams
            // The bleed widens the view and the margins take it back, so the text keeps the column the paginator measured.
            params.setMargins(shown.sidePx - shown.bleedXPx, -shown.bleedTopPx, shown.sidePx - shown.bleedXPx, -shown.bleedBottomPx)
            holder.paragraph.layoutParams = params
            holder.paragraph.bind(
                SliceText.whole(shown.paragraphs, position),
                shown.style,
                shown.bleed,
                host.decorations,
                selectable,
            )
        }

        override fun onViewRecycled(holder: ParagraphHolder) {
            holder.paragraph.unbind()
        }
    }

    private class ParagraphHolder(
        val paragraph: ProsePageView,
    ) : RecyclerView.ViewHolder(paragraph)

    private companion object {
        const val NONE = -1L
        const val VIEW_CACHE = 4
        const val SCROLL_MILLIS = 220
        const val REVEAL_STEP = 0.004f
    }
}
