package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver

/** A solver that keeps what it was asked and answers when the test says. */
internal class RecordingSolver : ChallengeSolver {
    val requests = mutableListOf<ChallengeRequest>()
    val cancelled = mutableListOf<ChallengeRequest>()
    private val callbacks = mutableListOf<ChallengeCallback>()
    private val origins = MutableStateFlow<Set<String>>(emptySet())

    override val pendingOrigins: StateFlow<Set<String>> = origins

    override fun solve(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        requests += request
        callbacks += callback
        return Cancellable { cancelled += request }
    }

    /** Sites the coordinator says it has a waiter for. */
    fun pending(vararg sites: String) {
        origins.value = sites.toSet()
    }

    fun answer(
        index: Int,
        result: ChallengeResult,
    ) = callbacks[index].onResult(result)
}
