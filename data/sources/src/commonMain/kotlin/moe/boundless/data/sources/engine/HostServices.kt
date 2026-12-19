package moe.boundless.data.sources.engine

import moe.boundless.core.common.ErrorLog
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.http.RateLanes
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebViewScripts

/** The collaborators every handler may use, shared by all engines. */
internal class HostServices(
    val http: SourceHttpClient,
    val rateLanes: RateLanes,
    val stateStore: SourceStateStore,
    val descrambler: ImageDescrambler,
    val scripts: WebViewScripts,
    val verifier: BrowserVerifier,
    val hostPolicy: HostPolicy,
    val errorLog: ErrorLog,
)

/** What a handler knows about the engine that sent the message. */
internal class HostContext(
    val sourceId: String,
    val sourceName: String,
    val services: HostServices,
    val knownHeaders: KnownHeaders,
    /** What this engine's requests waited for and took, for the log line of a slow call. */
    val ledger: WaitLedger = WaitLedger(),
)
