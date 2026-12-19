package moe.boundless.core.webview

import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Cancellable

/** Who asked for a solve, which decides whether the browser may open for the reader. */
public enum class SolveReason {
    /** A source request met a check. The browser opens only when Open the Browser for Me is on. */
    Request,

    /** The reader chose to verify a site. The browser opens. */
    Reader,

    /** Keep Sites Verified renewing a clearance. The browser never opens. */
    Renewal,
}

/** A site that answered a request with a security check, and the identity the check must be solved under. */
public data class ChallengeRequest(
    /** The page to open. For a request that was not a bodyless GET this is the site root, because a navigation cannot carry a body. */
    val url: String,
    /** Scheme, host and port of the site, such as `https://example.com`. Clearance is per origin. */
    val origin: String,
    /**
     * The user agent to browse as. Always the device web view's own agent, whatever agent the source named, so the
     * clearance cookie is honoured by the plain requests that reuse it. For a site already known to need a web view for
     * every page, the agent of its saved session.
     */
    val userAgent: String,
    /** Who asked. The solver settles [mayOpenBrowser] from it, so a host only reads that. */
    val reason: SolveReason = SolveReason.Request,
    /**
     * Whether the host may show the reader a browser when the check needs a person. False means the attempt stays
     * invisible and ends with [ChallengeResult.needsPerson] instead of opening anything.
     */
    val mayOpenBrowser: Boolean = true,
)

/** How a solve ended. */
public data class ChallengeResult(
    /** True when the check cleared. False when it timed out, could not load, or the reader dismissed it. */
    val solved: Boolean,
    /** The page the browser ended on for [ChallengeRequest.url], so a GET that was challenged can be answered from it. */
    val html: String? = null,
    /** `name=value; name=value` for every cookie the browser holds for the origin. */
    val cookieHeader: String? = null,
    /** The user agent the browser really used (`navigator.userAgent`). */
    val userAgent: String? = null,
    /** When the `cf_clearance` cookie expires, in epoch milliseconds, if the browser said. */
    val cookieExpiresAtEpochMillis: Long? = null,
    /** True when the check was still showing at the end and only a person could finish it: it needed one, or the reader closed the browser. */
    val needsPerson: Boolean = false,
)

/** Receives the end of a solve, once, on any thread. */
public fun interface ChallengeCallback {
    public fun onResult(result: ChallengeResult)
}

/**
 * Clears Cloudflare security checks. Callers in Kotlin use [solve] and never need to know whether a hidden browser or
 * a visible sheet did the work. The shared implementation queues requests, lets one solve serve every waiter, and
 * hands one at a time to the [WebViewHost].
 */
public interface ChallengeSolver {
    /**
     * The origins with a check being solved or waiting for its turn, empty when idle. Background work such as cover
     * backfill and library migration watches this to hold back requests to a site that has a check open.
     */
    public val pendingOrigins: StateFlow<Set<String>>

    /**
     * Starts a solve for [request]. [callback] is called exactly once, even if the host never answers (it times out).
     * Cancelling the returned handle withdraws this waiter without calling [callback]; the browser keeps working only
     * if another waiter still needs the same page.
     */
    public fun solve(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable
}
