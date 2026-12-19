package moe.boundless.data.sources

import moe.boundless.core.network.TRANSPORT_MAX_REQUESTS_PER_HOST
import moe.boundless.data.sources.runtime.MAX_LOADED_SOURCE_ENGINES
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Every time budget and size cap of the source engine in one place, because several only make sense together: a call
 * has to outlast two challenge solves, or it times out while queued behind someone else's.
 */
internal object SourceLimits {
    /** How long one caller waits for a Cloudflare check, including the time it queues behind other sites' checks. */
    val challengeSolve: Duration = 2.minutes

    /**
     * One source call (`getSearchResults` and the like). Budgets two sequential solve waits plus the call's own work: a
     * chapter that fetches and descrambles pages can need two origins cleared. Always above twice [challengeSolve].
     */
    val engineCall: Duration = challengeSolve * 2 + 30.seconds

    /** From this long a source call is slow, and the Error Log says where its time went. */
    val slowCall: Duration = 15.seconds

    /** One HTTP exchange for a source. A slow catalog API can take 15 to 40 seconds on a first request. */
    val httpRequest: Duration = 45.seconds

    /** Most bytes of one source HTTP response body, after decompression. Pages and images the engine fetches for a source stay under it. */
    const val MAX_RESPONSE_BYTES: Long = 32L * 1024 * 1024

    /** Fetching a repository manifest or downloading a source's code. */
    val repoRequest: Duration = 15.seconds

    /** Most bytes of a source bundle (`index.js`). A real source is a few hundred kilobytes. */
    const val MAX_SOURCE_BUNDLE_BYTES: Long = 8L * 1024 * 1024

    /** Most bytes of a repository's `versioning.json`. */
    const val MAX_MANIFEST_BYTES: Long = 4L * 1024 * 1024

    /** Most listings read from one manifest. The rest are left out. */
    const val MAX_LISTINGS: Int = 5000

    /** Most hosts, settings fields, options of a field and capabilities read from one listing. The rest are left out. */
    const val MAX_LISTING_HOSTS: Int = 64
    const val MAX_LISTING_FIELDS: Int = 100
    const val MAX_FIELD_OPTIONS: Int = 200
    const val MAX_LISTING_CAPABILITIES: Int = 50

    /** How long a successful GET is served from the response cache. */
    val responseCacheTtl: Duration = 90.seconds

    const val RESPONSE_CACHE_MAX_ENTRIES: Int = 200

    /** Worst case estimate at two bytes a character of body. */
    const val RESPONSE_CACHE_MAX_BYTES: Int = 8 * 1024 * 1024

    /** Requests to one origin that may run at once, below the burst size that bot management reads as a script. */
    const val MAX_CONCURRENT_PER_ORIGIN: Int = TRANSPORT_MAX_REQUESTS_PER_HOST

    /** After a Cloudflare check fails for a site, how long before another attempt is made. */
    val challengeFailureCooldown: Duration = 20.seconds

    /** Longest pause a Retry-After may ask for. */
    val maxThrottlePause: Duration = 60.seconds

    /** How long a clearance is trusted when the browser did not report the cookie's expiry. */
    val defaultClearance: Duration = 30.minutes

    /** How long a saved login is trusted when none of its cookies carries an expiry. */
    val loginSession: Duration = 30.days

    /** Console lines a source may send to the error log in one minute, so a chatty source cannot flood it. */
    const val CONSOLE_LOG_LINES_PER_MINUTE: Int = 50

    /** Default `timeoutMs` of `App.executeInWebView`. */
    val webViewScript: Duration = 45.seconds

    /** How long a successful web view script result is reused for identical input. */
    val webViewScriptCacheTtl: Duration = 45.seconds

    /** How long `App.requestBrowserVerification` waits for the reader to close the page. */
    val browserVerification: Duration = 3.minutes

    /** Loaded engines kept at once. Beyond this the least recently used idle one is closed. */
    const val MAX_LOADED_ENGINES: Int = MAX_LOADED_SOURCE_ENGINES

    /**
     * Most UTF-8 bytes one source may keep through `App.createSourceStateManager`, all its keys together, measured as
     * the JSON object they form. A source writes this without the reader seeing it, and the Android secret store
     * rewrites every secret of every source on each put, so one source must not be able to slow or fill that file. A
     * session token is a few hundred bytes. Also the ceiling the `SecretStore` documents for one value.
     */
    const val MAX_STATE_BYTES: Int = 64 * 1024

    /** How long `SourceSessions.forgetAll` waits for the web view host to clear its cookies and storage. */
    val clearBrowserData: Duration = 15.seconds
}
