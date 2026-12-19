package moe.boundless.kmp.reader.comic

import android.os.Build
import android.widget.EdgeEffect
import androidx.recyclerview.widget.RecyclerView
import moe.boundless.core.model.reader.PullDirection

/** Receives what the edge effects of the list measure. */
internal interface PullSink {
    /** The finger pulled [deltaPx] more past the [edge] (a `RecyclerView.EdgeEffectFactory` direction); negative gives some back. */
    fun pulled(
        edge: Int,
        deltaPx: Float,
    )

    /** The finger lifted. */
    fun released(edge: Int)
}

/** Which end of the chapter an edge of the list is. */
internal object PullEdges {
    /**
     * The neighbour a pull past [edge] opens. A vertical list is pulled past its top for the previous chapter and its bottom for the
     * next. A horizontal list is pulled past its left for the previous chapter, and past its right for the next; a reversed one (right
     * to left) puts the first page on the right, so the edges swap. This is the rule `PullHintPlacement` draws the hint with.
     */
    fun direction(
        edge: Int,
        vertical: Boolean,
        reverse: Boolean,
    ): PullDirection {
        val startEdge =
            if (vertical) {
                edge == RecyclerView.EdgeEffectFactory.DIRECTION_TOP
            } else {
                edge == RecyclerView.EdgeEffectFactory.DIRECTION_LEFT
            }
        val atStart = if (!vertical && reverse) !startEdge else startEdge
        return if (atStart) PullDirection.Previous else PullDirection.Next
    }
}

/**
 * Gives the list edge effects that report their pulls. The effect still draws as the system does, so the overscroll shows as the
 * device shows it; this only reads the distance. It works on a chapter too short to scroll, which is the point: a one page chapter
 * can still be pulled.
 */
internal class PullEdgeEffectFactory(
    private val sink: PullSink,
) : RecyclerView.EdgeEffectFactory() {
    override fun createEdgeEffect(
        view: RecyclerView,
        direction: Int,
    ): EdgeEffect = TrackingEdgeEffect(view, direction, sink)
}

private class TrackingEdgeEffect(
    private val view: RecyclerView,
    private val edge: Int,
    private val sink: PullSink,
) : EdgeEffect(view.context) {
    // From Android 12 the pull comes through onPullDistance, which may call onPull itself: it must count once.
    private var inDistance = false

    private fun length(): Int =
        if (edge == RecyclerView.EdgeEffectFactory.DIRECTION_LEFT || edge == RecyclerView.EdgeEffectFactory.DIRECTION_RIGHT) {
            view.width
        } else {
            view.height
        }

    override fun onPull(
        deltaDistance: Float,
        displacement: Float,
    ) {
        super.onPull(deltaDistance, displacement)
        if (!inDistance) sink.pulled(edge, deltaDistance * length())
    }

    override fun onPullDistance(
        deltaDistance: Float,
        displacement: Float,
    ): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0f
        inDistance = true
        val consumed =
            try {
                super.onPullDistance(deltaDistance, displacement)
            } finally {
                inDistance = false
            }
        sink.pulled(edge, consumed * length())
        return consumed
    }

    override fun onRelease() {
        super.onRelease()
        sink.released(edge)
    }
}
