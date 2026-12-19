package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.SolveReason
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.coroutines.resume
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Keep Sites Verified: while the app runs and the switch is on, a site whose clearance is about to run out is cleared again
 * quietly, so the reader's next request finds a good session and does not wait for a check. Only sites verified recently are
 * renewed, one at a time, and never while the reader or a source request has a check open. A renewal never opens a browser:
 * a site that now needs the reader is only noted on the status board, for the Security Checks page.
 */
public class KeepSitesVerified internal constructor(
    private val sessions: ChallengeSessionStore,
    private val solver: ChallengeSolver,
    private val webView: WebViewHostRegistry,
    private val preferences: NetworkPreferences,
    private val board: SecurityStatusBoard,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    dispatchers: DispatcherProvider,
    /** Whether the app is in front: a renewal pass in the background would open a hidden check nobody is looking at. */
    private val inFront: StateFlow<Boolean> = MutableStateFlow(true),
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private var started = false

    /** Starts the periodic look. Calling it again does nothing. */
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            delay(FIRST_LOOK)
            while (true) {
                lookOnce()
                delay(LOOK_EVERY)
            }
        }
    }

    /** One pass, public to the module's tests: renews what is due and returns how many sites it asked to clear. */
    internal suspend fun lookOnce(): Int {
        if (!inFront.value) return 0
        if (!preferences.current().keepSitesVerified) return 0
        var asked = 0
        for (session in due()) {
            // A check the reader or a source is waiting on comes first, and the renewal waits for the next pass.
            if (solver.pendingOrigins.value.isNotEmpty()) break
            renew(session)
            asked++
        }
        return asked
    }

    private suspend fun due(): List<ChallengeSession> {
        val now = clock.now().toEpochMilliseconds()
        return sessions
            .observeAll()
            .first()
            .filter { session ->
                val expires = session.expiresAtEpochMillis ?: return@filter false
                expires - now <= RENEW_WITHIN.inWholeMilliseconds &&
                    now - session.solvedAtEpochMillis <= RECENT.inWholeMilliseconds &&
                    !board.holds(session.origin, browserMayOpen = false)
            }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun renew(session: ChallengeSession) {
        val host = webView.host
        val agent = if (session.mode == ChallengeMode.WebviewPassthrough) session.userAgent.ifBlank { host.userAgent } else host.userAgent
        val request = ChallengeRequest("${session.origin}/", session.origin, agent, SolveReason.Renewal, mayOpenBrowser = false)
        try {
            suspendCancellableCoroutine { continuation ->
                val handle = solver.solve(request) { if (continuation.isActive) continuation.resume(Unit) }
                continuation.invokeOnCancellation { handle.cancel() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record(
                "Could not renew the ${hostOfOrigin(session.origin)} check: ${failure.message.orEmpty()}".trim(),
                LogLevel.Warning,
            )
        }
    }

    private companion object {
        val FIRST_LOOK: Duration = 45.seconds
        val LOOK_EVERY: Duration = 5.minutes
        val RENEW_WITHIN: Duration = 15.minutes
        val RECENT: Duration = 14.days
    }
}
