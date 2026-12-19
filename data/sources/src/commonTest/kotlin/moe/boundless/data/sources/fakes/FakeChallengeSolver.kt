package moe.boundless.data.sources.fakes

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver

/** A [ChallengeSolver] that answers at once with [result] and records each request. The default is "not solved". */
internal class FakeChallengeSolver(
    var result: ChallengeResult = ChallengeResult(solved = false),
) : ChallengeSolver {
    val requests = mutableListOf<ChallengeRequest>()

    /** Set by a test to play the part of a coordinator with checks open. */
    override val pendingOrigins: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())

    override fun solve(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        requests += request
        callback.onResult(result)
        return Cancellable { }
    }
}
