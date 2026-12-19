package moe.boundless.core.webview

/** A site's own login page to show the reader. */
public data class LoginRequest(
    /** The page to open, usually the source's website. */
    val url: String,
    /** Scheme, host and port of the site, such as `https://example.com`. Cookies are read for this origin. */
    val origin: String,
    /** The user agent to browse as: the device web view's own. */
    val userAgent: String,
)

/** How a login ended. */
public data class LoginResult(
    /** True when the reader tapped Done and the browser held at least one cookie for the origin. False when they backed out. */
    val captured: Boolean,
    /** `name=value; name=value` for every cookie the browser holds for the origin. */
    val cookieHeader: String? = null,
    /** The user agent the browser really used (`navigator.userAgent`). */
    val userAgent: String? = null,
    /** The longest expiry among the origin's cookies in epoch milliseconds, or null when all are session cookies. */
    val longestCookieExpiresAtEpochMillis: Long? = null,
)

/** Receives the end of a login, once, on any thread. */
public fun interface LoginCallback {
    public fun onResult(result: LoginResult)
}
