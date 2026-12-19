package moe.boundless.data.sources.webview.scripts

import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebViewScripts
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for the web view script runner and the browser verifier. Both read the `WebViewHostRegistry` of `core/webview`,
 * so the host the UI installs later is the one they use. The runner passes the `ChallengeSolver` of the challenge module
 * on to the host, and takes the `ErrorLog` and `Clock` of `core/common`; the verifier takes the `DispatcherProvider` and
 * the `ErrorLog`. Each is one instance, because "one at a time app wide" only holds for one queue.
 */
internal val webViewScriptsModule: Module =
    module {
        single<WebViewScripts> { WebViewScriptRunner(webView = get(), challenges = get(), errorLog = get(), clock = get()) }
        single<BrowserVerifier> { BrowserVerificationCoordinator(webView = get(), dispatchers = get(), errorLog = get()) }
    }
