package moe.boundless.feature.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import moe.boundless.core.model.presence.HandoffTarget

/**
 * The chapters the owner's other device handed over that reached the app before, or without, a view: a cold start from Handoff, or one
 * that arrives while the app is open. The platform entry point calls [offer], and the shell holder collects [pending] and takes them
 * with [drain], in order. One instance for the app.
 */
public class HandoffRequests {
    private val waiting = MutableStateFlow<List<HandoffTarget>>(emptyList())

    /** The places not yet taken, oldest first. */
    public val pending: StateFlow<List<HandoffTarget>> get() = waiting

    /** Queues a place to open. */
    public fun offer(target: HandoffTarget) {
        waiting.update { it + target }
    }

    /** Takes every queued place, oldest first, and clears the queue in one step. */
    public fun drain(): List<HandoffTarget> = waiting.getAndUpdate { emptyList() }
}
