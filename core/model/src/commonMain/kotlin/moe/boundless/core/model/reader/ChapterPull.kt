package moe.boundless.core.model.reader

/** Which neighbour a pull opens. */
public enum class PullDirection {
    Previous,
    Next,
}

/** A pull in progress. [progress] runs 0 to 1 up to the threshold, and [armed] is true once letting go would open the chapter. */
public data class ChapterPullState(
    val direction: PullDirection,
    val progress: Double,
    val armed: Boolean,
)

/**
 * Turns the overscroll a reader reports past either end into a pull (ported from `PullToChangeAccumulator`). The renderer
 * feeds it the distance in dp or points: negative past the start, positive past the end. Letting go while armed returns the
 * direction once; a pull that has fired shows nothing more until [start].
 */
public class PullToChange(
    public var threshold: Double = 80.0,
) {
    /** Pull is switched on (the Pull mode). */
    public var enabled: Boolean = true

    /** A previous chapter exists. */
    public var canPrevious: Boolean = true

    /** A next chapter exists. */
    public var canNext: Boolean = true

    private var pulled = 0.0
    private var fired = false

    /** The current signed distance. */
    public val pull: Double get() = pulled

    private val direction: PullDirection?
        get() =
            when {
                !enabled || fired -> null
                pulled > 0 && canNext -> PullDirection.Next
                pulled < 0 && canPrevious -> PullDirection.Previous
                else -> null
            }

    /** The direction that would open if the finger lifted now, or null below the threshold. */
    public val armed: PullDirection?
        get() =
            when {
                !enabled || fired -> null
                pulled >= threshold && canNext -> PullDirection.Next
                pulled <= -threshold && canPrevious -> PullDirection.Previous
                else -> null
            }

    /** What the hint shows, or null until the pull is at least [HINT_FROM] long so a graze of the edge stays quiet. */
    public val state: ChapterPullState?
        get() {
            val way = direction ?: return null
            if (kotlin.math.abs(pulled) < HINT_FROM) return null
            val progress = if (threshold <= 0) 0.0 else (kotlin.math.abs(pulled) / threshold).coerceIn(0.0, 1.0)
            return ChapterPullState(way, progress, armed != null)
        }

    /** A new drag begins. */
    public fun start() {
        pulled = 0.0
        fired = false
    }

    /** Adds overscroll distance. */
    public fun add(overscroll: Double) {
        pulled += overscroll
    }

    /** Sets the distance outright. */
    public fun set(distance: Double) {
        pulled = distance
    }

    /** The finger lifted: the direction to open, once, or null. */
    public fun release(): PullDirection? {
        val direction = armed
        if (direction != null) fired = true
        pulled = 0.0
        return direction
    }

    /** The hint text and label rules. */
    public companion object {
        /** A pull shows nothing until it is at least this far in dp or points. */
        public const val HINT_FROM: Double = 16.0

        /**
         * Whether a pull that just reached its threshold gives one haptic tick: the setting is on, the device can tick, and the
         * finger is on glass (a touch or a pen, not a mouse or a trackpad). The renderer asks when [PullToChange.armed] first
         * turns non null; nothing else about the tick is shared.
         */
        public fun ticks(
            enabled: Boolean,
            hapticsAvailable: Boolean,
            touch: Boolean,
        ): Boolean = enabled && hapticsAvailable && touch

        /** "Pull for Chapter 31", then "Release for Chapter 31" once armed. A null [chapterLabel] reads "next chapter" or "previous chapter". */
        public fun text(
            state: ChapterPullState,
            chapterLabel: String?,
        ): String {
            val target = chapterLabel ?: if (state.direction == PullDirection.Next) "next chapter" else "previous chapter"
            return if (state.armed) "Release for $target" else "Pull for $target"
        }

        /** The small line over the chapter name: "Next chapter" or "Previous chapter", and "Release to open" once armed. */
        public fun caption(state: ChapterPullState): String =
            when {
                state.armed -> "Release to open"
                state.direction == PullDirection.Next -> "Next chapter"
                else -> "Previous chapter"
            }

        /** The chapter name under the caption, or the plain words when the name is not known. */
        public fun title(
            state: ChapterPullState,
            chapterLabel: String?,
        ): String =
            chapterLabel?.takeIf { it.isNotEmpty() } ?: if (state.direction == PullDirection.Next) "Next chapter" else "Previous chapter"

        /** How a chapter reads in the hint: its own name when short, else its number. */
        public fun label(
            name: String,
            number: Double,
            index: Int,
        ): String {
            val trimmed = name.trim()
            if (trimmed.isNotEmpty() && trimmed.length <= SHORT_NAME) return trimmed
            val usable = ChapterNumbers.normalize(number)
            if (usable != null && usable > 0) return "Chapter ${ChapterNumbers.format(usable)}"
            return trimmed.ifEmpty { "Chapter ${index + 1}" }
        }

        private const val SHORT_NAME = 24
    }
}

/**
 * How the pull hint grows, the same on every platform. It starts as a circle ([COLLAPSED] dp or points), opens quickly at first so the
 * first inch of a pull already reads as something growing, and ends as a pill ([EXPANDED]) with the chapter's name in it.
 */
public object PullOrb {
    public const val HEIGHT: Double = 54.0
    public const val COLLAPSED: Double = 54.0
    public const val EXPANDED: Double = 300.0

    /** The width at [progress], 0 to 1. */
    public fun width(progress: Double): Double {
        val p = progress.coerceIn(0.0, 1.0)
        val rest = 1 - p
        return COLLAPSED + (EXPANDED - COLLAPSED) * (1 - rest * rest * rest)
    }

    /** How visible the words are: none while the orb is still a circle, full once it is mostly open. */
    public fun labelOpacity(progress: Double): Double {
        val t = ((progress.coerceIn(0.0, 1.0) - LABEL_FROM) / (LABEL_TO - LABEL_FROM)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    private const val LABEL_FROM = 0.38
    private const val LABEL_TO = 0.82
}
