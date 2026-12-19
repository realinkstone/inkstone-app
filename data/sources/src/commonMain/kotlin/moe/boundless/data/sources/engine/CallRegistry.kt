package moe.boundless.data.sources.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** How a source call ended inside the script, as the `settle` message says it. Trusted for nothing but its text. */
internal sealed interface CallSettlement {
    /** The call resolved. [json] is `JSON.stringify` of the result, or null when that was `undefined`. */
    data class Returned(
        val json: String?,
    ) : CallSettlement

    /** The call threw or rejected. [kind] and [origin] are the script's claim, to be checked before anyone acts on them. */
    data class Threw(
        val message: String,
        val stack: String?,
        val kind: String?,
        val origin: String?,
    ) : CallSettlement

    /** The engine gave up on the runtime under this call: a script it cannot stop kept it busy. The call fails as a timeout. */
    data object Abandoned : CallSettlement

    companion object {
        /** Reads a `settle` payload. A field of the wrong type is as good as absent. */
        fun from(payload: JsonObject): CallSettlement =
            if (payload.flagOrNull("ok") == true) {
                Returned(payload.textOrNull("json"))
            } else {
                Threw(
                    message = payload.textOrNull("message") ?: "The source failed.",
                    stack = payload.textOrNull("stack"),
                    kind = payload.textOrNull("kind"),
                    origin = payload.textOrNull("origin"),
                )
            }
    }
}

/**
 * The calls one engine has in flight, and whether it is closing. It decides the three things the design asks of
 * `close`: a closing engine admits no new call, the runtime is released only when the last call has ended, and it is
 * released exactly once. Every method is short and none calls out while holding the lock.
 */
internal class CallRegistry {
    /** A call that was let in. [result] completes when its `settle` message is read. */
    class Admission(
        val id: Long,
        val result: CompletableDeferred<CallSettlement>,
    )

    private val lock = Mutex()
    private val pending = mutableMapOf<Long, CompletableDeferred<CallSettlement>>()
    private var nextId = 1L
    private var inFlight = 0
    private var closing = false
    private var released = false

    /** A slot for a new call, or null once the engine is closing. */
    suspend fun admit(): Admission? =
        lock.withLock {
            if (closing) return@withLock null
            val admission = Admission(nextId, CompletableDeferred())
            nextId += 1
            pending[admission.id] = admission.result
            inFlight += 1
            admission
        }

    /** Hands a call its result. A call nobody waits on any more (cancelled, timed out, ended) drops it. */
    suspend fun settle(
        id: Long,
        settlement: CallSettlement,
    ) {
        val waiting = lock.withLock { pending[id] }
        waiting?.complete(settlement)
    }

    /** Fails every call in flight with [settlement]. For a runaway script, whose calls can no longer settle. */
    suspend fun failAll(settlement: CallSettlement) {
        val waiting = lock.withLock { pending.values.toList() }
        for (call in waiting) call.complete(settlement)
    }

    /** Ends a call, however it ended. True when it was the last call of a closing engine: the caller must release it. */
    suspend fun finish(id: Long): Boolean =
        lock.withLock {
            pending.remove(id)
            inFlight -= 1
            takeRelease()
        }

    /** Stops new calls. True when none is in flight and the engine was not released yet: the caller must release it. */
    suspend fun requestClose(): Boolean =
        lock.withLock {
            closing = true
            takeRelease()
        }

    suspend fun isClosing(): Boolean = lock.withLock { closing }

    /** Calls in flight now. */
    suspend fun inFlightCount(): Int = lock.withLock { inFlight }

    private fun takeRelease(): Boolean {
        if (!closing || inFlight > 0 || released) return false
        released = true
        return true
    }
}
