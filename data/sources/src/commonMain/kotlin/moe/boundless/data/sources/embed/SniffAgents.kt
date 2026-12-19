package moe.boundless.data.sources.embed

import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.webview.ChallengeSessionStore

/**
 * The user agent the sniffer browses a page under. A cleared check is bound to the agent it was issued to, so the saved session's
 * agent for the page's origin comes first; otherwise the device web view's own, as for every source request.
 */
internal class SniffAgents(
    private val sessions: ChallengeSessionStore?,
    private val webViews: WebViewHostRegistry?,
) {
    suspend fun forOrigin(origin: String): String =
        sessions?.sessionFor(origin)?.userAgent?.takeIf { it.isNotBlank() } ?: (webViews?.host ?: NoWebViewHost).userAgent
}
