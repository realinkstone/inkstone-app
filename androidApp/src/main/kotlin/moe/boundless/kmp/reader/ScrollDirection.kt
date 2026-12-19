package moe.boundless.kmp.reader

import android.content.Context
import kotlin.math.abs

/**
 * Turns the steps of a scroll into a direction: after [THRESHOLD_DP] of travel one way it reports once, then counts again, and a
 * turn round starts the count over, so a jitter never flips the controls. [report] gets true for up.
 */
internal class ScrollDirection(
    context: Context,
    private val report: (up: Boolean) -> Unit,
) {
    private val threshold = THRESHOLD_DP * context.resources.displayMetrics.density
    private var travelled = 0f

    /** A scroll step of [dy] pixels, positive when the content moves up (scrolling down). */
    fun scrolled(dy: Int) {
        if (dy == 0) return
        if (travelled != 0f && (travelled > 0f) != (dy > 0)) travelled = 0f
        travelled += dy
        if (abs(travelled) >= threshold) {
            report(travelled < 0f)
            travelled = 0f
        }
    }

    private companion object {
        const val THRESHOLD_DP = 28f
    }
}
