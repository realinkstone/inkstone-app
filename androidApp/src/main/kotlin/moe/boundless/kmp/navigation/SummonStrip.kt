package moe.boundless.kmp.navigation

import moe.boundless.core.model.navigation.SidebarLayout
import kotlin.math.abs

/** An inward drag must be this many times longer than it is tall to count, so a scroll that drifts sideways does not summon. */
private const val INWARD_RATIO = 1.5f

/**
 * The width in dp of the strip at the leading edge whose inward drag summons the sidebar: 24 dp, plus the system gesture inset at
 * that edge, so the strip does not sit under the system back gesture (the Flutter `sidebar_drawer` on Android). Never narrower than
 * 24 dp, whatever the inset reports.
 */
internal fun summonStripWidth(gestureInsetDp: Float): Float = SidebarLayout.EDGE_WIDTH.toFloat() + gestureInsetDp.coerceAtLeast(0f)

/** Whether a touch that went down at [x] pixels, in a window [windowWidthPx] wide, started inside the leading strip. */
internal fun startsInSummonStrip(
    x: Float,
    windowWidthPx: Float,
    stripWidthPx: Float,
    rtl: Boolean,
): Boolean = if (rtl) x >= windowWidthPx - stripWidthPx else x <= stripWidthPx

/**
 * Tells an inward, mostly horizontal drag from a touch that is only passing through (the Flutter `_EdgeDragRecognizer`): it must
 * go inward, farther than the touch slop, and at least 1.5 times longer than it is tall. A vertical or outward drag never counts, so
 * the lists and the pager under the strip keep their own gestures.
 */
internal class EdgeSwipe(
    rtl: Boolean,
    private val slopPx: Float,
) {
    private val inward = if (rtl) -1f else 1f
    private var dx = 0f
    private var dy = 0f

    /** Adds a move of the finger and says whether the drag now counts as a summon. */
    fun move(
        deltaX: Float,
        deltaY: Float,
    ): Boolean {
        dx += deltaX
        dy += deltaY
        return dx * inward > slopPx && abs(dx) > INWARD_RATIO * abs(dy)
    }
}

/**
 * How visible the edge hint is at [progress] of its run, 0 to 1 (the Flutter grabber): it fades in over the first 15 percent, holds,
 * and fades out over the last 25. Zero outside the run.
 */
internal fun hintAlpha(progress: Float): Float =
    when {
        progress <= 0f || progress >= 1f -> 0f
        progress < HINT_FADE_IN -> progress / HINT_FADE_IN
        progress > HINT_FADE_OUT_START -> (1f - progress) / (1f - HINT_FADE_OUT_START)
        else -> 1f
    }

private const val HINT_FADE_IN = 0.15f
private const val HINT_FADE_OUT_START = 0.75f

/** How long the hint runs, in milliseconds. A fade, so Reduce Motion does not shorten it. */
internal const val HINT_MILLIS = 2_500
