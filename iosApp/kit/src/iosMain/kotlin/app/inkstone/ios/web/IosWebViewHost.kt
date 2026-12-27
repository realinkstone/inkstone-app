package app.inkstone.ios.web

import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.BrowserDataClearedCallback
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.CookieHeaderCallback
import moe.boundless.core.webview.LoginCallback
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.PageClosedCallback
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.WebViewHost
import platform.Foundation.NSDate
import platform.Foundation.distantPast
import platform.WebKit.WKWebsiteDataStore

/**
 * The iPhone [WebViewHost]: security checks, scripts, the reader's logins and plain pages, all in WKWebView over the shared website
 * data store, so a check cleared in one run carries over to the next. The engine calls from any thread, so each entry point moves to
 * the main queue and a returned handle moves its cancel there too. A check is never clicked or solved here: when it needs a person,
 * the page is shown to the reader.
 */
internal class IosWebViewHost : WebViewHost {
    private val scripts = WebTurns(SCRIPTS_AT_ONCE)

    init {
        WebAgent.prime()
    }

    override val userAgent: String get() = WebAgent.value

    override fun solveChallenge(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        val run = CheckRun(request, callback)
        onMain { run.start() }
        return Cancellable { onMain { run.cancel() } }
    }

    override fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable {
        var turn: WebTurns.Turn? = null
        val run =
            ScriptRun(request, challenges) { result ->
                turn?.end()
                callback.onResult(result)
            }
        val own = scripts.Turn { run.start() }
        turn = own
        onMain { own.ask() }
        return Cancellable {
            onMain {
                run.cancel()
                own.end()
            }
        }
    }

    override fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable {
        val run = PageRun(url = url, origin = null, userAgent = userAgent, onPageClosed = callback, onLogin = null)
        onMain { run.start() }
        return Cancellable { onMain { run.cancel() } }
    }

    override fun captureLogin(
        request: LoginRequest,
        callback: LoginCallback,
    ): Cancellable {
        val run =
            PageRun(url = request.url, origin = request.origin, userAgent = request.userAgent, onPageClosed = null, onLogin = callback)
        onMain { run.start() }
        return Cancellable { onMain { run.cancel() } }
    }

    // Read from the store itself, so a cookie the page's script set and an HttpOnly one both count.
    override fun cookieHeaderFor(
        url: String,
        callback: CookieHeaderCallback,
    ): Cancellable {
        val once = Once()
        onMain { WebCookies.forUrl(url) { jar -> if (once.claim()) callback.onHeader(jar.header) } }
        return Cancellable { onMain { once.claim() } }
    }

    // Cookies, caches, local storage, IndexedDB and every other kind of data WebKit keeps. WKWebView saves no HTTP credentials of
    // its own, so there are none to forget.
    override fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable {
        val once = Once()
        onMain {
            val store = WKWebsiteDataStore.defaultDataStore()
            store.removeDataOfTypes(WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince = NSDate.distantPast) {
                if (once.claim()) callback.onCleared(true)
            }
        }
        return Cancellable { onMain { once.claim() } }
    }

    /** Lets one of a callback and a cancel win. Main queue only, like everything that touches it. */
    private class Once {
        private var used = false

        fun claim(): Boolean {
            if (used) return false
            used = true
            return true
        }
    }

    private companion object {
        const val SCRIPTS_AT_ONCE = 4
    }
}
