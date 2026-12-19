package moe.boundless.kmp.reader.curl

import android.view.MotionEvent

/** What the zoom layer asks of the page curl: a chance to take a drag before the list or the zoom does, and the touches of a drag it took. */
internal interface CurlTouch {
    /** Offered the first move that might start a drag: true when the curl takes it. */
    fun intercept(
        ev: MotionEvent,
        downX: Float,
        downY: Float,
    ): Boolean

    /** The curl has the drag now. */
    val isTaking: Boolean

    /** A touch of the drag the curl took. */
    fun touch(ev: MotionEvent)
}
