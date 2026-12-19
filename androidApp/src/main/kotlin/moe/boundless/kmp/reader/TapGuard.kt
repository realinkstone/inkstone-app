package moe.boundless.kmp.reader

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.hypot

/**
 * Tells a real tap from a small swipe. The platform counts a touch as a tap while it stays inside the touch slop, which lets a short
 * downward flick open the controls, so a tap here must also stay inside half of it and be over quickly. A touch that lands on content
 * still flinging only stops it, as on a scroll view of the iPhone, and is no tap either. Feed it every event of the layout, then ask
 * [accepts] when a tap is about to go out.
 */
internal class TapGuard(
    context: Context,
) {
    private val limit = ViewConfiguration.get(context).scaledTouchSlop * LIMIT_SHARE
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var quick = true
    private var stopping = false

    /** Watches one event. [flinging] is whether the content was still moving on its own when the finger came down. */
    fun observe(
        ev: MotionEvent,
        flinging: Boolean = false,
    ) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                moved = false
                quick = true
                stopping = flinging
            }

            MotionEvent.ACTION_MOVE -> {
                if (!moved && hypot(ev.x - downX, ev.y - downY) > limit) moved = true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                moved = true
            }

            MotionEvent.ACTION_UP -> {
                quick = ev.eventTime - ev.downTime <= MAX_TAP_MILLIS
            }
        }
    }

    /** Whether the touch that just ended was a tap; a mouse click is always one. */
    fun accepts(touch: Boolean): Boolean = !touch || (!moved && quick && !stopping)

    companion object {
        /** Whether a pointer of [toolType] is a touch: everything but a mouse, so an unknown tool is guarded like a finger. */
        fun isTouch(toolType: Int): Boolean = toolType != MotionEvent.TOOL_TYPE_MOUSE

        private const val LIMIT_SHARE = 0.5f
        private const val MAX_TAP_MILLIS = 300L
    }
}
