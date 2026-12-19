package moe.boundless.data.servers

import moe.boundless.core.model.parseWebUrl

/** What the reader typed as a server address, read. */
public sealed interface ServerAddressResult {
    /** [baseUrl] is the normalised address. [plainRemote] is true for plain http to a host outside the reader's own network. */
    public data class Valid(
        val baseUrl: String,
        val plainRemote: Boolean,
    ) : ServerAddressResult

    public data class Invalid(
        val message: String,
    ) : ServerAddressResult
}

/** Reads and compares server addresses. Pure. */
public object ServerAddress {
    /**
     * Reads [text]: trims it, drops the query, the fragment and trailing slashes, and when no scheme is given picks `http://` for a
     * host on the reader's own network (a home server) and `https://` for any other. An address with a login in it is refused: the
     * login has its own fields and must not sit in a saved address.
     */
    public fun parse(text: String): ServerAddressResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ServerAddressResult.Invalid("Enter the address of your server.")
        val withScheme =
            if (trimmed.contains("://")) {
                trimmed
            } else {
                val host = trimmed.substringBefore('/').substringBefore('?').substringBefore(':')
                (if (isPrivateHost(host)) "http://" else "https://") + trimmed
            }
        val cut = withScheme.substringBefore('#').substringBefore('?').trimEnd('/')
        val authority = cut.substringAfter("://").substringBefore('/')
        if ('@' in authority) return ServerAddressResult.Invalid("Do not put the login in the address. Enter it in the fields below.")
        val url =
            parseWebUrl(cut) ?: return ServerAddressResult.Invalid("This is not a web address. Use a form like https://komga.example.com.")
        return ServerAddressResult.Valid(baseUrl = cut, plainRemote = url.scheme == "http" && !isPrivateHost(url.host))
    }

    /** The origin (`scheme://host:port`, default ports left out) of [url], or null when it is not a web address. */
    public fun originOf(url: String): String? = parseWebUrl(url)?.origin

    /** True when [url] is on the same origin as [baseUrl]: the same scheme, host and port. */
    public fun sameOrigin(
        baseUrl: String,
        url: String,
    ): Boolean {
        val a = originOf(baseUrl) ?: return false
        return a == originOf(url)
    }

    /** True for a host that is on the reader's own network or the device itself: loopback, private ranges, `.local` and one word names. */
    public fun isPrivateHost(host: String): Boolean {
        val h = host.lowercase().trim('[', ']')
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa") ||
            h.endsWith(".internal")
        ) {
            return true
        }
        if (':' in h) return h == "::1" || h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80")
        val parts = h.split('.')
        if (parts.size == 1) return h.isNotEmpty() && !h.all { it.isDigit() }
        val n = parts.map { it.toIntOrNull() ?: return false }
        if (n.size != IPV4_PARTS) return false
        return n[0] == 10 || n[0] == 127 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168) || (n[0] == 169 && n[1] == 254)
    }

    private const val IPV4_PARTS = 4
}
