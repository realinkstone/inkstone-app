package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.suspendCancellableCoroutine
import moe.boundless.core.common.Outcome
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.SolveReason
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.coroutines.resume
import kotlin.time.Clock

/** Where one site stands, as the Security Checks page shows it. */
public enum class CheckPhase {
    /** A check is being cleared now or waits for its turn. */
    Checking,

    /** Only the reader can finish it: the browser opens when they choose. */
    NeedsYou,

    /** It ran and could not finish. The app tries again later. */
    Failed,

    /** The site's clearance or login is saved and good. */
    Verified,
}

/**
 * One site on the Security Checks page. [untilEpochMillis] is when a verified site's clearance runs out, or when a site that
 * needs the reader or failed is tried again.
 */
public data class SiteCheck(
    val origin: String,
    val host: String,
    val phase: CheckPhase,
    val sinceEpochMillis: Long,
    val untilEpochMillis: Long?,
)

/** What the Security Checks page reads and does, without seeing the session store or the solver. */
public interface SecurityChecks {
    /** Every site with something to say, those that need the reader first. Emits again on every change. */
    public val sites: Flow<List<SiteCheck>>

    /** Opens the browser for [origin] and waits for the reader to finish. True when the check cleared. */
    public suspend fun verify(origin: String): Boolean

    /** Forgets the saved check cookies of [origin]. The site may ask again. */
    public suspend fun forget(origin: String): Outcome<Unit>

    /** Forgets which sites need the reader or failed, so each is tried again. Saved clearances are kept. */
    public suspend fun resetMemory()
}

internal class DefaultSecurityChecks(
    private val sessions: ChallengeSessionStore,
    private val board: SecurityStatusBoard,
    private val solver: ChallengeSolver,
    private val webView: WebViewHostRegistry,
    private val autoOpen: Flow<Boolean>,
    private val clock: Clock,
) : SecurityChecks {
    override val sites: Flow<List<SiteCheck>> =
        combine(sessions.observeAll(), board.all, solver.pendingOrigins, autoOpen) { saved, standings, checking, open ->
            val now = clock.now().toEpochMilliseconds()
            val rows = linkedMapOf<String, SiteCheck>()
            saved.filterNot { it.isExpired(now) }.forEach { rows[it.origin] = verified(it) }
            standings.forEach { (origin, standing) -> rows[origin] = held(origin, standing, open) }
            checking.forEach { origin -> rows[origin] = SiteCheck(origin, hostOfOrigin(origin), CheckPhase.Checking, now, null) }
            rows.values.sortedWith(compareBy({ rank(it.phase) }, { it.host }))
        }

    override suspend fun verify(origin: String): Boolean =
        suspendCancellableCoroutine { continuation ->
            val request =
                ChallengeRequest(
                    url = "$origin/",
                    origin = origin,
                    userAgent = webView.host.userAgent,
                    reason = SolveReason.Reader,
                )
            val handle = solver.solve(request) { result -> if (continuation.isActive) continuation.resume(result.solved) }
            continuation.invokeOnCancellation { handle.cancel() }
        }

    override suspend fun forget(origin: String): Outcome<Unit> {
        board.clear(origin)
        return sessions.invalidate(origin)
    }

    override suspend fun resetMemory() = board.reset()

    private fun verified(session: ChallengeSession) =
        SiteCheck(
            session.origin,
            hostOfOrigin(session.origin),
            CheckPhase.Verified,
            session.solvedAtEpochMillis,
            session.expiresAtEpochMillis,
        )

    private fun held(
        origin: String,
        standing: Standing,
        open: Boolean,
    ) = SiteCheck(
        origin = origin,
        host = hostOfOrigin(origin),
        phase = if (standing.setback == Setback.NeedsYou) CheckPhase.NeedsYou else CheckPhase.Failed,
        sinceEpochMillis = standing.sinceEpochMillis,
        untilEpochMillis = board.retryAtEpochMillis(standing, open),
    )

    /** Needs the reader, then checking, then failed, then verified. */
    private fun rank(phase: CheckPhase): Int =
        when (phase) {
            CheckPhase.NeedsYou -> 0
            CheckPhase.Checking -> 1
            CheckPhase.Failed -> 2
            CheckPhase.Verified -> 3
        }
}
