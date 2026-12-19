package moe.boundless.data.sources.http

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver

/**
 * Asks the solver to clear a check and waits for the one callback it promises. The solver times each waiter out, so this
 * adds no timeout of its own. A caller that is cancelled withdraws its place in the solver's queue.
 */
internal suspend fun ChallengeSolver.solveAndWait(request: ChallengeRequest): ChallengeResult {
    val answer = CompletableDeferred<ChallengeResult>()
    val handle = solve(request) { answer.complete(it) }
    try {
        return answer.await()
    } catch (cancelled: CancellationException) {
        handle.cancel()
        throw cancelled
    }
}
