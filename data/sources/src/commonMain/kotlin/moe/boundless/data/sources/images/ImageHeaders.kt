package moe.boundless.data.sources.images

internal const val COOKIE_HEADER = "Cookie"
internal const val USER_AGENT_HEADER = "User-Agent"

private val CREDENTIAL_HEADERS = setOf("authorization", "proxy-authorization", "cookie")

/** A copy of [headers] with names compared ignoring case, a later duplicate replacing an earlier one. */
internal fun declaredHeaders(headers: Map<String, String>?): LinkedHashMap<String, String> {
    val result = LinkedHashMap<String, String>()
    headers?.forEach { (name, value) -> result.setHeader(name, value) }
    return result
}

/** Sets [name] to [value], replacing a header of that name in any case so it is never sent twice. */
internal fun MutableMap<String, String>.setHeader(
    name: String,
    value: String,
) {
    removeHeader(name)
    this[name] = value
}

internal fun MutableMap<String, String>.removeHeader(name: String) {
    keys.removeAll { it.equals(name, ignoreCase = true) }
}

internal fun Map<String, String>.headerValue(name: String): String? = entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

/** Removes `Authorization`, `Proxy-Authorization` and `Cookie`: what a source may send only to a host it may reach. */
internal fun MutableMap<String, String>.dropCredentials() {
    keys.removeAll { it.lowercase() in CREDENTIAL_HEADERS }
}

/** Two `Cookie` headers as one: a cookie of [live] replaces the one of the same name in [saved], keeping its place. */
internal fun mergeCookies(
    saved: String?,
    live: String,
): String {
    val merged = LinkedHashMap<String, String>()
    for (header in listOfNotNull(saved, live)) {
        for (part in header.split(';')) {
            val cookie = part.trim()
            if (cookie.isNotEmpty()) merged[cookie.substringBefore('=').trim()] = cookie
        }
    }
    return merged.values.joinToString("; ")
}
