package moe.boundless.kmp.reader.comic

import android.os.Vibrator
import android.view.HapticFeedbackConstants
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.curl.CurlEdgePull
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderEvent

/**
 * The live part of a pull to another chapter. It reads the overscroll the list's edge effects measure, feeds the shared
 * accumulator through [PullGesture], draws the hint by writing [ComicOverlayState] (so only the pill recomposes), gives the one
 * haptic tick when the pull arms, and sends one event when the finger lifts: `PullReleased` from a strip, `PagedOverscroll` from a
 * pager. Nothing is sent while the finger moves.
 */
internal class PullTracker(
    private val renderer: ComicRenderer,
    private val overlay: ComicOverlayState,
    private val send: (ReaderEvent) -> Unit,
) : PullSink {
    private val gesture = PullGesture()
    private val pulledPx = FloatArray(EDGES)
    private var active = NO_EDGE
    private var canNext = true
    private var nextLabel: String? = null
    private val hapticsAvailable: Boolean by lazy {
        renderer.root.context
            .getSystemService(Vibrator::class.java)
            ?.hasVibrator() == true
    }

    /** Whether the last touch was a finger or a pen, which are the ones that tick. */
    var touch: Boolean = true

    /** Puts the mode of the title and the neighbours of the book into the accumulator, before the next drag. */
    fun configure() {
        gesture.configure(renderer.settings.chapterNavigation, canPrevious = true, canNext = canNext)
    }

    /** The book changed: a chapter after the last one is what the Next pull opens, and its label is the hint's. */
    fun bookChanged(book: ComicBook) {
        val last = book.chapters.lastOrNull()
        canNext = last?.endsSeries == false
        nextLabel = last?.nextLabel
        configure()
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
        val direction = PullEdges.direction(edge, renderer.verticalList, renderer.reverse)
        // The finger moves in screen pixels while the list may be zoomed, and the hint counts in dp.
        val dp = pulledPx[edge] * renderer.zoom.scale / renderer.density
        val update = gesture.update(direction, dp)
        overlay.pull = update.state
        overlay.pullLabel = if (direction == PullDirection.Next) nextLabel else null
        if (PullGesture.tick(update, renderer.settings.chapterNavigation, hapticsAvailable, touch)) {
            renderer.root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    /**
     * A drag past the first or last page that the page curl reads itself: the hint follows it like any pull, and [drag] null gives it
     * back. The curl sends the release.
     */
    fun curlPulled(drag: CurlEdgePull?) {
        if (drag == null) {
            gesture.cancel()
            pulledPx.fill(0f)
            active = NO_EDGE
            overlay.pull = null
            return
        }
        val direction = if (drag.forward) PullDirection.Next else PullDirection.Previous
        val update = gesture.update(direction, drag.distance)
        overlay.pull = update.state
        overlay.pullLabel = if (direction == PullDirection.Next) nextLabel else null
        if (PullGesture.tick(update, renderer.settings.chapterNavigation, hapticsAvailable, touch)) {
            renderer.root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    override fun released(edge: Int) {
        if (edge != active) return
        val end = gesture.finish()
        pulledPx.fill(0f)
        active = NO_EDGE
        overlay.pull = null
        if (renderer.strip) {
            end.armed?.let { send(ReaderEvent.PullReleased(it, end.distance)) }
        } else {
            val direction = end.direction
            if (direction != null && end.distance >= MIN_SWIPE_DP) {
                send(ReaderEvent.PagedOverscroll(forward = direction == PullDirection.Next, distance = end.distance))
            }
        }
    }

    private companion object {
        const val EDGES = 4
        const val NO_EDGE = -1

        // A graze of the end of the pages is not a swipe past it.
        const val MIN_SWIPE_DP = 1.0
    }
}
