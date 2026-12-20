package app.inkstone.ios.reader

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import moe.boundless.core.model.reader.ZoomTransform
import kotlin.math.abs

/**
 * The zoom of the pages: a scale about the top left corner and a shift, held so the page always covers the window once it is larger
 * than it. Pinch, a double tap, the zoom buttons and the commands all move it; a page change resets it.
 */
@Stable
internal class PageZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(0f)
        private set

    /** The window the zoom happens in, in pixels. */
    var size: IntSize = IntSize.Zero

    /** The smallest scale a pinch reaches: 1 with Disable Zoom Out, a little under otherwise. */
    var minScale: Float = ZoomTransform.MIN_SCALE.toFloat()

    val zoomedIn: Boolean get() = scale > ZoomTransform.ZOOMED_IN_ABOVE

    /** Scales by [factor] about the point ([cx], [cy]) of the window. */
    fun zoomAbout(
        cx: Float,
        cy: Float,
        factor: Float,
    ) {
        val next = (scale * factor).coerceIn(minScale, ZoomTransform.MAX_SCALE.toFloat())
        val k = next / scale
        x = cx - (cx - x) * k
        y = cy - (cy - y) * k
        scale = next
        hold()
    }

    /** Moves the page by ([dx], [dy]) and returns what the edges did not let through. */
    fun pan(
        dx: Float,
        dy: Float,
    ): Offset {
        val beforeX = x
        val beforeY = y
        x += dx
        y += dy
        hold()
        return Offset(dx - (x - beforeX), dy - (y - beforeY))
    }

    fun reset() {
        scale = 1f
        x = 0f
        y = 0f
    }

    /** Animates to [target] about ([cx], [cy]). */
    suspend fun animateTo(
        target: Float,
        cx: Float,
        cy: Float,
        millis: Int = ZOOM_MILLIS,
    ) {
        val from = scale
        val goal = target.coerceIn(minScale, ZoomTransform.MAX_SCALE.toFloat())
        if (millis <= 0) {
            zoomAbout(cx, cy, goal / from)
            return
        }
        animate(from, goal, animationSpec = tween(millis)) { value, _ -> zoomAbout(cx, cy, value / scale) }
    }

    /** A double tap: in to the double tap scale about the point, or back out to 1x. */
    suspend fun toggle(
        at: Offset,
        millis: Int,
    ) {
        if (zoomedIn) animateTo(1f, at.x, at.y, millis) else animateTo(ZoomTransform.DOUBLE_TAP_SCALE.toFloat(), at.x, at.y, millis)
    }

    /** One press of a zoom button, about the middle of the window. */
    suspend fun step(zoomIn: Boolean) {
        val next = ZoomTransform.stepScale(scale.toDouble(), zoomIn, minScale.toDouble()).toFloat()
        animateTo(next, size.width / 2f, size.height / 2f)
    }

    // Larger than the window, the page covers it; smaller, it sits in the middle.
    private fun hold() {
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        if (scale >= 1f) {
            x = x.coerceIn(w - w * scale, 0f)
            y = y.coerceIn(h - h * scale, 0f)
        } else {
            x = w * (1 - scale) / 2
            y = h * (1 - scale) / 2
        }
    }

    companion object {
        const val ZOOM_MILLIS: Int = 200
    }
}

/** Draws what it modifies at the zoom of [zoom]. */
internal fun Modifier.zoomed(zoom: PageZoom?): Modifier =
    if (zoom == null) {
        this
    } else {
        graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = zoom.scale
            scaleY = zoom.scale
            translationX = zoom.x
            translationY = zoom.y
        }
    }

/**
 * Pinch to zoom, and a one finger pan while zoomed in. Both take the touch before the pages under it see it, so a pinch never turns a
 * page and a pan never scrolls the strip by itself. A single finger on a page at 1x is left alone for the pager or the list. What a pan
 * could not move along the edge goes to [onOverflow]; [onEnd] hears how the gesture finished.
 */
internal fun Modifier.zoomGestures(
    zoom: PageZoom,
    pinch: Boolean,
    onOverflow: (Offset) -> Unit = {},
    onEnd: (pinched: Boolean, velocity: Offset) -> Unit = { _, _ -> },
): Modifier =
    pointerInput(zoom, pinch) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pinched = false
            var panning = false
            var travelled = Offset.Zero
            val tracker = VelocityTracker()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2 && pinch) {
                    pinched = true
                    val factor = event.calculateZoom()
                    val pan = event.calculatePan()
                    val centre = event.calculateCentroid(useCurrent = true)
                    if (factor != 1f) zoom.zoomAbout(centre.x, centre.y, factor)
                    if (pan != Offset.Zero) zoom.pan(pan.x, pan.y)
                    event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                } else if (pressed.size == 1 && zoom.zoomedIn && !pinched) {
                    val change = pressed.first()
                    val delta = change.positionChange()
                    travelled += delta
                    tracker.addPosition(change.uptimeMillis, change.position)
                    if (!panning && (abs(travelled.x) > viewConfiguration.touchSlop || abs(travelled.y) > viewConfiguration.touchSlop)) {
                        panning = true
                    }
                    if (panning && delta != Offset.Zero) {
                        val left = zoom.pan(delta.x, delta.y)
                        if (left != Offset.Zero) onOverflow(left)
                        change.consume()
                    }
                }
            } while (event.changes.any { it.pressed })
            val velocity = if (panning) tracker.calculateVelocity().let { Offset(it.x, it.y) } else Offset.Zero
            onEnd(pinched, velocity)
        }
    }
