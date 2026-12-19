package moe.boundless.ui.app.library

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.LibraryProgressFilter
import kotlin.math.abs

/** Where a swipe across the Library lands: the next or the previous pill, shelf or chip. */
internal object ChipSwipeRules {
    /** How far a swipe must travel before it moves. */
    const val DISTANCE_DP = 72

    /** How much more sideways than up and down a drag on a row must be to count. */
    const val SIDEWAYS = 1.5f

    /** The index a swipe of [travel] lands on from [index] of [count]: a swipe toward the left goes on, the ends stay put. */
    fun step(
        count: Int,
        index: Int,
        travel: Float,
        threshold: Float,
    ): Int? {
        if (abs(travel) < threshold) return null
        val next = index + if (travel < 0f) 1 else -1
        return next.takeIf { it in 0 until count }
    }

    /** The chip a swipe lands on. */
    fun target(
        current: LibraryProgressFilter,
        travel: Float,
        threshold: Float,
    ): LibraryProgressFilter? {
        val all = LibraryProgressFilter.entries
        return step(all.size, all.indexOf(current), travel, threshold)?.let(all::get)
    }

    /** The id of the shelf a swipe lands on; a selected id that is not there counts as the first shelf. */
    fun shelf(
        ids: List<String>,
        selectedId: String,
        travel: Float,
        threshold: Float,
    ): String? = step(ids.size, ids.indexOf(selectedId).coerceAtLeast(0), travel, threshold)?.let(ids::get)
}

/**
 * A sideways swipe from over the titles. A list or rail that scrolls sideways takes its own drag first, and a mostly vertical drag
 * never starts one, so scrolling is untouched. [onSwipe] gets the travel and the distance it had to cover.
 */
internal fun Modifier.titleSwipe(
    enabled: Boolean,
    onSwipe: (travel: Float, threshold: Float) -> Unit,
): Modifier =
    if (!enabled) {
        this
    } else {
        composed {
            val threshold = with(LocalDensity.current) { ChipSwipeRules.DISTANCE_DP.dp.toPx() }
            val swipe by rememberUpdatedState(onSwipe)
            pointerInput(Unit) {
                var travel = 0f
                detectHorizontalDragGestures(
                    onDragStart = { travel = 0f },
                    onDragEnd = { swipe(travel, threshold) },
                    onDragCancel = { travel = 0f },
                    onHorizontalDrag = { _, amount -> travel += amount },
                )
            }
        }
    }

/**
 * A sideways swipe on a strip that scrolls sideways itself. It only watches, so the strip still scrolls under the finger, and the
 * swipe counts when the finger lifts after a clearly sideways run.
 */
internal fun Modifier.stripSwipe(
    enabled: Boolean,
    onSwipe: (travel: Float, threshold: Float) -> Unit,
): Modifier =
    if (!enabled) {
        this
    } else {
        composed {
            val threshold = with(LocalDensity.current) { ChipSwipeRules.DISTANCE_DP.dp.toPx() }
            val swipe by rememberUpdatedState(onSwipe)
            pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var last = down.position
                    var dx = 0f
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.size > 1) return@awaitEachGesture
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        dx += change.position.x - last.x
                        dy += change.position.y - last.y
                        last = change.position
                        if (change.changedToUp()) {
                            if (abs(dx) > abs(dy) * ChipSwipeRules.SIDEWAYS) swipe(dx, threshold)
                            return@awaitEachGesture
                        }
                        if (!change.pressed) return@awaitEachGesture
                    }
                }
            }
        }
    }
