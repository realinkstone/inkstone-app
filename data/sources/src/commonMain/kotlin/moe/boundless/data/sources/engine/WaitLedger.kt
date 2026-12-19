package moe.boundless.data.sources.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Where the host spent time for a source: what its requests waited for and what they took. Requests that overlap add up, so a
 * sum can be longer than the call that made the requests.
 */
internal data class Waits(
    val requests: Int = 0,
    /** Replies that asked the source to slow down (a 429, or a 503 that says when to come back). */
    val throttled: Int = 0,
    /** Inside the transport. */
    val networkMillis: Long = 0,
    /** Waiting for the source's own pace and for the pause after a throttle reply. */
    val laneMillis: Long = 0,
    /** Waiting for one of the six slots of a site. */
    val gateMillis: Long = 0,
    /** Waiting for a security check. */
    val checkMillis: Long = 0,
    /** The source's own script, every evaluate together. */
    val scriptMillis: Long = 0,
) {
    operator fun plus(other: Waits): Waits =
        Waits(
            requests + other.requests,
            throttled + other.throttled,
            networkMillis + other.networkMillis,
            laneMillis + other.laneMillis,
            gateMillis + other.gateMillis,
            checkMillis + other.checkMillis,
            scriptMillis + other.scriptMillis,
        )

    operator fun minus(earlier: Waits): Waits =
        Waits(
            requests - earlier.requests,
            throttled - earlier.throttled,
            networkMillis - earlier.networkMillis,
            laneMillis - earlier.laneMillis,
            gateMillis - earlier.gateMillis,
            checkMillis - earlier.checkMillis,
            scriptMillis - earlier.scriptMillis,
        )
}

/** The running total of one engine's [Waits]. A call takes it before and after, and what it spent is the difference. */
internal class WaitLedger {
    private val state = MutableStateFlow(Waits())

    fun read(): Waits = state.value

    fun add(spent: Waits) = state.update { it + spent }
}
