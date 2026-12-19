package moe.boundless.kmp.player.logic

import kotlin.math.abs

/**
 * When the player tells the history where it is. The history wants a report at least every five seconds while playing and at once on
 * a pause, a play and a seek; this sends one a second while playing, one on every change, and one when the place moved while paused.
 * Pure, so a test pins it.
 */
internal class ProgressCadence {
    private var lastAtMs = NEVER
    private var lastPosition = 0
    private var lastPlaying = false

    /** Whether a report is due for [positionSeconds] and [playing] at [nowMs]. The report is then taken as sent. */
    fun due(
        positionSeconds: Int,
        playing: Boolean,
        nowMs: Long,
    ): Boolean {
        val send = isDue(positionSeconds, playing, nowMs)
        if (send) sent(positionSeconds, playing, nowMs)
        return send
    }

    /** Takes a report sent outside [due] (a pause, a seek, a leave) as the last one. */
    fun sent(
        positionSeconds: Int,
        playing: Boolean,
        nowMs: Long,
    ) {
        lastAtMs = nowMs
        lastPosition = positionSeconds
        lastPlaying = playing
    }

    /** Forgets the last report: the next one is always due. For a new episode. */
    fun reset() {
        lastAtMs = NEVER
    }

    private fun isDue(
        positionSeconds: Int,
        playing: Boolean,
        nowMs: Long,
    ): Boolean {
        if (lastAtMs == NEVER || playing != lastPlaying) return true
        if (!playing) return positionSeconds != lastPosition
        val elapsed = nowMs - lastAtMs
        if (elapsed >= INTERVAL_MS) return true
        val expected = lastPosition + (elapsed / MS_PER_SECOND).toInt()
        return abs(positionSeconds - expected) > SEEK_SECONDS
    }

    companion object {
        /** The longest the history waits for a report while playing. */
        const val INTERVAL_MS = 1_000L

        /** A place this far from where playing would have put it is a seek. */
        const val SEEK_SECONDS = 2

        private const val NEVER = Long.MIN_VALUE
        private const val MS_PER_SECOND = 1000L
    }
}
