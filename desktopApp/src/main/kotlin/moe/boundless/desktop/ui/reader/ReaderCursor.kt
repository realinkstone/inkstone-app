package moe.boundless.desktop.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Cursor
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage

/** When the pointer goes out of sight over the pages, apart from the drawing so a test pins it. */
internal object CursorIdle {
    /** How long the pointer rests before it hides. */
    const val IDLE_MILLIS = 2_400L

    /** Whether the pointer is hidden: it has rested for [IDLE_MILLIS] over pages with nothing in front and no controls showing. */
    fun hidden(
        restedMillis: Long,
        controlsShown: Boolean,
        inFront: Boolean,
    ): Boolean = !controlsShown && !inFront && restedMillis >= IDLE_MILLIS

    /** Whether an event of [type] is the pointer moving or pressing, which brings it back. */
    fun wakes(type: PointerEventType): Boolean =
        type == PointerEventType.Move ||
            type == PointerEventType.Press ||
            type == PointerEventType.Scroll
}

/** The state of the hidden pointer: [hidden] flips once after the rest and once on the next move, never per move. */
@Stable
internal class IdleCursor(
    private val scope: CoroutineScope,
) {
    var hidden by mutableStateOf(false)
        private set

    private var timer: Job? = null
    private var lastMoveNanos = 0L

    /** Called for every move: shows the pointer and starts the rest again, or does not start it when [armed] is false. */
    fun moved(armed: Boolean) {
        lastMoveNanos = System.nanoTime()
        if (hidden) hidden = false
        // One watcher serves every move: it sleeps until the rest would be over and looks again, so a move costs a field write.
        if (armed && timer?.isActive != true) timer = scope.launch { watch() }
    }

    private suspend fun watch() {
        while (true) {
            val rest = CursorIdle.IDLE_MILLIS - (System.nanoTime() - lastMoveNanos) / NANOS_PER_MILLI
            if (rest <= 0) {
                hidden = true
                return
            }
            delay(rest)
        }
    }

    /** Shows the pointer and stops the rest, for a controls row or a sheet that comes in front. */
    fun release() {
        timer?.cancel()
        if (hidden) hidden = false
    }

    companion object {
        /** A pointer with nothing to draw. */
        val Blank: PointerIcon by lazy {
            val image = BufferedImage(BLANK_SIZE, BLANK_SIZE, BufferedImage.TYPE_INT_ARGB)
            PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(image, Point(0, 0), "blank"))
        }

        private const val BLANK_SIZE = 16
        private const val NANOS_PER_MILLI = 1_000_000L
    }
}

/** The pointer that hides after [CursorIdle.IDLE_MILLIS] of rest while [armed], and comes back on the next move. */
@Composable
internal fun rememberIdleCursor(armed: Boolean): IdleCursor {
    val scope = rememberCoroutineScope()
    val cursor = remember(scope) { IdleCursor(scope) }
    // The rest counts from the moment the controls go, since the pointer may not move again.
    LaunchedEffect(armed) { if (armed) cursor.moved(true) else cursor.release() }
    return cursor
}

/** Reports every move, press and wheel turn to [cursor], and hides the pointer while it rests. */
internal fun Modifier.idleCursor(
    cursor: IdleCursor,
    armed: Boolean,
): Modifier =
    pointerInput(cursor, armed) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (CursorIdle.wakes(event.type)) cursor.moved(armed)
            }
        }
    }.pointerHoverIcon(if (cursor.hidden) IdleCursor.Blank else PointerIcon.Default, overrideDescendants = cursor.hidden)
