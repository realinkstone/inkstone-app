package moe.boundless.data.sources.http

import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.decodeResponseText
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.time.Clock
import kotlin.time.TimeSource

private const val ONLY_HTTP = "Only http and https addresses can be requested."

/**
 * The single network path a source's requests go through, so a Cloudflare check is solved once per site and not once per
 * request. Port of the Flutter `SourceHttpClient`, request by request, in this order:
 *
 * 1. a bodyless GET reads the response cache;
 * 2. a site inside its cooldown after a failed check fails at once;
 * 3. the browser identity is taken: the saved session's agent and cookies, else the source's agent, else the device's;
 * 4. a site known to need a web view for every page skips the doomed plain request;
 * 5. else the request waits for one of 6 slots on its origin and is sent;
 * 6. a 403 or 503 that looks like Cloudflare's check goes to the solver, which always runs as the device's own browser;
 * 7. the request is retried once with the identity the solve produced, and the site is classified on the way;
 * 8. a success is cached.
 *
 * Every refusal to get past a check is an [AppError.Challenge] carrying the site's origin, and no response at all is an
 * [AppError.Network]. A response with an error status is a success here: the source decides what it means.
 */
internal class DefaultSourceHttpClient(
    private val transport: HttpTransport,
    private val sessions: ChallengeSessionStore,
    private val solver: ChallengeSolver,
    private val webView: WebViewHostRegistry,
    private val errorLog: ErrorLog,
    clock: Clock,
) : SourceHttpClient {
    internal val cache = ResponseCache(clock)
    private val gate = OriginGate()
    private val cooldowns = ChallengeCooldowns(clock)

    /** One request with the parts of its address every step needs. */
    private class Call(
        val method: String,
        val request: SourceRequest,
        val origin: String,
        val host: String,
    ) {
        /** A navigation is all a web view can do, so only a bodyless GET can be answered by one. */
        val isPlainGet: Boolean get() = method == "GET" && request.body == null
    }

    override suspend fun send(request: SourceRequest): Outcome<SourceResponse> {
        val method = request.method.uppercase()
        val cacheKey = if (method == "GET" && request.body == null) responseCacheKey(request.url, request.headers) else null
        if (cacheKey != null) cache.get(cacheKey)?.let { return Outcome.Success(it) }
        val outcome = sendUncached(method, request)
        val keep = cacheKey != null && request.cache == CachePolicy.Default
        if (keep && outcome is Outcome.Success && outcome.value.isSuccess) cache.put(cacheKey, outcome.value)
        return outcome
    }

    override fun invalidateAll() = cache.invalidateAll()

    private suspend fun sendUncached(
        method: String,
        request: SourceRequest,
    ): Outcome<SourceResponse> {
        val site = parseWebUrl(request.url) ?: return Outcome.Failure(AppError.Blocked(ONLY_HTTP))
        val call = Call(method, request, site.origin, site.host)
        if (cooldowns.isActive(call.origin)) return challenge(call, cooldownMessage(call.host))
        val session = sessions.sessionFor(call.origin)
        if (session?.mode == ChallengeMode.WebviewPassthrough) return viaWebViewOnly(call, session)

        val first = rawSend(call, session)
        if (first !is Outcome.Success || !looksLikeChallenge(first.value)) {
            if (first is Outcome.Success) cooldowns.clear(call.origin)
            return first
        }
        return solveThenRetry(call)
    }

    /**
     * A site known to bind clearance to more than a cookie: the plain request is doomed, so the page is loaded in the web
     * view, under the saved session's agent. Only a GET can be served so, since a web view load is a navigation and not a way
     * to carry a method and a body. A write gets a clear refusal and not a silently wrong GET.
     */
    private suspend fun viaWebViewOnly(
        call: Call,
        session: ChallengeSession,
    ): Outcome<SourceResponse> {
        if (!call.isPlainGet) {
            return challenge(
                call,
                "${call.host} requires a full browser session for every request; only a plain GET can be served that way.",
            )
        }
        val userAgent = session.userAgent.ifBlank { webView.host.userAgent }
        val result = timedSolve(call, ChallengeRequest(call.request.url, call.origin, userAgent))
        val html = result.html
        if (!result.solved || html == null) {
            cooldowns.start(call.origin)
            return challenge(call, "Could not load ${call.host}.")
        }
        cooldowns.clear(call.origin)
        return Outcome.Success(SourceResponse(status = 200, headers = emptyMap(), body = html))
    }

    private suspend fun solveThenRetry(call: Call): Outcome<SourceResponse> {
        // A navigation carries no method and no body, so any other request is solved against the site's root. The clearance
        // cookie covers the whole zone, so the retry below still gets through.
        val solveUrl = if (call.isPlainGet) call.request.url else call.origin
        // Always the device's own browser, whatever the source names: most sources name iPhone Safari, and a Chromium web
        // view claiming to be Safari is a contradiction Cloudflare escalates. The retry then carries the new session's agent.
        val epoch = sessions.epoch
        val result = timedSolve(call, ChallengeRequest(solveUrl, call.origin, webView.host.userAgent))
        if (!result.solved) {
            cooldowns.start(call.origin)
            return challenge(call, "Could not get past ${call.host}'s Cloudflare check.")
        }
        // The solver saves the session it learned before it answers anyone, so it is already in the store.
        val session = sessions.sessionFor(call.origin)
        val html = result.html
        if (call.isPlainGet && html != null) return classifyAndAnswer(call, session, html, epoch)

        val retry = rawSend(call, session)
        if (retry !is Outcome.Success) return retry
        if (looksLikeChallenge(retry.value)) {
            cooldowns.start(call.origin)
            return challenge(call, "Still challenged after solving ${call.host}'s check.")
        }
        cooldowns.clear(call.origin)
        return retry
    }

    /**
     * Finds out once whether a site's clearance carries over to a plain request (a cookie bridge, the common case) or
     * only a web view load gets through (passthrough), and keeps the answer so every later request goes the right way
     * without rediscovering it. The first answer is the plain retry when it works, else the browser's own page.
     */
    private suspend fun classifyAndAnswer(
        call: Call,
        session: ChallengeSession?,
        browserHtml: String,
        epoch: Long,
    ): Outcome<SourceResponse> {
        if (session != null) {
            val retry = rawSend(call, session)
            if (retry !is Outcome.Success) return retry
            if (!looksLikeChallenge(retry.value)) {
                keep(call, session.copy(mode = ChallengeMode.CookieBridge), epoch)
                cooldowns.clear(call.origin)
                return retry
            }
            keep(call, session.copy(mode = ChallengeMode.WebviewPassthrough), epoch)
        }
        return Outcome.Success(SourceResponse(status = 200, headers = emptyMap(), body = browserHtml))
    }

    /** A store that refuses the save still holds the session in memory, so this run works and the next launch asks again. */
    private suspend fun keep(
        call: Call,
        session: ChallengeSession,
        epoch: Long,
    ) {
        val saved = sessions.saveIfCurrent(session, epoch)
        if (saved is Outcome.Failure) {
            errorLog.record("Could not keep the ${call.host} session: ${saved.error.message}", LogLevel.Warning)
        }
    }

    /** The solve, with the time it took (the queue before it included) kept on the request's trace. */
    private suspend fun timedSolve(
        call: Call,
        request: ChallengeRequest,
    ): ChallengeResult {
        val began = TimeSource.Monotonic.markNow()
        try {
            return solver.solveAndWait(request)
        } finally {
            call.request.trace?.let { it.checkMillis += began.elapsedNow().inWholeMilliseconds }
        }
    }

    private suspend fun rawSend(
        call: Call,
        session: ChallengeSession?,
    ): Outcome<SourceResponse> {
        val headers = withBrowserIdentity(call.request.headers, session, webView.host.userAgent)
        val trace = call.request.trace
        val queued = TimeSource.Monotonic.markNow()
        val sent =
            gate.run(call.origin) {
                val admitted = TimeSource.Monotonic.markNow()
                trace?.let { it.gateMillis += queued.elapsedNow().inWholeMilliseconds }
                try {
                    transport.execute(
                        TransportRequest(
                            method = call.method,
                            url = call.request.url,
                            headers = headers,
                            body = call.request.body,
                            timeoutMillis = SourceLimits.httpRequest.inWholeMilliseconds,
                            // A source reads pages, and a search sent as a POST is still a read: a browser sends such a request again too.
                            repeatable = true,
                            maxBodyBytes = SourceLimits.MAX_RESPONSE_BYTES,
                        ),
                    )
                } finally {
                    trace?.let { it.networkMillis += admitted.elapsedNow().inWholeMilliseconds }
                }
            }
        return when (sent) {
            is Outcome.Failure -> {
                Outcome.Failure(AppError.Network("Could not reach ${call.host}: ${sent.error.message}"))
            }

            is Outcome.Success -> {
                val answer = sent.value
                val text = decodeResponseText(answer.headers["content-type"], answer.body)
                Outcome.Success(SourceResponse(answer.status, answer.headers, text))
            }
        }
    }

    private fun challenge(
        call: Call,
        message: String,
    ): Outcome<SourceResponse> = Outcome.Failure(AppError.Challenge(call.origin, message))

    private fun cooldownMessage(host: String): String =
        "$host just failed its Cloudflare check; waiting a moment before trying again rather than repeating a solve that just failed."
}
