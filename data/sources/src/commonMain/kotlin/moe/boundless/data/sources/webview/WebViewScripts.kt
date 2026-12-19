package moe.boundless.data.sources.webview

import moe.boundless.core.webview.ScriptResult

/** A script call from `App.executeInWebView`, before the shared helpers are added. */
internal data class WebScriptRequest(
    val html: String?,
    val url: String?,
    val baseUrl: String,
    val script: String,
    /** Already defaulted: a missing, zero or negative `timeoutMs` became 45 seconds before this was built. */
    val timeoutMillis: Long,
    val runBeforePageScripts: Boolean,
    /** The source the script belongs to. Part of the result cache key, so one source never gets another's page. */
    val sourceId: String = "",
    /** Hosts the page may be on, null for any. See `ScriptRequest.allowedHosts`. */
    val allowedHosts: List<String>? = null,
)

/**
 * `App.executeInWebView`: one script run at a time app-wide, with a 45 second cache of successful results. Never
 * fails: a missing host, a timeout and a script error all come back as [ScriptResult.Failure].
 *
 * The cache key is `html`, `url`, `baseUrl`, `script` and `runBeforePageScripts`; the timeout is not part of it. Only a
 * success is kept. The timeout starts when the run starts, not while it waits for the call before it.
 */
internal interface WebViewScripts {
    suspend fun run(request: WebScriptRequest): ScriptResult
}
