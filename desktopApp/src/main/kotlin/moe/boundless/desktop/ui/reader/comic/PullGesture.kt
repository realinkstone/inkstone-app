package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ChapterPullState
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullToChange
import kotlin.math.abs

/** What one step of a pull shows: the hint to draw, or null below the 16 point graze, and whether it just reached the threshold. */
internal data class PullUpdate(
    val state: ChapterPullState?,
    val justArmed: Boolean,
)

/** How a drag past an end finished. [armed] is the neighbour a release opens, null when the pull was short or Pull is off. */
internal data class PullEnd(
    val direction: PullDirection?,
    val distance: Double,
    val armed: PullDirection?,
)

/**
 * The renderer's side of a pull toward the next or the previous chapter: the shared [PullToChange] accumulator with the mode, the
 * threshold and the neighbours put in, and the one tick when the pull arms. The renderer feeds it the overscroll its edge effects
 * measure, in dp, and draws what comes back. Nothing here reaches the holder while the finger moves.
 */
internal class PullGesture {
    private val pull = PullToChange()
    private var wasArmed = false
    private var direction: PullDirection? = null
    private var distance = 0.0

    /** Puts the mode of the title and the neighbours of the book in, before the next drag. */
    fun configure(
        navigation: ChapterNavigationSettings,
        canPrevious: Boolean,
        canNext: Boolean,
    ) {
        pull.enabled = navigation.isPull
        pull.threshold = navigation.pullThreshold
        pull.canPrevious = canPrevious
        pull.canNext = canNext
    }

    /** The pull is [distance] dp past the [direction] end. A distance of 0 or less is a pull given back. */
    fun update(
        direction: PullDirection,
        distance: Double,
    ): PullUpdate {
        val shown = distance.coerceAtLeast(0.0)
        this.direction = if (shown > 0.0) direction else null
        this.distance = shown
        pull.set(if (direction == PullDirection.Next) shown else -shown)
        val armed = pull.armed != null
        val just = armed && !wasArmed
        wasArmed = armed
        return PullUpdate(pull.state, just)
    }

    /** The finger lifted. The accumulator starts over. */
    fun finish(): PullEnd {
        val end = PullEnd(direction, distance, pull.release())
        // The accumulator stops showing a pull that fired until it starts again, so the next drag begins here.
        pull.start()
        direction = null
        distance = 0.0
        wasArmed = false
        return end
    }

    /** The drag was cancelled or the view went away: nothing is sent. */
    fun cancel() {
        pull.start()
        direction = null
        distance = 0.0
        wasArmed = false
    }

    /** The shared words and rules of the hint. */
    companion object {
        /**
         * Whether arming the pull gives its one haptic tick: the setting is on, the device can tick, and the finger is on glass.
         * That is the shared rule, asked once when [PullUpdate.justArmed] is true.
         */
        fun tick(
            update: PullUpdate,
            navigation: ChapterNavigationSettings,
            hapticsAvailable: Boolean,
            touch: Boolean,
        ): Boolean = update.justArmed && PullToChange.ticks(navigation.pullHaptics, hapticsAvailable, touch)

        /** The text of the pill: "Pull for Chapter 31", then "Release for Chapter 31" once armed. */
        fun text(
            state: ChapterPullState,
            neighbourLabel: String?,
        ): String = PullToChange.text(state, neighbourLabel)

        /** The signed distance a direction and a distance stand for, positive past the end of the chapter. */
        fun signed(
            direction: PullDirection,
            distance: Double,
        ): Double = if (direction == PullDirection.Next) abs(distance) else -abs(distance)
    }
}
