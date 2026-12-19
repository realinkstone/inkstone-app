package moe.boundless.kmp.reader.novel

import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.curl.CurlEdgePull
import moe.boundless.kmp.reader.comic.PullEdges
import moe.boundless.kmp.reader.comic.PullEnd
import moe.boundless.kmp.reader.comic.PullGesture
import moe.boundless.kmp.reader.comic.PullSink

/**
 * The live part of a pull to another chapter in the novel. It reads the overscroll the list's edge effects measure, feeds the shared
 * accumulator through the comic's [PullGesture], draws the hint by writing [NovelUiState] (so only the pill recomposes), gives the one
 * haptic tick when the pull arms, and hands the end of the drag to [onEnd] when the finger lifts. Nothing reaches the holder while the
 * finger moves. A text shorter than its viewport pulls too, which is what the list's always overscroll mode is for.
 */
internal class NovelPullTracker(
    private val view: View,
    private val ui: NovelUiState,
    private val density: Float,
    private val vertical: Boolean,
    private val navigation: () -> ChapterNavigationSettings,
    private val reversed: () -> Boolean,
    private val onEnd: (PullEnd) -> Unit,
) : PullSink {
    private val gesture = PullGesture()
    private val pulledPx = FloatArray(EDGES)
    private var active = NO_EDGE
    private val hapticsAvailable: Boolean by lazy { view.context.getSystemService(Vibrator::class.java)?.hasVibrator() == true }

    /** Whether the last touch was a finger or a pen, which are the ones that tick. */
    var touch: Boolean = true

    /** Whether a pull ended since [startGesture], so a drag that rests at the end is not reported twice. */
    var ended: Boolean = false
        private set

    /** Whether the finger is holding the text pulled past an end right now, so the drag has not been let go yet. */
    val pulling: Boolean get() = active != NO_EDGE

    /** A new gesture begins. */
    fun startGesture() {
        ended = false
    }

    /** Puts the mode of the title into the accumulator, before the next drag. */
    fun configure() {
        gesture.configure(navigation(), canPrevious = true, canNext = true)
        ui.pullVertical = vertical
        ui.pullReverse = reversed()
    }

    override fun pulled(
        edge: Int,
        deltaPx: Float,
    ) {
        if (edge !in 0 until EDGES) return
        if (active != edge) {
            gesture.cancel()
            pulledPx.fill(0f)
            active = edge
        }
        pulledPx[edge] = (pulledPx[edge] + deltaPx).coerceAtLeast(0f)
        val direction = PullEdges.direction(edge, vertical, reversed())
        val update = gesture.update(direction, pulledPx[edge] / density.toDouble())
        ui.pull = update.state
        ui.pullLabel = null
        if (PullGesture.tick(update, navigation(), hapticsAvailable, touch)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /**
     * A drag past the first or last screen that the page curl reads itself: the hint follows it like any pull, and [drag] null gives
     * it back. The curl sends the release.
     */
    fun curlPulled(drag: CurlEdgePull?) {
        if (drag == null) {
            cancel()
            return
        }
        val direction = if (drag.forward) PullDirection.Next else PullDirection.Previous
        val update = gesture.update(direction, drag.distance)
        ui.pull = update.state
        ui.pullLabel = null
        if (PullGesture.tick(update, navigation(), hapticsAvailable, touch)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    override fun released(edge: Int) {
        if (edge != active) return
        val end = gesture.finish()
        pulledPx.fill(0f)
        active = NO_EDGE
        ui.pull = null
        ended = true
        onEnd(end)
    }

    /** The view is going away: whatever was pulled is dropped. */
    fun cancel() {
        gesture.cancel()
        pulledPx.fill(0f)
        active = NO_EDGE
        ui.pull = null
    }

    /** The neighbour direction a drag past the end of a text reads as. */
    companion object {
        private const val EDGES = 4
        private const val NO_EDGE = -1

        /** A graze of the end of the pages is not a swipe past it. */
        const val MIN_SWIPE_DP: Double = 1.0

        /** The direction of a finished pull that opens forward, or null for a pull toward the previous chapter. */
        fun forward(end: PullEnd): Boolean? = end.direction?.let { it == PullDirection.Next }
    }
}
