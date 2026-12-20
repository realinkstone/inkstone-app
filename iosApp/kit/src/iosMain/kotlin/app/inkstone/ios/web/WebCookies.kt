package app.inkstone.ios.web

import platform.Foundation.NSDate
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSURL
import platform.Foundation.timeIntervalSince1970
import platform.WebKit.WKWebsiteDataStore

/** The cookies an address would be sent, read from the cookie store every web view shares. */
internal class CookieJar(
    /** The cookies that apply, most specific path first. */
    val cookies: List<NSHTTPCookie>,
) {
    /** `name=value; name=value`, or null when there are none. */
    val header: String?
        get() = cookies.takeIf { it.isNotEmpty() }?.joinToString("; ") { "${it.name}=${it.value}" }

    /** When the cookie called [name] expires, in epoch milliseconds, or null for none or a session cookie. */
    fun expiryOf(name: String): Long? = cookies.firstOrNull { it.name == name }?.let(::expiryMillis)

    /** The latest expiry among the cookies, or null when all of them are session cookies. */
    val longestExpiry: Long? get() = cookies.mapNotNull(::expiryMillis).maxOrNull()

    private fun expiryMillis(cookie: NSHTTPCookie): Long? = cookie.expiresDate?.let { (it.timeIntervalSince1970 * MILLIS).toLong() }

    private companion object {
        const val MILLIS = 1000.0
    }
}

internal object WebCookies {
    /**
     * Reads every cookie the shared store holds that [url] would be sent: the host (a domain cookie also for its subdomains), the
     * path, `Secure` only over https, and not expired. `HttpOnly` cookies are included, since this is the store itself, not the page.
     * [done] runs on the main queue.
     */
    fun forUrl(
        url: String,
        done: (CookieJar) -> Unit,
    ) {
        val address = NSURL.URLWithString(url)
        val host = address?.host?.lowercase()
        if (address == null || host == null) {
            done(CookieJar(emptyList()))
            return
        }
        val secure = address.scheme.equals("https", ignoreCase = true)
        val path = address.path?.takeIf { it.isNotEmpty() } ?: "/"
        WKWebsiteDataStore.defaultDataStore().httpCookieStore.getAllCookies { all ->
            val now = NSDate().timeIntervalSince1970
            val matching =
                all
                    .orEmpty()
                    .filterIsInstance<NSHTTPCookie>()
                    .filter { cookie ->
                        domainMatches(cookie.domain, host) &&
                            pathMatches(cookie.path, path) &&
                            (!cookie.secure || secure) &&
                            (cookie.expiresDate?.let { it.timeIntervalSince1970 > now } ?: true)
                    }.sortedByDescending { it.path.length }
            done(CookieJar(matching))
        }
    }

    // A domain that starts with a dot is sent to that domain and its subdomains; one without is sent to that host only.
    private fun domainMatches(
        domain: String,
        host: String,
    ): Boolean {
        val name = domain.lowercase()
        if (!name.startsWith(".")) return host == name
        val bare = name.removePrefix(".")
        return host == bare || host.endsWith(name)
    }

    private fun pathMatches(
        cookiePath: String,
        requestPath: String,
    ): Boolean {
        val wanted = cookiePath.ifEmpty { "/" }
        if (requestPath == wanted) return true
        if (!requestPath.startsWith(wanted)) return false
        return wanted.endsWith("/") || requestPath[wanted.length] == '/'
    }
}
