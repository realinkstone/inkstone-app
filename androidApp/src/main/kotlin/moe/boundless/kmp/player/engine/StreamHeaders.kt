package moe.boundless.kmp.player.engine

import moe.boundless.core.model.HlsQueryCarry
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

/** Where a Cookie may go: the stream's own host and its subdomains. Pure, so a test pins it. */
internal object CookieScope {
    /** The lower case host of an http or https [url], or null for any other address (a content address, text that is not an address). */
    fun hostOf(url: String): String? =
        runCatching {
            val uri = URI(url)
            uri.host?.lowercase()?.takeIf { uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true) }
        }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** Whether a request to [requestHost] may carry the cookie of a stream on [streamHost]: the same host or a subdomain of it. */
    fun allows(
        streamHost: String?,
        requestHost: String?,
    ): Boolean {
        if (streamHost.isNullOrEmpty() || requestHost.isNullOrEmpty()) return false
        return requestHost == streamHost || requestHost.endsWith(".$streamHost")
    }
}

/** The User-Agent of the requests of a stream: its own when the source names one (a CDN may accept one agent family only), else a phone browser's. */
internal object BrowserAgent {
    const val DEFAULT: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    /** The agent a stream with [headers] is read with. */
    fun of(headers: Map<String, String>): String =
        headers.entries
            .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT
}

/**
 * The request headers of the stream being played. Every header but the Cookie (a Referer, a custom one) goes on every request of
 * the stream, hops and segments on other hosts included. The Cookie goes only to the stream address's own host and its subdomains,
 * because a clearance cookie is the stream host's and must not travel to a segment host that is somebody else's. The User-Agent is
 * the HTTP stack's own and is not kept here. Read on the loader threads, set on the main thread.
 *
 * A stream whose own address has a query (a token the page's player added to every request) may leave it out of the addresses in its
 * playlists: a host that refuses such an address (401, 403) gets the query on it from then on ([learnFrom], [carried]), and a stream
 * no host refuses is never changed.
 */
internal class StreamHeaders {
    private class Snapshot(
        val streamHost: String?,
        val plain: Map<String, String>,
        val cookie: Map<String, String>,
        val carry: HlsQueryCarry? = null,
    ) {
        /** Set once a host refused an address the query was missing from. */
        val learned = AtomicBoolean(false)
    }

    @Volatile private var snapshot = Snapshot(null, emptyMap(), emptyMap())

    /** Takes the headers of the stream at [streamUrl]; an empty map clears them. */
    fun set(
        streamUrl: String,
        headers: Map<String, String>,
    ) {
        val (cookies, others) = headers.entries.partition { it.key.equals(COOKIE, ignoreCase = true) }
        snapshot =
            Snapshot(
                streamHost = CookieScope.hostOf(streamUrl),
                plain = others.filterNot { it.key.equals(USER_AGENT, ignoreCase = true) }.associate { it.key to it.value },
                cookie = cookies.associate { COOKIE to it.value },
                carry = HlsQueryCarry.of(streamUrl),
            )
    }

    /** [url] with the stream's own query when a host has asked for that and [url] lacks it; else [url] as it is. */
    fun carried(url: String): String {
        val now = snapshot
        val carry = now.carry ?: return url
        return if (now.learned.get() && carry.needs(url)) carry.carried(url) else url
    }

    /**
     * A host answered [status] for [url]. When that refuses an address the stream's query is missing from, the host wants the query
     * on every address from now on: this returns [url] with it, to ask again. Null when that would not help.
     */
    fun learnFrom(
        url: String,
        status: Int,
    ): String? {
        val now = snapshot
        val carry = now.carry ?: return null
        if (!HlsQueryCarry.isRefusal(status) || !carry.needs(url)) return null
        now.learned.set(true)
        return carry.carried(url)
    }

    /** The headers for a request to [url]. */
    fun forRequest(url: String): Map<String, String> {
        val now = snapshot
        if (now.cookie.isEmpty()) return now.plain
        return if (CookieScope.allows(now.streamHost, CookieScope.hostOf(url))) now.plain + now.cookie else now.plain
    }

    private companion object {
        const val COOKIE = "Cookie"
        const val USER_AGENT = "User-Agent"
    }
}
