package moe.boundless.kmp.reader.comic

import android.animation.ValueAnimator
import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.kmp.reader.TapGuard
import moe.boundless.kmp.reader.curl.CurlTouch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** What the zoom layer tells the renderer. */
internal interface ZoomCallbacks {
    /** The scale of the zoom the renderer holds changed: the strip's, or the page on screen's. */
    fun zoomChanged(scale: Double)

    /** A reader's finger zoomed or panned the pages, which keeps the controls up. */
    fun moved()

    /** A finger came down on the pages ([touching] true) or the last one lifted. */
    fun touching(touching: Boolean)

    /** A tap, a long tap or a right click at ([x], [y]) of this layout. [touch] is false for a mouse or a trackpad. */
    fun tapped(
        x: Float,
        y: Float,
        longTap: Boolean,
        secondary: Boolean,
        touch: Boolean,
    )
}

/** The layout that scales and pans the comic. */
internal enum class ZoomMode {
    /** The whole list is scaled by one matrix, the way a webtoon reader zooms. */
    Strip,

    /** Each page holds its own zoom and the list pages by swipes. */
    Paged,
}

/**
 * The zoom layer (ADR 0016). In a strip it is the parent of the list and scales it with a matrix: pinch to 4x, a floor of 0.8x
 * unless Disable Zoom Out is on, a double tap to 2.5x, a horizontal pan while zoomed in, while the vertical movement is the list's
 * own scroll (the matrix has no vertical translation), so a pan that is saturated simply leaves the scroll to carry on. A second
 * finger takes the touch from the list, so a pinch never scrolls it. In a paged layout the same gestures move the zoom of the page
 * on screen, and a drag that the page cannot absorb any more is left to the pager, which is the hand over of a pan to the swipe.
 *
 * It also sees every touch for the taps: a tap, a long tap and a right click go out as points of the layout, and never as points of a
 * page, so the holder resolves its tap zone against the viewport.
 */
internal class ZoomLayout(
    context: Context,
    private val list: RecyclerView,
) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val tapGuard = TapGuard(context)
    private val interpolator = DecelerateInterpolator()
    private var animator: ValueAnimator? = null

    /** The renderer. */
    var callbacks: ZoomCallbacks? = null

    /** The page curl, which may take a horizontal drag of the pager before the list or the zoom does. */
    var curlTouch: CurlTouch? = null

    /** Strip or paged. */
    var mode: ZoomMode = ZoomMode.Strip
        set(value) {
            if (field == value) return
            field = value
            cancelAnimation()
            applyStrip(ZoomTransform.Identity)
            requestLayout()
        }

    /** The smallest scale: 0.8, or 1 with Disable Zoom Out. */
    var minScale: Double = ZoomTransform.MIN_SCALE
        set(value) {
            if (field == value) return
            field = value
            applyStrip(stripTransform)
            requestLayout()
        }

    /** Whether two fingers zoom. */
    var pinchEnabled: Boolean = true

    /** The double tap zoom runs only when this is true; otherwise a tap goes out at once instead of after the double tap window. */
    var doubleTapEnabled: Boolean = true
        set(value) {
            field = value
            gestures.setOnDoubleTapListener(if (value) doubleTapListener else null)
        }

    /** How long a zoom animation runs, 0 for none. */
    var animationMillis: Int = 0

    /** The page on screen in a paged layout. */
    var currentPage: () -> ZoomTarget? = { null }

    /** How much taller than its box the page on screen is (a long page fitted to the width). */
    var pagedOverflow: () -> Double = { 0.0 }

    /** The transform of the strip. */
    var stripTransform: ZoomTransform = ZoomTransform.Identity
        private set

    private var scrollCarry = 0.0
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var scaling = false
    private var afterPinch = false
    private var panning = false
    private var touch = true
    private var lastFocusX = 0f
    private var lastFocusY = 0f

    private val doubleTapListener =
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                zoomAt(e.x, e.y)
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (tapGuard.accepts(touch)) callbacks?.tapped(e.x, e.y, longTap = false, secondary = false, touch = touch)
                return true
            }
        }

    private val gestures =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    // With the double tap zoom on, the confirmed tap sends it after the window; otherwise there is nothing to wait for.
                    if (!doubleTapEnabled &&
                        tapGuard.accepts(touch)
                    ) {
                        callbacks?.tapped(e.x, e.y, longTap = false, secondary = false, touch = touch)
                    }
                    return false
                }

                override fun onLongPress(e: MotionEvent) {
                    callbacks?.tapped(e.x, e.y, longTap = true, secondary = false, touch = touch)
                }

                override fun onContextClick(e: MotionEvent): Boolean {
                    callbacks?.tapped(e.x, e.y, longTap = false, secondary = true, touch = false)
                    return true
                }
            },
        ).apply { setOnDoubleTapListener(doubleTapListener) }

    private val scaleDetector =
        ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    cancelAnimation()
                    scaling = true
                    afterPinch = true
                    lastFocusX = detector.focusX
                    lastFocusY = detector.focusY
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    pinch(detector)
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    scaling = false
                }
            },
        ).apply { isQuickScaleEnabled = false }

    init {
        addView(list)
        clipChildren = true
    }

    /** The scale of the zoom the renderer holds. */
    val scale: Double
        get() = if (mode == ZoomMode.Strip) stripTransform.scale else currentPage()?.zoom?.scale ?: 1.0

    // The list is taller than the viewport by as much as it can be zoomed out, so a zoomed out strip still fills the screen.
    private fun listHeight(viewportHeight: Int): Int = ZoomMath.listHeight(viewportHeight, minScale, mode == ZoomMode.Strip)

    // Compose hosts this view and can lay it out without measuring it first, which clears its own request flag and leaves the list's
    // set: a request the list makes (a scroll to a position) then never gets a pass. The list gets its pass here when it still waits.
    private var layoutPosted = false

    override fun requestLayout() {
        super.requestLayout()
        if (layoutPosted) return
        layoutPosted = true
        post {
            layoutPosted = false
            if (list.isLayoutRequested && isAttachedToWindow && width > 0 && height > 0) {
                measureList(width, height)
                layoutList(width)
            }
        }
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        measureList(w, h)
    }

    private fun measureList(
        w: Int,
        h: Int,
    ) {
        syncListPadding(h)
        list.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(listHeight(h), MeasureSpec.EXACTLY))
    }

    private fun layoutList(w: Int) {
        list.layout(0, 0, w, list.measuredHeight)
    }

    // The list is taller than what shows of it, whether it is zoomed out (more of it shows) or in (less), and the difference is bottom
    // padding it draws into. That is what lets the end of the content be scrolled up to the viewport's bottom edge at any zoom.
    private fun syncListPadding(viewportHeight: Int) {
        val padding = ZoomMath.listPadding(viewportHeight, minScale, stripTransform.scale, mode == ZoomMode.Strip)
        if (list.paddingBottom != padding) list.setPadding(0, 0, 0, padding)
    }

    private var paddingScheduled = false

    // A scale that changes while a finger moves must not change the padding in the middle of a layout, so it waits for the next frame.
    private fun scheduleListPadding() {
        if (paddingScheduled) return
        paddingScheduled = true
        postOnAnimation {
            paddingScheduled = false
            syncListPadding(height)
        }
    }

    override fun onLayout(
        changed: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        layoutList(right - left)
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyStrip(stripTransform)
    }

    // Touches
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelAnimation()
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                lastY = ev.y
                afterPinch = false
                panning = false
                touch = TapGuard.isTouch(ev.getToolType(0))
                callbacks?.touching(true)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                callbacks?.touching(false)
            }

            // The list asks its parents not to intercept once it starts to scroll, which would let a second finger scroll it as it
            // pinches. A second finger takes the touch back, so a pinch locks the list at any moment, a fling included.
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pinchEnabled) requestDisallowInterceptTouchEvent(false)
            }
        }
        // Read before the list sees the touch, which stops a fling there. Only a strip: a pager settling after a turn takes the next tap.
        tapGuard.observe(ev, flinging = mode == ZoomMode.Strip && list.scrollState == RecyclerView.SCROLL_STATE_SETTLING)
        gestures.onTouchEvent(ev)
        if (pinchEnabled) scaleDetector.onTouchEvent(ev)
        val handled = super.dispatchTouchEvent(ev)
        if (mode == ZoomMode.Strip) observeStripPan(ev)
        return handled
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        gestures.onGenericMotionEvent(ev)
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            // A second finger takes the touch from the list, so a pinch never scrolls it.
            MotionEvent.ACTION_POINTER_DOWN -> {
                return pinchEnabled
            }

            MotionEvent.ACTION_MOVE -> {
                if (mode == ZoomMode.Paged && ev.pointerCount == 1 && !scaling &&
                    curlTouch?.intercept(ev, downX, downY) == true
                ) {
                    return true
                }
                if (mode == ZoomMode.Paged && ev.pointerCount == 1 && !scaling && wantsPagedPan(ev)) {
                    panning = true
                    lastX = ev.x
                    lastY = ev.y
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        curlTouch?.let { curl ->
            if (curl.isTaking) {
                curl.touch(ev)
                return true
            }
        }
        if (ev.actionMasked == MotionEvent.ACTION_MOVE && ev.pointerCount == 1 && !scaling && (panning || afterPinch)) {
            val dx = ev.x - lastX
            val dy = ev.y - lastY
            lastX = ev.x
            lastY = ev.y
            if (mode == ZoomMode.Paged) panPaged(dx, dy) else panStrip(dx, dy, scrollList = true)
        } else if (ev.actionMasked == MotionEvent.ACTION_POINTER_UP) {
            // The finger that stays carries on from where it is, not from where the lifted one was.
            val remaining = if (ev.actionIndex == 0) 1 else 0
            lastX = ev.getX(remaining)
            lastY = ev.getY(remaining)
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) panning = false
        return true
    }

    // A strip pans sideways by itself while the list takes the vertical move on its own.
    private fun observeStripPan(ev: MotionEvent) {
        if (ev.actionMasked != MotionEvent.ACTION_MOVE || ev.pointerCount != 1 || scaling || afterPinch ||
            stripTransform.scale <= 1.0
        ) {
            return
        }
        val moved = hypot(ev.x - downX, ev.y - downY)
        val dx = ev.x - lastX
        lastX = ev.x
        lastY = ev.y
        if (moved >= touchSlop) panStrip(dx, 0f, scrollList = false)
    }

    // A page that can still move that way keeps the drag; one that cannot leaves it to the pager.
    private fun wantsPagedPan(ev: MotionEvent): Boolean {
        val page = currentPage() ?: return false
        if (page.panLocked) return false
        val dx = ev.x - downX
        val dy = ev.y - downY
        if (hypot(dx, dy) < touchSlop) return false
        val t = page.zoom
        val w = page.view.width.toDouble()
        val h = page.view.height.toDouble()
        return if (abs(dx) > abs(dy)) {
            ZoomMath.canPanX(t, w, dx.toDouble())
        } else {
            ZoomMath.canPanY(t, h, pagedOverflow(), dy.toDouble())
        }
    }

    // Zoom
    private fun pinch(detector: ScaleGestureDetector) {
        callbacks?.moved()
        val dFocusX = detector.focusX - lastFocusX
        val dFocusY = detector.focusY - lastFocusY
        lastFocusX = detector.focusX
        lastFocusY = detector.focusY
        if (mode == ZoomMode.Paged) {
            val page = currentPage() ?: return
            // A pinch lets go of the lock a wide page's automatic zoom put on the pan.
            page.panLocked = false
            val (px, py) = pageLocal(page, detector.focusX, detector.focusY)
            val scaled =
                ZoomMath.pagedScaleAbout(
                    page.zoom,
                    page.zoom.scale * detector.scaleFactor,
                    px,
                    py,
                    page.view.width.toDouble(),
                    page.view.height.toDouble(),
                    pagedOverflow(),
                    minScale,
                )
            setPagedZoom(
                page,
                ZoomMath.pagedPan(
                    scaled,
                    dFocusX.toDouble(),
                    dFocusY.toDouble(),
                    page.view.width.toDouble(),
                    page.view.height.toDouble(),
                    pagedOverflow(),
                    minScale,
                ),
            )
        } else {
            zoomStripTo(stripTransform.scale * detector.scaleFactor, detector.focusX.toDouble(), detector.focusY.toDouble())
            panStrip(dFocusX, dFocusY, scrollList = true)
        }
    }

    private fun zoomAt(
        x: Float,
        y: Float,
    ) {
        callbacks?.moved()
        if (mode == ZoomMode.Paged) {
            val page = currentPage() ?: return
            val (px, py) = pageLocal(page, x, y)
            val target =
                ZoomMath.pagedClamp(
                    ZoomTransform.doubleTap(page.zoom, px, py, pagedOverflow()),
                    page.view.width.toDouble(),
                    page.view.height.toDouble(),
                    pagedOverflow(),
                    minScale,
                )
            animatePagedTo(page, target)
        } else {
            val target = if (stripTransform.scale > ZoomTransform.DOUBLE_TAP_OUT_ABOVE) 1.0 else ZoomTransform.DOUBLE_TAP_SCALE
            animateStrip(target, x.toDouble(), y.toDouble())
        }
    }

    /** One step of the zoom buttons or the zoom keys about the middle of the viewport. */
    fun zoomStep(zoomIn: Boolean) {
        if (mode == ZoomMode.Paged) {
            val page = currentPage() ?: return
            val target =
                ZoomTransform.stepTransform(
                    page.zoom,
                    page.view.width.toDouble(),
                    page.view.height.toDouble(),
                    zoomIn,
                    minScale >= 1.0,
                    pagedOverflow(),
                )
            animatePagedTo(page, target)
        } else {
            animateStrip(ZoomTransform.stepScale(stripTransform.scale, zoomIn, minScale), width / 2.0, height / 2.0)
        }
    }

    /** Back to 1x. */
    fun resetZoom() {
        if (mode == ZoomMode.Paged) {
            val page = currentPage() ?: return
            animatePagedTo(page, ZoomTransform.Identity)
        } else {
            animateStrip(1.0, width / 2.0, height / 2.0)
        }
    }

    /** Sets the zoom of a paged page and tells the renderer. */
    fun setPagedZoom(
        page: ZoomTarget,
        transform: ZoomTransform,
    ) {
        page.zoom = transform
        if (page === currentPage()) callbacks?.zoomChanged(transform.scale)
    }

    private fun panStrip(
        dx: Float,
        dy: Float,
        scrollList: Boolean,
    ) {
        if (dx != 0f || dy != 0f) callbacks?.moved()
        if (dx != 0f) applyStrip(ZoomMath.stripPan(stripTransform, dx.toDouble(), width.toDouble(), minScale))
        if (scrollList && dy != 0f) list.scrollBy(0, (-dy / stripTransform.scale.toFloat()).roundToInt())
    }

    private fun panPaged(
        dx: Float,
        dy: Float,
    ) {
        if (dx != 0f || dy != 0f) callbacks?.moved()
        val page = currentPage() ?: return
        setPagedZoom(
            page,
            ZoomMath.pagedPan(
                page.zoom,
                dx.toDouble(),
                dy.toDouble(),
                page.view.width.toDouble(),
                page.view.height.toDouble(),
                pagedOverflow(),
                minScale,
            ),
        )
    }

    private fun zoomStripTo(
        target: Double,
        fx: Double,
        fy: Double,
    ) {
        val zoom = ZoomMath.stripScaleAbout(stripTransform, target, fx, fy, width.toDouble(), minScale)
        scrollCarry += zoom.scrollBy
        val whole = scrollCarry.toInt()
        scrollCarry -= whole
        if (whole != 0) list.scrollBy(0, whole)
        applyStrip(zoom.transform)
    }

    private fun animateStrip(
        target: Double,
        fx: Double,
        fy: Double,
    ) {
        cancelAnimation()
        val from = stripTransform.scale
        val goal = target.coerceIn(minScale, ZoomTransform.MAX_SCALE)
        if (animationMillis <= 0) {
            zoomStripTo(goal, fx, fy)
            return
        }
        animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = animationMillis.toLong()
                interpolator = this@ZoomLayout.interpolator
                addUpdateListener { zoomStripTo(from + (goal - from) * (it.animatedValue as Float), fx, fy) }
                start()
            }
    }

    /** Moves the zoom of a paged page to [target], animated at the speed of the setting. */
    fun animatePagedTo(
        page: ZoomTarget,
        target: ZoomTransform,
    ) {
        cancelAnimation()
        val from = page.zoom
        if (animationMillis <= 0) {
            setPagedZoom(page, target)
            return
        }
        animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = animationMillis.toLong()
                interpolator = this@ZoomLayout.interpolator
                addUpdateListener { setPagedZoom(page, ZoomMath.lerp(from, target, (it.animatedValue as Float).toDouble())) }
                start()
            }
    }

    private fun cancelAnimation() {
        animator?.cancel()
        animator = null
    }

    private fun applyStrip(transform: ZoomTransform) {
        val clamped = ZoomMath.stripClamp(transform, width.toDouble(), minScale)
        stripTransform = if (mode == ZoomMode.Strip) clamped else ZoomTransform.Identity
        val t = stripTransform
        list.pivotX = 0f
        list.pivotY = 0f
        list.scaleX = t.scale.toFloat()
        list.scaleY = t.scale.toFloat()
        list.translationX = t.translateX.toFloat()
        list.translationY = 0f
        scheduleListPadding()
        if (mode == ZoomMode.Strip) callbacks?.zoomChanged(t.scale)
    }

    // The point of this layout in the box of [page].
    private fun pageLocal(
        page: ZoomTarget,
        x: Float,
        y: Float,
    ): Pair<Double, Double> {
        val here = IntArray(2)
        val there = IntArray(2)
        getLocationInWindow(here)
        page.view.getLocationInWindow(there)
        return Pair((x - (there[0] - here[0])).toDouble(), (y - (there[1] - here[1])).toDouble())
    }

    /** The part of the list on screen, in the list's own pixels: what the strip's tiles are cut from. */
    fun visibleListRect(out: android.graphics.RectF) {
        val t = stripTransform
        val s = t.scale.toFloat()
        out.set((-t.translateX / s).toFloat(), 0f, ((width - t.translateX) / s).toFloat(), height / s)
    }

    override fun onDetachedFromWindow() {
        cancelAnimation()
        super.onDetachedFromWindow()
    }
}
