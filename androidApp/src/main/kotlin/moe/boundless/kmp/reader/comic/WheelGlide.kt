package moe.boundless.kmp.reader.comic

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import moe.boundless.core.model.reader.SmoothWheel
import kotlin.math.roundToInt

/**
 * Glides a long strip along under a mouse wheel (Smooth Wheel Scroll): each notch queues a distance and every frame scrolls a share
 * of what is left, the numbers of [SmoothWheel]. It only takes a wheel, not a touch or a trackpad, which already scroll smoothly.
 */
internal class WheelGlide(
    private val view: View,
    private val scrollBy: (Int) -> Unit,
) {
    private val density = view.resources.displayMetrics.density
    private var remaining = 0.0
    private var carried = 0.0
    private var lastFrame = 0L
    private var running = false

    private val frame =
        object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                val dt = (now - lastFrame).toDouble()
                lastFrame = now
                val move = SmoothWheel.step(remaining, dt)
                remaining -= move
                carried += move
                val whole = carried.roundToInt()
                if (whole != 0) {
                    carried -= whole
                    scrollBy(whole)
                }
                if (SmoothWheel.finished(remaining)) {
                    stop()
                } else {
                    view.postOnAnimation(this)
                }
            }
        }

    /** Takes a wheel event: queues its notches and returns true when it was a vertical wheel the glide now owns. */
    fun onWheel(event: MotionEvent): Boolean {
        val notches = event.getAxisValue(MotionEvent.AXIS_VSCROLL).toDouble()
        if (notches == 0.0) return false
        remaining = SmoothWheel.queue(remaining, notches, SmoothWheel.NOTCH_DP * density, SmoothWheel.QUEUE_LIMIT_DP * density)
        if (!running) {
            running = true
            lastFrame = SystemClock.uptimeMillis()
            view.postOnAnimation(frame)
        }
        return true
    }

    /** Stops where it is: a touch, a jump or a setting turning the glide off. */
    fun stop() {
        running = false
        remaining = 0.0
        carried = 0.0
        view.removeCallbacks(frame)
    }
}
