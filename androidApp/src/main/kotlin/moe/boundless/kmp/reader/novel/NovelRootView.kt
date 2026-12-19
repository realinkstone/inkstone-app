package moe.boundless.kmp.reader.novel

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import moe.boundless.kmp.reader.TapGuard
import moe.boundless.kmp.reader.curl.CurlTouch

/** What the root view tells the renderer about the finger, the window and the size. */
internal interface NovelRootEvents {
    /** A tap or a long tap at ([x], [y]) of the root. [secondary] is a right click or a stylus button, [touch] a finger or a pen. */
    fun tapped(
        x: Float,
        y: Float,
        longTap: Boolean,
        secondary: Boolean,
    )

    /** The pointer of the gesture that begins is a finger or a pen ([touch]) or a mouse. */
    fun pointer(touch: Boolean)

    /** A finger is on the pages, or the last one left. */
    fun touching(touching: Boolean)

    /** The finger lifted or the gesture was taken away; [dragged] is whether it moved far enough to scroll. */
    fun gestureEnded(dragged: Boolean)

    /** The top system bar or cutout is [topPx] pixels tall. */
    fun insets(topPx: Int)
}

/**
 * The root of the novel body. It watches every touch on its way down to the pages without taking any of them: a text view that is
 * selectable keeps its long press, a list keeps its drag, and this only works out the taps the reader needs (the zone of a tap, the
 * long tap that stops auto scroll) and when a finger is on the pages.
 */
internal class NovelRootView(
    context: Context,
    private val events: NovelRootEvents,
) : FrameLayout(context) {
    private var secondary = false
    private var touch = true
    private var dragged = false
    private val slop =
        android.view.ViewConfiguration
            .get(context)
            .scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private val tapGuard = TapGuard(context)

    /** The page curl of the paged layout, which may take a horizontal drag before the list does. */
    var curlTouch: CurlTouch? = null

    /** Whether the scrolling layout is still moving after a fling; a touch that stops it is not a tap. */
    var flinging: () -> Boolean = { false }
    private val detector =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    if (tapGuard.accepts(touch)) events.tapped(e.x, e.y, longTap = false, secondary = secondary)
                    return false
                }

                override fun onLongPress(e: MotionEvent) {
                    events.tapped(e.x, e.y, longTap = true, secondary = false)
                }
            },
        )

    init {
        clipChildren = false
        clipToPadding = false
        // A right to left layout of the app must not turn the pages round: the reading direction is the setting's.
        layoutDirection = LAYOUT_DIRECTION_LTR
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touch = TapGuard.isTouch(ev.getToolType(0))
                secondary = ev.buttonState and MotionEvent.BUTTON_SECONDARY != 0
                dragged = false
                downX = ev.x
                downY = ev.y
                events.pointer(touch)
                events.touching(true)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragged && (kotlin.math.abs(ev.x - downX) > slop || kotlin.math.abs(ev.y - downY) > slop)) dragged = true
            }
        }
        tapGuard.observe(ev, flinging = flinging())
        detector.onTouchEvent(ev)
        val handled = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            events.touching(false)
            events.gestureEnded(dragged)
        }
        return handled
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_MOVE && ev.pointerCount == 1 &&
            curlTouch?.intercept(ev, downX, downY) == true
        ) {
            return true
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        curlTouch?.let { curl ->
            if (curl.isTaking) {
                curl.touch(ev)
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        events.insets(topOf(WindowInsetsCompat.toWindowInsetsCompat(insets, this)))
        return super.onApplyWindowInsets(insets)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
        readWindowInsets()
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        // A turn of the device changes the bars and the cutout, and a host that does not dispatch insets to a child says nothing.
        readWindowInsets()
    }

    private fun readWindowInsets() {
        ViewCompat.getRootWindowInsets(this)?.let { events.insets(topOf(it)) }
    }

    // The bars count whether shown or hidden, so the text does not move when the controls hide the status bar (the Flutter view padding).
    private fun topOf(insets: WindowInsetsCompat): Int {
        val bars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars()).top
        val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top
        return maxOf(bars, cutout)
    }
}
