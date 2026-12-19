package moe.boundless.feature.reader.rules

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NetworkPolicy
import moe.boundless.feature.reader.platform.NetworkClassSource

/**
 * Decides whether the reader may fetch pages nobody is looking at yet, and keeps those background fetches to a few at a time
 * (ported from `ReaderPreloadGate`). The page on screen never goes through here. A warm is dropped while its [NetworkGate]
 * disallows the connection, a key already queued or running is ignored, a job that fails or outlasts its timeout frees its slot
 * as if it had never run, and [clearQueued] forgets what has not started.
 *
 * Not thread safe: use it from one lane, the holder's, with a [scope] whose dispatcher is that lane.
 */
internal class PreloadGate(
    private val scope: CoroutineScope,
    private val network: NetworkClassSource,
    private val maxInFlight: () -> Int,
    private val jobTimeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
    private class Pending(
        val gate: NetworkGate,
        val key: String,
        val run: suspend () -> Unit,
    )

    private val queue = ArrayDeque<Pending>()
    private val known = HashSet<String>()
    private var running = 0
    private var following: Job? = null

    /** Background fetches running now. */
    val inFlight: Int get() = running

    /** Background fetches waiting for a slot. */
    val queued: Int get() = queue.size

    /** Synchronous, so a page turn never waits on it. */
    fun allows(gate: NetworkGate): Boolean = NetworkPolicy.allows(gate, network.current)

    /** Reads the connection and starts following changes. Only worth calling for a policy other than Always; a second call does nothing. */
    fun start() {
        if (following != null) return
        following =
            scope.launch {
                launch { network.changes.collect { dropDisallowed() } }
                network.refresh()
                dropDisallowed()
            }
    }

    /** Runs [job] when [gate] allows it, at most [maxInFlight] at a time. A [key] that is already queued or running is ignored. */
    fun warm(
        gate: NetworkGate,
        key: String,
        job: suspend () -> Unit,
    ) {
        if (!allows(gate) || !known.add(key)) return
        queue.addLast(Pending(gate, key, job))
        pump()
    }

    /** Forgets the jobs that have not started, for a reader that is closing or a chapter that changed. */
    fun clearQueued() {
        for (pending in queue) known.remove(pending.key)
        queue.clear()
    }

    /** Stops following the connection and forgets the queue. Running jobs finish or time out. */
    fun close() {
        following?.cancel()
        following = null
        clearQueued()
    }

    private fun dropDisallowed() {
        val keep = ArrayDeque<Pending>()
        for (pending in queue) {
            if (allows(pending.gate)) keep.addLast(pending) else known.remove(pending.key)
        }
        queue.clear()
        queue.addAll(keep)
    }

    private fun pump() {
        while (running < maxInFlight() && queue.isNotEmpty()) {
            val pending = queue.removeAt(0)
            if (!allows(pending.gate)) {
                known.remove(pending.key)
                continue
            }
            running++
            scope.launch { run(pending) }
        }
    }

    private suspend fun run(pending: Pending) {
        try {
            withTimeoutOrNull(jobTimeoutMillis) { pending.run() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            // A failed warm is the same as one that never ran.
        } finally {
            running--
            known.remove(pending.key)
            pump()
        }
    }

    /** Defaults. */
    companion object {
        /** A warm that outlasts this is abandoned. */
        const val DEFAULT_TIMEOUT_MILLIS: Long = 45_000L
    }
}
