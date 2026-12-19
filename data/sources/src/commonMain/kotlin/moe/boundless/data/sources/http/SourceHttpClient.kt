package moe.boundless.data.sources.http

import moe.boundless.core.common.Outcome

/** Whether a response may be kept for the next identical request. */
internal enum class CachePolicy {
    /** Serve a fresh enough copy, and keep a successful reply. */
    Default,

    /** Still read an existing copy, but keep nothing: for floods of one-off requests such as library migration. */
    NoStore,
}

/** One request a source made, after the engine has checked the host and made the body text. */
internal data class SourceRequest(
    /** Upper case verb. */
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val cache: CachePolicy = CachePolicy.Default,
) {
    /** Filled in by the client as the request goes, for whoever sent it. It is no part of what the request is, so not of its equality. */
    var trace: RequestTrace? = null
}

/**
 * What one request spent its time on. A request runs in one coroutine from its start to its end, and its sender reads this only
 * after that, so the fields need no lock.
 */
internal class RequestTrace {
    /** Waiting for one of the site's six slots. */
    var gateMillis: Long = 0

    /** Inside the transport, every send of the request together. */
    var networkMillis: Long = 0

    /** Waiting for a security check to be cleared. */
    var checkMillis: Long = 0
}

/**
 * The answer a source's script receives as `{status, headers, data}`. [body] is text. A response that is not text
 * (an image) is decoded as ISO-8859-1 so every byte survives as one character, which is what the script's
 * `App.descrambleImage` expects. See the design document, "Text and binary bodies".
 */
internal data class SourceResponse(
    val status: Int,
    /** Lower case names, comma-joined when repeated. */
    val headers: Map<String, String>,
    val body: String,
) {
    val isSuccess: Boolean get() = status in 200..299
}

/**
 * The one network path every source request goes through, so a Cloudflare check is solved once per site and not once
 * per request. In order, each request: reads the response cache, waits for a slot under the per-site cap of six, takes
 * the browser identity (the user agent and cookies a solved check was issued to), sends, and on a challenge asks the
 * [moe.boundless.core.webview.ChallengeSolver] and tries again once.
 *
 * Only a bodyless GET is cached, for 90 seconds, and only on success. The cache is keyed by the URL **and the request
 * headers** (names lower cased, sorted), so two sources, or two `Authorization` values on one URL, never share an entry.
 * Concurrent identical GETs are not merged into one request. A non-2xx status is still a [Outcome.Success]: the source
 * decides what it means.
 *
 * Failures: [moe.boundless.core.common.AppError.Network] when no response came, and
 * [moe.boundless.core.common.AppError.Challenge] (carrying the site's origin) in every case a security check stands in
 * the way: it could not be cleared, it was still there after clearing, the site is inside its 20 second cooldown after a
 * failure, or a site that needs a web view for every page was asked for anything but a plain GET.
 */
internal interface SourceHttpClient {
    suspend fun send(request: SourceRequest): Outcome<SourceResponse>

    /** Forgets every cached response, for a reader's own refresh gesture. Saved sessions are not touched. */
    fun invalidateAll()
}
