package moe.boundless.core.webview

/** A script to run in a real web view. */
public data class ScriptRequest(
    /** Markup to load at [baseUrl] with no network request for the document itself. Used when [url] is null. */
    val html: String?,
    /** A real address to navigate to. Null when [html] is given. */
    val url: String?,
    val baseUrl: String,
    /**
     * The whole script, already prefixed with the helpers the shared code adds (`__reportResult`, `__reportError`,
     * `__fetchJSON`, `__watchFetch`). The host must define `window.__boundlessPost(kind, text)` before it runs, where
     * `kind` is `"result"` or `"error"`, and forward each call back through [ScriptCallback].
     */
    val script: String,
    /** True runs [script] at document start, before the page's own scripts, false once the page has loaded. */
    val runBeforePageScripts: Boolean,
    val userAgent: String,
    /**
     * The host patterns the page may be on (`example.com`, `*.example.com`), or null for any host. A host must refuse a
     * main frame navigation to a host [allows] says no to, and never run [script] on such a page.
     */
    val allowedHosts: List<String>? = null,
) {
    /**
     * Whether a main frame may be at [url]. True with no host list, and for a page with no network origin
     * (`about:blank`, `data:`). With a list, an http or https address needs its host on it and any other scheme is refused.
     */
    public fun allows(url: String?): Boolean {
        val hosts = allowedHosts ?: return true
        val text = url?.trim().orEmpty()
        if (text.isEmpty() || text.equals("about:blank", ignoreCase = true) || text.startsWith("data:", ignoreCase = true)) return true
        val host = webHostOf(text) ?: return false
        return hosts.any { hostPatternMatches(it, host) }
    }
}

internal fun webHostOf(url: String): String? {
    val rest =
        when {
            url.startsWith("https://", ignoreCase = true) -> url.substring(8)
            url.startsWith("http://", ignoreCase = true) -> url.substring(7)
            else -> return null
        }
    if (rest.any { it == '\\' || it.isWhitespace() }) return null
    var authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    authority = authority.substringAfterLast('@')
    val host =
        if (authority.startsWith("[")) {
            authority.substringBefore(']').removePrefix("[")
        } else {
            authority.substringBefore(':')
        }
    return host.trimEnd('.').lowercase().ifEmpty { null }
}

internal fun hostPatternMatches(
    pattern: String,
    host: String,
): Boolean {
    val wanted = pattern.lowercase()
    return if (wanted.startsWith("*.")) host.endsWith(wanted.substring(1)) else wanted == host
}

/** How a script ended. */
public sealed interface ScriptResult {
    /** The script reported [json], which is JSON text (`null` when it reported nothing). */
    public data class Value(
        val json: String?,
    ) : ScriptResult

    /** The script reported an error, never reported, or the page failed. */
    public data class Failure(
        val message: String,
    ) : ScriptResult
}

/** Receives the end of a script run, once, on any thread. */
public fun interface ScriptCallback {
    public fun onResult(result: ScriptResult)
}
