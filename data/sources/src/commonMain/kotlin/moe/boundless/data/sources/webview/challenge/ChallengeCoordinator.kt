package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.SolveReason
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * The one [ChallengeSolver]: port of the Flutter `ChallengeCoordinator`, which gave the whole app a single pending
 * challenge so N failing requests never stack N solver sheets. It asks the installed `WebViewHost` for one solve at a
 * time, whatever the URL or site, and every other caller joins the queue.
 *
 * A solve that clears answers every waiter of that URL with the page the browser ended on. It then moves to the next
 * queued URL of the same origin first, because the connection that just passed the fingerprint check is still warm, and
 * only then to any other. A solve that does not clear fails every waiter, of every URL.
 *
 * Each waiter gives up after [SourceLimits.challengeSolve], queueing included. When the last waiter of the URL being
 * solved leaves, by timeout or by cancelling its handle, the host is cancelled and the coordinator moves on.
 *
 * A solve that cleared writes the site's [moe.boundless.data.sources.webview.ChallengeSession] before it answers anyone,
 * so the caller that wakes up reads it. When the store refuses (`Storage`) the session still serves this run, so a
 * Warning is recorded and the waiters are answered all the same: the check was cleared, only the next launch asks again.
 *
 * Callers and host callbacks arrive on any thread, so everything goes through one inbox that a single coroutine drains.
 * The waiters and the current solve are touched by that coroutine alone and need no lock. The cookies of a solve go to
 * the session store and nowhere else: a waiter is told only whether it cleared, and the page.
 *
 * Whether the host may open a browser for the reader depends on who asked. A reader who chose to verify a site always gets
 * one, a renewal never does, and a source request gets one only while [autoOpen] (Open the Browser for Me) is on. A check
 * the host could not finish by itself comes back as `needsPerson`, and is remembered on the [board] so the same site is not
 * attempted again, hidden, for a while. A reader who asks for a site while a hidden attempt of it is running is not failed
 * by that attempt's setback: their request is started again with the browser.
 */
internal class ChallengeCoordinator(
    private val sessions: ChallengeSessionStore,
    private val webView: WebViewHostRegistry,
    dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val board: SecurityStatusBoard = SecurityStatusBoard(clock),
    private val autoOpen: Flow<Boolean> = flowOf(true),
) : ChallengeSolver {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val inbox = Channel<Event>(Channel.UNLIMITED)
    private val origins = MutableStateFlow<Set<String>>(emptySet())
    private val waiters = mutableListOf<Waiter>()
    private var current: Solve? = null

    @Volatile
    private var mayAutoOpen = false

    override val pendingOrigins: StateFlow<Set<String>> = origins.asStateFlow()

    init {
        scope.launch { autoOpen.collect { mayAutoOpen = it } }
        scope.launch {
            for (event in inbox) handleSafely(event)
        }
    }

    override fun solve(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        val waiter = Waiter(request, callback)
        inbox.trySend(Event.Join(waiter))
        return Cancellable { inbox.trySend(Event.Leave(waiter)) }
    }

    private class Waiter(
        val request: ChallengeRequest,
        val callback: ChallengeCallback,
    ) {
        var timer: Job? = null
    }

    /** One request handed to the host, whether the host may open the browser for it, and the handle that stops it. */
    private class Solve(
        val request: ChallengeRequest,
        val browserMayOpen: Boolean,
        /** The session store's epoch when the solve began: a solve that finishes after the reader forgot sessions saves nothing. */
        val epoch: Long,
    ) {
        var handle: Cancellable? = null
    }

    private sealed interface Event {
        class Join(
            val waiter: Waiter,
        ) : Event

        class Leave(
            val waiter: Waiter,
        ) : Event

        class Expire(
            val waiter: Waiter,
        ) : Event

        class Finished(
            val solve: Solve,
            val result: ChallengeResult,
        ) : Event
    }

    /** A thrown error must not end the loop, or no check could ever be solved again until the app restarts. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun handleSafely(event: Event) {
        try {
            when (event) {
                is Event.Join -> join(event.waiter)
                is Event.Leave -> leave(event.waiter)
                is Event.Expire -> expire(event.waiter)
                is Event.Finished -> finished(event.solve, event.result)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("The security check queue hit an error: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
        }
    }

    private fun join(waiter: Waiter) {
        val request = waiter.request
        // A site already known to need the reader, or to be failing, is not attempted again, hidden, for a while.
        if (request.reason == SolveReason.Request && board.holds(request.origin, mayAutoOpen)) {
            val needsPerson = board.standingOf(request.origin)?.setback == Setback.NeedsYou
            deliver(waiter, ChallengeResult(solved = false, needsPerson = needsPerson))
            return
        }
        waiters += waiter
        waiter.timer =
            scope.launch {
                delay(if (request.reason == SolveReason.Reader) READER_SOLVE else SourceLimits.challengeSolve)
                inbox.trySend(Event.Expire(waiter))
            }
        publishOrigins()
        if (current == null) begin(waiter.request)
    }

    /** A caller that cancelled wants no answer, so its callback is never called. */
    private fun leave(waiter: Waiter) {
        if (!waiters.remove(waiter)) return
        waiter.timer?.cancel()
        moveOnIfAbandoned(waiter)
    }

    private fun expire(waiter: Waiter) {
        if (!waiters.remove(waiter)) return
        deliver(waiter, ChallengeResult(solved = false))
        moveOnIfAbandoned(waiter)
    }

    /** Nobody waits for the page being solved any more, so the browser stops and the next URL takes its place. */
    private fun moveOnIfAbandoned(gone: Waiter) {
        val solve = current
        publishOrigins()
        if (solve == null || solve.request.url != gone.request.url) return
        if (waiters.any { it.request.url == solve.request.url }) return
        solve.handle?.cancel()
        current = null
        nextAfter(solve.request)?.let(::begin)
    }

    private suspend fun finished(
        solve: Solve,
        result: ChallengeResult,
    ) {
        // A solve that was cancelled or replaced may still report: it belongs to nobody now.
        if (current !== solve) return
        if (!result.solved) {
            failEveryone(solve, result)
            return
        }
        board.clear(solve.request.origin)
        keepSession(solve.request, result, solve.epoch)
        val answer = ChallengeResult(solved = true, html = result.html)
        val served = waiters.filter { it.request.url == solve.request.url }
        waiters.removeAll(served)
        current = null
        publishOrigins()
        served.forEach { deliver(it, answer) }
        nextAfter(solve.request)?.let(::begin)
    }

    /**
     * A solve that did not clear fails every waiter, not only those of its URL, and is remembered on the board. The
     * exception is a reader of that site who asked while the browser was kept closed: the hidden attempt's setback is
     * not their answer, so they are started again with the browser open.
     */
    private fun failEveryone(
        solve: Solve,
        result: ChallengeResult,
    ) {
        val origin = solve.request.origin
        if (result.needsPerson) board.needsYou(origin) else board.failed(origin)
        val readers =
            if (solve.browserMayOpen) {
                emptyList()
            } else {
                waiters.filter { it.request.reason == SolveReason.Reader && it.request.origin == origin }
            }
        val failed = waiters.filterNot { it in readers }
        waiters.removeAll(failed)
        current = null
        publishOrigins()
        failed.forEach { deliver(it, ChallengeResult(solved = false, needsPerson = result.needsPerson)) }
        readers.firstOrNull()?.let { begin(it.request) }
    }

    private suspend fun keepSession(
        request: ChallengeRequest,
        result: ChallengeResult,
        epoch: Long,
    ) {
        val session =
            sessionFromSolve(
                request = request,
                result = result,
                existingMode = sessions.sessionFor(request.origin)?.mode,
                nowEpochMillis = clock.now().toEpochMilliseconds(),
            ) ?: return
        val saved = sessions.saveIfCurrent(session, epoch)
        if (saved is Outcome.Failure) {
            errorLog.record("Could not keep the ${hostOfOrigin(request.origin)} session: ${saved.error.message}", LogLevel.Warning)
        }
    }

    /** The same origin first, since that connection just passed the fingerprint check, else whoever has waited longest. */
    private fun nextAfter(solved: ChallengeRequest): ChallengeRequest? =
        (
            waiters.firstOrNull { it.request.origin == solved.origin }
                ?: waiters.firstOrNull()
        )?.request

    @Suppress("TooGenericExceptionCaught")
    private fun begin(request: ChallengeRequest) {
        val browserMayOpen =
            when (request.reason) {
                SolveReason.Reader -> true
                SolveReason.Renewal -> false
                SolveReason.Request -> mayAutoOpen
            }
        val solve = Solve(request, browserMayOpen, sessions.epoch)
        current = solve
        publishOrigins()
        try {
            solve.handle =
                webView.host.solveChallenge(request.copy(mayOpenBrowser = browserMayOpen)) { result ->
                    inbox.trySend(Event.Finished(solve, result))
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("The web view could not start a security check: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
            inbox.trySend(Event.Finished(solve, ChallengeResult(solved = false)))
        }
    }

    /** One waiter's callback runs once and a callback that throws cannot stop the rest from being answered. */
    @Suppress("TooGenericExceptionCaught")
    private fun deliver(
        waiter: Waiter,
        result: ChallengeResult,
    ) {
        waiter.timer?.cancel()
        try {
            waiter.callback.onResult(result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("A security check callback failed: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
        }
    }

    private fun publishOrigins() {
        origins.value = waiters.mapTo(linkedSetOf()) { it.request.origin }
    }

    private companion object {
        /** A reader finishing a check in the browser may need a while, longer than a source request waits. */
        val READER_SOLVE = 10.minutes
    }
}
