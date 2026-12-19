package moe.boundless.feature.library.update

import moe.boundless.core.model.library.UpdateCandidate

/**
 * One source's share of a check: the titles still to ask in the order they were checked longest ago, and what the run knows
 * of how that source is doing. Only the run's coordinator touches a lane, so nothing here is synchronized.
 */
internal class UpdateLane(
    val sourceId: String,
    private val titles: List<UpdateCandidate>,
) {
    private var next: Int = 0

    // Titles the source throttled, asked once more after the lane's other titles.
    private val again = ArrayDeque<UpdateCandidate>()

    /**
     * False until a title of this source has loaded the engine: only then is its rate limit known. It is a flag and not the
     * client, because a client from before an eviction fails on its next call, so every title asks the runtime again.
     */
    var loaded: Boolean = false
    var active: Int = 0
    var consecutiveFailures: Int = 0
    var tripped: Boolean = false
    var attempted: Int = 0
    var failed: Int = 0
    var elapsedMs: Long = 0L

    val hasQueued: Boolean get() = next < titles.size || again.isNotEmpty()

    /** Takes the next title to ask: the plan's titles in order, then those put back. */
    fun take(): UpdateCandidate = if (next < titles.size) titles[next++] else again.removeFirst()

    /** Puts back a title its source answered with a throttle reply, to be asked once more after the others. */
    fun putBack(title: UpdateCandidate) {
        again.addLast(title)
    }

    /** Drops every title not yet taken, for a source that stopped answering. Returns how many. */
    fun cutRest(): Int {
        val cut = titles.size - next + again.size
        next = titles.size
        again.clear()
        return cut
    }
}
