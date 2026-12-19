package moe.boundless.desktop.ui.reader.comic

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import moe.boundless.core.model.reader.SmoothWheel
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.ui.shell.WheelFeel
import kotlin.math.abs
import kotlin.math.sqrt

/** What the pointer does to the pages. Both renderers answer it: the long strip scrolls, the pager turns. */
internal interface PageGestures {
    /** The wheel rolled [notches] (down positive) at ([x], [y]). [precise] is a touch pad or a free spinning wheel. */
    fun wheel(
        notches: Float,
        ctrl: Boolean,
        x: Float,
        y: Float,
        precise: Boolean,
    )

    /** The wheel tilted or a touch pad slid sideways by [notches] (right positive). */
    fun horizontalWheel(
        notches: Float,
        precise: Boolean,
    ) = Unit

    /** A button went down on the pages, or came up. */
    fun touching(down: Boolean)

    /** The pointer moved [dx], [dy] with the button down, past the slop. */
    fun drag(
        dx: Float,
        dy: Float,
    )

    /** The drag ended at this speed. [touch] is a finger or a pen. */
    fun dragEnd(
        velocityX: Float,
        velocityY: Float,
        touch: Boolean,
    )

    /** A click or a tap. */
    fun tap(
        x: Float,
        y: Float,
        secondary: Boolean,
        touch: Boolean,
    )

    /** A second click close to the first. */
    fun doubleTap(
        x: Float,
        y: Float,
    )

    /** Whether a second click at ([x], [y]) zooms. Only the middle of the screen does, so a quick run of clicks on the edges turns pages. */
    fun doubleTapZooms(
        x: Float,
        y: Float,
    ): Boolean

    /** Two fingers: scaled by [factor] about ([x], [y]) and moved by ([dx], [dy]). */
    fun pinch(
        factor: Float,
        x: Float,
        y: Float,
        dx: Float,
        dy: Float,
    )
}

/** A notch of a wheel is a whole number; a touch pad or a free spinning wheel sends fractions. */
internal fun isPreciseWheel(amount: Float): Boolean = abs(amount) < 1f || amount != amount.toInt().toFloat()

private const val DOUBLE_CLICK_MILLIS = 300L

/** A click that can still become a double click. */
private class LastClick(
    var at: Long = 0L,
    var position: Offset = Offset.Unspecified,
)

/** Wheel, click, double click, drag and pinch on the pages, for [handler]. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.pageGestures(handler: PageGestures): Modifier =
    this
        .pointerInput(handler) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    if (event.type != PointerEventType.Scroll) continue
                    val change = event.changes.first()
                    val delta = change.scrollDelta
                    if (delta.y == 0f) {
                        if (delta.x == 0f) continue
                        handler.horizontalWheel(delta.x.coerceIn(-MAX_NOTCHES, MAX_NOTCHES), mac || isPreciseWheel(delta.x))
                        change.consume()
                        continue
                    }
                    // A Mac sends distances, whole numbers among them, so everything there counts as precise.
                    val precise = mac || isPreciseWheel(delta.y)
                    handler.wheel(
                        delta.y.coerceIn(-MAX_NOTCHES, MAX_NOTCHES),
                        HostOs.command(event.keyboardModifiers.isCtrlPressed, event.keyboardModifiers.isMetaPressed),
                        change.position.x,
                        change.position.y,
                        precise,
                    )
                    change.consume()
                }
            }
        }.pointerInput(handler) {
            // A right click is the press and the release of the secondary button. The pressed state of a change follows the primary
            // button only, so the event itself is read, as the context menus of the app do.
            awaitPointerEventScope {
                var pressed = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.first()
                    if (event.button != PointerButton.Secondary) continue
                    if (event.type == PointerEventType.Press && !change.isConsumed) {
                        pressed = true
                    } else if (event.type == PointerEventType.Release && pressed) {
                        pressed = false
                        change.consume()
                        handler.tap(change.position.x, change.position.y, secondary = true, touch = false)
                    }
                }
            }
        }.pointerInput(handler) {
            val slop = viewConfiguration.touchSlop
            val last = LastClick()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
                val touch = down.type == PointerType.Touch || down.type == PointerType.Stylus
                handler.touching(true)
                try {
                    gesture(handler, touch, slop, last)
                } finally {
                    handler.touching(false)
                }
            }
        }

private val mac = HostOs.current == HostOs.MacOs

/** What one unit of the wheel moves a page, in dp: a notch on Windows, a much smaller distance as a Mac counts. */
internal val wheelUnitDp: Float = if (mac) WheelFeel.MAC_UNIT_DP else SmoothWheel.NOTCH_DP.toFloat()

private const val MAX_NOTCHES = 12f

private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.gesture(
    handler: PageGestures,
    touch: Boolean,
    slop: Float,
    last: LastClick,
) {
    var moved = Offset.Zero
    var dragging = false
    var pinching = false
    val tracker = VelocityTracker()
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        if (event.changes.any { it.isConsumed && !it.changedToUp() }) return
        val pressed = event.changes.filter { it.pressed }
        if (pressed.isEmpty()) {
            val up = event.changes.first()
            if (pinching) return
            if (dragging) {
                val velocity = tracker.calculateVelocity()
                handler.dragEnd(velocity.x, velocity.y, touch)
            } else {
                up.consume()
                click(handler, up.position, touch, last, up.uptimeMillis, slop)
            }
            return
        }
        if (pressed.size >= 2) {
            pinching = true
            pinch(handler, event, pressed)
            continue
        }
        if (pinching) continue
        val change = pressed.first()
        tracker.addPosition(change.uptimeMillis, change.position)
        if (!change.positionChanged()) continue
        val delta = change.positionChange()
        if (!dragging) {
            moved += delta
            if (moved.getDistance() > slop) {
                dragging = true
                handler.drag(moved.x, moved.y)
                change.consume()
            }
        } else {
            handler.drag(delta.x, delta.y)
            change.consume()
        }
    }
}

private fun click(
    handler: PageGestures,
    at: Offset,
    touch: Boolean,
    last: LastClick,
    now: Long,
    slop: Float,
) {
    handler.tap(at.x, at.y, secondary = false, touch = touch)
    val previous = last.position
    val second = previous.isSpecified && now - last.at <= DOUBLE_CLICK_MILLIS && (at - previous).getDistance() <= slop * 2
    if (second) {
        last.position = Offset.Unspecified
        if (handler.doubleTapZooms(at.x, at.y)) handler.doubleTap(at.x, at.y)
    } else {
        last.at = now
        last.position = at
    }
}

private fun pinch(
    handler: PageGestures,
    event: PointerEvent,
    pressed: List<androidx.compose.ui.input.pointer.PointerInputChange>,
) {
    val a = pressed[0]
    val b = pressed[1]
    val spanNow = distance(a.position, b.position)
    val spanBefore = distance(a.previousPosition, b.previousPosition)
    val centre = (a.position + b.position) / 2f
    val centreBefore = (a.previousPosition + b.previousPosition) / 2f
    if (spanBefore > 0f && spanNow > 0f) {
        val move = centre - centreBefore
        handler.pinch(spanNow / spanBefore, centre.x, centre.y, move.x, move.y)
    }
    event.changes.forEach { if (it.positionChanged()) it.consume() }
}

private fun distance(
    a: Offset,
    b: Offset,
): Float {
    val x = a.x - b.x
    val y = a.y - b.y
    return sqrt(x * x + y * y)
}
