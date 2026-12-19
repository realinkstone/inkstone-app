package moe.boundless.core.model.video

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The numbers playback is judged by, in one place so the history, the Continue rails, the series page and the player all agree.
 * Pure.
 */
public object PlaybackRules {
    /** An episode counts as watched once this share of it has played. */
    public const val WATCHED_FRACTION: Double = 0.9

    /** The last stretch that counts as the credits: fewer seconds than this left marks the episode watched, once [TAIL_MIN_FRACTION] has played. */
    public const val TAIL_SECONDS: Int = 90

    /** The credits rule never marks an episode from its first three quarters, so a two minute clip is not watched from its start. */
    public const val TAIL_MIN_FRACTION: Double = 0.75

    /** A length below this is a player still loading, not an episode: only a finish marks it. */
    public const val MIN_MARKABLE_SECONDS: Int = 30

    /** The soonest the history is written again while playing. */
    public const val WRITE_INTERVAL_MILLIS: Long = 5_000L

    /** A position that moved less than this since the last write is not written again. */
    public const val MIN_POSITION_STEP_SECONDS: Int = 1

    /** A position that differs from where playing would have put it by more than this is a seek. */
    public const val SEEK_JUMP_SECONDS: Int = 10

    /** How far before the saved place a resume starts, so the viewer hears the sentence they stopped in. */
    public const val REWIND_SECONDS: Int = 3

    /** A saved place before this share of the episode is not worth resuming. */
    public const val RESUME_MIN_FRACTION: Double = 0.02

    /** A saved place past this share starts over, unless a long film still has more than [RESUME_MIN_REMAINING_SECONDS] left. */
    public const val RESUME_MAX_FRACTION: Double = 0.95

    /** What a long film must still have left past [RESUME_MAX_FRACTION] to be resumed. */
    public const val RESUME_MIN_REMAINING_SECONDS: Int = 60

    /** With no length known at all, a saved place under this many seconds is not resumed. */
    public const val UNKNOWN_LENGTH_MIN_SECONDS: Int = 10

    /** The longest gap between two reports that still counts as playing time. A longer one is the app having been suspended. */
    public const val MAX_PLAYING_GAP_MILLIS: Long = 15_000L

    /** How often counted playing time is written to the history while an episode plays. */
    public const val TIME_FLUSH_MILLIS: Long = 2 * 60 * 1000L

    /** [position] over [duration] from 0 to 1, or 0 while the length is unknown. */
    public fun fraction(
        positionSeconds: Int,
        durationSeconds: Int,
    ): Double = if (durationSeconds <= 0) 0.0 else (positionSeconds.toDouble() / durationSeconds).coerceIn(0.0, 1.0)

    /** Seconds left, or null while the length is unknown. */
    public fun remainingSeconds(
        positionSeconds: Int?,
        durationSeconds: Int?,
    ): Int? {
        if (positionSeconds == null || durationSeconds == null || durationSeconds <= 0) return null
        return (durationSeconds - positionSeconds).coerceIn(0, durationSeconds)
    }

    /**
     * Whether playing up to [positionSeconds] of [durationSeconds] makes the episode watched: 90 percent of it, or the credits (fewer
     * than 90 seconds left, after three quarters). Never for a length that is not yet one.
     */
    public fun reachesWatched(
        positionSeconds: Int,
        durationSeconds: Int,
    ): Boolean {
        if (durationSeconds < MIN_MARKABLE_SECONDS) return false
        val fraction = fraction(positionSeconds, durationSeconds)
        if (fraction >= WATCHED_FRACTION) return true
        return fraction >= TAIL_MIN_FRACTION && durationSeconds - positionSeconds < TAIL_SECONDS
    }

    /**
     * Whether an end of the file at [positionSeconds] of [durationSeconds] is a stream cut short and not an episode played through: the
     * length is one and the place is short of what counts as watched ([reachesWatched]). A length not yet known tells nothing, so it
     * is not early. An engine that reports an end for a stream the server cut (libmpv does) must not finish the episode in the
     * History or start the next one.
     */
    public fun endedEarly(
        positionSeconds: Int,
        durationSeconds: Int,
    ): Boolean = durationSeconds >= MIN_MARKABLE_SECONDS && !reachesWatched(positionSeconds, durationSeconds)

    /**
     * Whether a saved share means the episode was watched through: the watched share, or an episode marked watched that was only
     * touched (opened and left at the start, which a replay does).
     */
    public fun isFinishedPosition(
        fraction: Double,
        markedWatched: Boolean,
    ): Boolean = fraction >= WATCHED_FRACTION || (markedWatched && fraction <= RESUME_MIN_FRACTION)

    /**
     * Where a viewer who comes back to an episode starts, in seconds, or null to start at the beginning. [positionSeconds] is the saved
     * place; without one it is [fraction] of the length (the stored [durationSeconds], else [knownDurationSeconds], which the player
     * learned this time). Between 2 and 95 percent it is that place less three seconds; past 95 percent only a film with more than a
     * minute still to go resumes. A watched episode (fraction 1) starts over.
     */
    public fun resumePoint(
        fraction: Double,
        positionSeconds: Int?,
        durationSeconds: Int?,
        knownDurationSeconds: Int? = null,
    ): Int? {
        if (!fraction.isFinite()) return null
        val length = durationSeconds?.takeIf { it > 0 } ?: knownDurationSeconds?.takeIf { it > 0 }
        val place =
            positionSeconds?.takeIf { it >= 0 } ?: length?.let { (fraction * it).roundToInt() } ?: return null
        // Without any length the place itself is all there is: a place of a few seconds is not worth resuming.
        if (length == null) return (place - REWIND_SECONDS).takeIf { place >= UNKNOWN_LENGTH_MIN_SECONDS }
        val share = place.toDouble() / length
        if (share < RESUME_MIN_FRACTION) return null
        if (share > RESUME_MAX_FRACTION && length - place <= RESUME_MIN_REMAINING_SECONDS) return null
        if (place >= length) return null
        val start = place - REWIND_SECONDS
        return if (start > 0) start else null
    }

    /** "14 min left", "1 h 5 min left", "2 h left", "Less than a minute left", or null for nothing left or an unknown length. */
    public fun remainingText(remainingSeconds: Int?): String? {
        val left = remainingSeconds ?: return null
        if (left <= 0) return null
        if (left < SECONDS_PER_MINUTE) return "Less than a minute left"
        val minutes = ceil(left.toDouble() / SECONDS_PER_MINUTE).toInt()
        if (minutes < MINUTES_PER_HOUR) return "$minutes min left"
        val hours = minutes / MINUTES_PER_HOUR
        val rest = minutes % MINUTES_PER_HOUR
        return if (rest == 0) "$hours h left" else "$hours h $rest min left"
    }

    private const val SECONDS_PER_MINUTE = 60
    private const val MINUTES_PER_HOUR = 60
}
