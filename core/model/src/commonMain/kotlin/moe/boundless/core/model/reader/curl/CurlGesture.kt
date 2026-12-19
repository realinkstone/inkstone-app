package moe.boundless.core.model.reader.curl

import kotlin.math.abs

/** Which way a turn goes. */
public enum class CurlDirection {
    Forward,
    Back,
    ;

    public val isForward: Boolean get() = this == Forward
}

/** What a drag step asks the host to do. */
public sealed interface CurlMove {
    /** Nothing yet: the finger has not moved far enough, or the page is at an edge. */
    public data object None : CurlMove

    /**
     * The drag has picked a direction: capture the pages and start the curl at [tilt] radians (a drag that started low lifts the bottom
     * corner first). Call [CurlGesture.beganOk] when it started, or [CurlGesture.beginFailed] when it could not (nothing to bend with).
     */
    public data class Begin(
        val direction: CurlDirection,
        val tilt: Double,
    ) : CurlMove

    /** The curl is at [progress], 0 to 1. */
    public data class Progress(
        val progress: Double,
    ) : CurlMove

    /** A firm drag past the first or last page, once per drag: forward past the end when [forward]. Readers use it to change chapter. */
    public data class Edge(
        val forward: Boolean,
    ) : CurlMove
}

/** A drag past the first or last page in progress: [forward] past the end, [distance] long. The hint grows with it. */
public data class CurlEdgePull(
    val forward: Boolean,
    val distance: Double,
)

/** What lifting the finger asks the host to do. */
public sealed interface CurlRelease {
    public data object None : CurlRelease

    /** The drag turned the page without a curl (it could not bend): change page at once. */
    public data class FlatTurn(
        val direction: CurlDirection,
    ) : CurlRelease

    /**
     * The finger lifted after dragging [distance] past the first or last page, with the edge on release setting on: forward past the
     * end when [forward]. [flick] is true for a fast flick, which counts as a firm pull whatever its length. The reader judges the
     * distance against its own pull threshold, the one the hint showed.
     */
    public data class Edge(
        val forward: Boolean,
        val distance: Double,
        val flick: Boolean = false,
    ) : CurlRelease

    /** Run the spring from [from] to [target] with [velocity] (progress per second), then finish the turn as [completed]. */
    public data class Settle(
        val direction: CurlDirection,
        val from: Double,
        val target: Double,
        val velocity: Double,
        val completed: Boolean,
    ) : CurlRelease
}

/**
 * The rules of a dragged page turn, the same on every platform (the Flutter `PageCurlView` drag handlers). The host feeds it the
 * finger and does what it answers; it holds no view. A drag in [rtl] reading moves the other way. [edgeOnRelease] fires the edge
 * drag when the finger lifts rather than mid drag, so easing back before letting go cancels it.
 */
public class CurlGesture(
    private val rtl: Boolean,
    private val edgeOnRelease: Boolean = false,
) {
    private var startY = 0.0
    private var dragDx = 0.0
    private var direction: CurlDirection? = null
    private var progress = 0.0
    private var edgeFired = false
    private var edgeDirection: CurlDirection? = null
    private var edgePull = 0.0
    private var flat: CurlDirection? = null
    private var starting: CurlDirection? = null
    private var lastWidth = 1.0

    /** The finger went down at height [y]. */
    public fun begin(y: Double) {
        startY = y
        dragDx = 0.0
        direction = null
        progress = 0.0
        edgeFired = false
        edgeDirection = null
        edgePull = 0.0
        flat = null
        starting = null
    }

    /** The finger moved [dx] horizontally since the last step. [canTurn] says whether that direction has a page to go to. */
    public fun move(
        dx: Double,
        width: Double,
        height: Double,
        canTurn: (CurlDirection) -> Boolean,
    ): CurlMove {
        dragDx += dx
        lastWidth = width
        val toward = toward(dragDx)
        if (direction == null) {
            if (abs(toward) < START_SLOP) {
                // Easing back to where the drag began gives the pull back.
                edgeDirection = null
                edgePull = 0.0
                return CurlMove.None
            }
            val turn = if (toward > 0) CurlDirection.Forward else CurlDirection.Back
            if (!canTurn(turn)) {
                flat = null
                if (edgeOnRelease) {
                    edgeDirection = turn
                    edgePull = abs(toward)
                } else if (!edgeFired && abs(toward) > EDGE_PULL) {
                    edgeFired = true
                    return CurlMove.Edge(turn.isForward)
                }
                return CurlMove.None
            }
            edgeDirection = null
            if (starting != null) return CurlMove.None
            starting = turn
            // A drag started low lifts the bottom corner first, like a real page.
            return CurlMove.Begin(turn, ((startY / height) - 0.5) * TILT_SHARE)
        }
        progress = progressOf(direction ?: return CurlMove.None, toward, width)
        return CurlMove.Progress(progress)
    }

    /** The drag at an edge right now, or null. Only a gesture with [edgeOnRelease] keeps it; the host reads it after each [move]. */
    public fun edgeDrag(): CurlEdgePull? {
        val way = edgeDirection ?: return null
        return CurlEdgePull(way.isForward, edgePull)
    }

    /** The host started the curl that [CurlMove.Begin] asked for. */
    public fun beganOk(): CurlMove {
        val turn = starting ?: return CurlMove.None
        direction = turn
        progress = progressOf(turn, toward(dragDx), lastWidth)
        return CurlMove.Progress(progress)
    }

    /**
     * The host accepted the turn but could not finish starting it (a picture of the page could not be taken): the drag carries on as a
     * flat turn, and the release decides it by the same rule.
     */
    public fun abandon() {
        flat = direction ?: starting
        direction = null
        starting = null
    }

    /** The host could not start it: the drag is finished on release as a flat turn. */
    public fun beginFailed() {
        flat = starting
        starting = null
    }

    /** The finger lifted with horizontal speed [velocityX] (pixels per second). */
    public fun end(
        velocityX: Double,
        width: Double,
    ): CurlRelease {
        val turn = direction
        val velocity = toward(velocityX) / width
        if (turn == null) {
            val pulled = toward(dragDx) / width
            val flatTurn = flat
            val edge = edgeDirection
            flat = null
            edgeDirection = null
            if (flatTurn != null) {
                val completed =
                    if (flatTurn.isForward) {
                        (pulled > COMPLETE_SHARE || velocity > FLICK) && velocity > -FLICK
                    } else {
                        (pulled < -COMPLETE_SHARE || velocity < -FLICK) && velocity < FLICK
                    }
                return if (completed) CurlRelease.FlatTurn(flatTurn) else CurlRelease.None
            }
            if (edge != null && !edgeFired) {
                val flick = if (edge.isForward) velocity > FLICK else velocity < -FLICK
                val flicked = flick && edgePull > EDGE_FLICK_PULL
                if (flicked || edgePull >= EDGE_MIN_PULL) {
                    edgeFired = true
                    return CurlRelease.Edge(edge.isForward, edgePull, flicked)
                }
            }
            return CurlRelease.None
        }
        val t = progress
        val completed =
            if (turn.isForward) {
                (t > COMPLETE_SHARE || velocity > FLICK) && velocity > -FLICK
            } else {
                (t < 1 - COMPLETE_SHARE || velocity < -FLICK) && velocity < FLICK
            }
        val target = if (turn.isForward) (if (completed) 1.0 else 0.0) else (if (completed) 0.0 else 1.0)
        return CurlRelease.Settle(turn, t, target, velocity, completed)
    }

    /** Positive when the finger moves the way pages turn forward. */
    private fun toward(dx: Double): Double = if (rtl) dx else -dx

    private fun progressOf(
        turn: CurlDirection,
        toward: Double,
        width: Double,
    ): Double = (if (turn.isForward) toward / width else 1 + toward / width).coerceIn(0.0, 1.0)

    public companion object {
        /** A drag shorter than this is not a turn yet. */
        public const val START_SLOP: Double = 4.0

        /** A drag past the first or last page this far fires the edge. */
        public const val EDGE_PULL: Double = 70.0

        /** A flick past an edge needs only this much pull. */
        public const val EDGE_FLICK_PULL: Double = 24.0

        /** A drag past an edge shorter than this is a graze: nothing is shown and nothing opens. */
        public const val EDGE_MIN_PULL: Double = 16.0

        /** A flick past an edge counts as a pull this long (dp or points), which is firmer than any pull threshold. */
        public const val EDGE_FLICK_DISTANCE: Double = 120.0

        /** A turn dragged past this share of the width completes. */
        public const val COMPLETE_SHARE: Double = 0.33

        /** A flick faster than this many page widths per second decides the turn. */
        public const val FLICK: Double = 0.9

        private const val TILT_SHARE: Double = 0.5

        /** A turn started by a tap, a key or the scrubber, in milliseconds: a sheet, and a spread. */
        public const val AUTO_SHEET_MILLIS: Long = 520
        public const val AUTO_SPINE_MILLIS: Long = 780

        /** The tilt of a turn started by a tap or a key. */
        public const val AUTO_TILT: Double = 0.1
    }
}
