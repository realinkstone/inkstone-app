package moe.boundless.kmp.webview

import android.annotation.SuppressLint
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.BrowserDataClearedCallback
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.ChallengeWatch
import moe.boundless.core.webview.CookieHeaderCallback
import moe.boundless.core.webview.LoginCallback
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.LoginResult
import moe.boundless.core.webview.PageClosedCallback
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import moe.boundless.core.webview.SolveReason
import moe.boundless.core.webview.WebViewHost
import moe.boundless.kmp.R
import org.json.JSONObject
import org.json.JSONTokener

/**
 * The Android [WebViewHost]: security checks, scripts, the reader's login and plain pages, all in the device's WebView. It follows
 * `docs/design/source-engine.md` section 13. Every web view lives on the main thread; the shared code calls from any thread, so each
 * entry point posts to the main thread and a returned handle posts its cancel there too.
 *
 * A check starts invisible and polls the page with the rules of [ChallengeWatch]. When it cannot finish and the caller allows a
 * browser, the same web view, with its page and its progress, moves into [BrowserSurface] for the reader to finish.
 */
internal class AndroidWebViewHost(
    private val application: Application,
    private val surface: BrowserSurface,
) : WebViewHost {
    private val main = Handler(Looper.getMainLooper())
    private val density = application.resources.displayMetrics.density

    override val userAgent: String by lazy {
        runCatching { WebSettings.getDefaultUserAgent(application) }.getOrDefault(FALLBACK_AGENT)
    }

    override fun solveChallenge(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        val run = CheckRun(request, callback)
        main.post { run.start() }
        return Cancellable { main.post { run.cancel() } }
    }

    override fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable {
        val run = ScriptRun(request, challenges, callback)
        main.post { run.start() }
        return Cancellable { main.post { run.cancel() } }
    }

    override fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable {
        val run = PageRun(url = url, origin = null, userAgent = userAgent, onPageClosed = callback, onLogin = null)
        main.post { run.start() }
        return Cancellable { main.post { run.cancel() } }
    }

    override fun captureLogin(
        request: LoginRequest,
        callback: LoginCallback,
    ): Cancellable {
        val run =
            PageRun(url = request.url, origin = request.origin, userAgent = request.userAgent, onPageClosed = null, onLogin = callback)
        main.post { run.start() }
        return Cancellable { main.post { run.cancel() } }
    }

    // The cookie store every solve, login and script run shares; `getCookie` builds the header for the address, `HttpOnly` cookies included.
    override fun cookieHeaderFor(
        url: String,
        callback: CookieHeaderCallback,
    ): Cancellable {
        val header =
            try {
                CookieManager.getInstance().getCookie(url)
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                null
            }
        callback.onHeader(header?.takeIf { it.isNotBlank() })
        return Cancellable { }
    }

    override fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable {
        main.post {
            val cleared =
                try {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    WebStorage.getInstance().deleteAllData()
                    // The cache and saved form data belong to a web view, so a throwaway one clears them.
                    WebView(application).apply {
                        clearCache(true)
                        clearFormData()
                        clearHistory()
                        destroy()
                    }
                    true
                } catch (_: RuntimeException) {
                    false
                }
            callback.onCleared(cleared)
        }
        return Cancellable { }
    }

    // ---- shared web view plumbing ----

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWebView(
        agent: String,
        offscreen: Boolean,
    ): WebView {
        val view = WebView(application)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = agent.ifBlank { userAgentString }
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }
        // A normal phone sized viewport: a tiny or zero one is itself a signal that a bot is looking.
        if (offscreen) layOut(view)
        return view
    }

    private fun layOut(view: View) {
        val width = (VIEWPORT_WIDTH_DP * density).toInt()
        val height = (VIEWPORT_HEIGHT_DP * density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
    }

    /** Runs [script] before the page's own scripts, when the WebView can. False means the caller falls back to page start. */
    private fun addDocumentStart(
        view: WebView,
        script: String,
    ): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        WebViewCompat.addDocumentStartJavaScript(view, script, setOf("*"))
        return true
    }

    private fun destroy(view: WebView?) {
        view ?: return
        view.stopLoading()
        view.webViewClient = WebViewClient()
        (view.parent as? ViewGroup)?.removeView(view)
        view.removeJavascriptInterface(PROBE)
        view.removeJavascriptInterface(SCRIPT)
        view.destroy()
    }

    /** What `evaluateJavascript` hands back is JSON text: a string comes quoted and escaped. */
    private fun decode(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return (runCatching { JSONTokener(raw).nextValue() }.getOrNull() as? String)
    }

    private fun isMainFrameFailure(
        request: WebResourceRequest,
        error: WebResourceError,
    ): Boolean = request.isForMainFrame && !error.description.toString().contains("ERR_ABORTED", ignoreCase = true)

    private fun originOf(url: String): String? {
        val uri = Uri.parse(url)
        val scheme = uri.scheme ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$port"
    }

    private fun sameDocument(
        current: String?,
        asked: String,
    ): Boolean {
        if (current == null) return false
        val a = Uri.parse(current)
        val b = Uri.parse(asked)
        return a.host.equals(b.host, ignoreCase = true) && (a.path.orEmpty().trimEnd('/') == b.path.orEmpty().trimEnd('/'))
    }

    // ---- a security check ----

    private inner class CheckRun(
        private val request: ChallengeRequest,
        private val callback: ChallengeCallback,
    ) {
        private val watch = ChallengeWatch()
        private val hint = MutableStateFlow<String?>(null)
        private var view: WebView? = null
        private var startedAt = 0L
        private var finished = false
        private var shown: BrowserSession? = null
        private val tick = Runnable { poll() }

        fun start() {
            if (finished) return
            startedAt = SystemClock.uptimeMillis()
            val web = newWebView(request.userAgent, offscreen = true)
            view = web
            web.addJavascriptInterface(ProbeBridge { name -> main.post { onProbe(name) } }, PROBE)
            val listener = LISTENER
            val registered = addDocumentStart(web, listener)
            web.webViewClient =
                object : WebViewClient() {
                    override fun onPageStarted(
                        v: WebView,
                        url: String?,
                        favicon: Bitmap?,
                    ) {
                        if (!registered) v.evaluateJavascript(listener, null)
                    }

                    override fun onPageFinished(
                        v: WebView,
                        url: String?,
                    ) {
                        if (!registered) v.evaluateJavascript(listener, null)
                        main.removeCallbacks(tick)
                        poll()
                    }

                    override fun onReceivedError(
                        v: WebView,
                        req: WebResourceRequest,
                        error: WebResourceError,
                    ) {
                        // The page never came, so there is nothing for a person to do.
                        if (isMainFrameFailure(req, error) && !watch.needsPerson) end(solved = false, needsPerson = false)
                    }

                    override fun onRenderProcessGone(
                        v: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        end(solved = false, needsPerson = false)
                        return true
                    }
                }
            web.loadUrl(request.url)
            main.postDelayed(tick, ChallengePage.POLL_MILLIS)
        }

        fun cancel() {
            if (finished) return
            finished = true
            main.removeCallbacks(tick)
            shown?.let(surface::hide)
            destroy(view)
        }

        private fun elapsed(): Long = SystemClock.uptimeMillis() - startedAt

        private fun onProbe(name: String) {
            if (finished) return
            watch.onProbe(name, elapsed())
            if (name == "complete" || name == "interactiveEnd") poll()
        }

        private fun poll() {
            if (finished) return
            main.removeCallbacks(tick)
            val web = view ?: return
            web.evaluateJavascript(SNAPSHOT) { raw ->
                if (finished) return@evaluateJavascript
                val snapshot = decode(raw)?.let { runCatching { JSONObject(it) }.getOrNull() }
                val step =
                    if (snapshot == null) {
                        watch.onUnreadable(elapsed())
                    } else {
                        watch.onSnapshot(elapsed(), snapshot.optString("t"), snapshot.optInt("l"))
                    }
                when (step) {
                    ChallengeWatch.Step.Cleared -> collect(web)
                    ChallengeWatch.Step.GiveUpHidden -> giveUpHidden()
                    ChallengeWatch.Step.TimedOut -> end(solved = false, needsPerson = true)
                    ChallengeWatch.Step.Wait -> main.postDelayed(tick, ChallengePage.POLL_MILLIS)
                }
            }
        }

        /** The invisible attempt is over: put the page in front of the reader if the caller allows it, else report what it needs. */
        private fun giveUpHidden() {
            val web = view ?: return
            if (!request.mayOpenBrowser || !surface.visible) {
                end(solved = false, needsPerson = watch.needsPerson)
                return
            }
            val session =
                BrowserSession(
                    kind = BrowserKind.Check,
                    host = Uri.parse(request.origin).host ?: request.origin,
                    webView = web,
                    hint = hint.asStateFlow(),
                    onDone = { },
                    // Closing it is the reader giving up, and the site still needs them.
                    onClose = { end(solved = false, needsPerson = true) },
                )
            shown = session
            watch.browserShown(elapsed())
            surface.show(session)
            main.postDelayed(tick, ChallengePage.POLL_MILLIS)
        }

        private fun collect(web: WebView) {
            web.evaluateJavascript(COLLECT) { raw ->
                if (finished) return@evaluateJavascript
                val parts = decode(raw)?.let { runCatching { JSONObject(it) }.getOrNull() }
                val html = parts?.optString("h")?.takeIf { it.isNotEmpty() && sameDocument(web.url, request.url) }
                val agent = parts?.optString("u")?.takeIf { it.isNotBlank() }
                val cookies = CookieManager.getInstance().getCookie(request.origin)
                CookieManager.getInstance().flush()
                end(ChallengeResult(solved = true, html = html, cookieHeader = cookies, userAgent = agent))
            }
        }

        private fun end(
            solved: Boolean,
            needsPerson: Boolean,
        ) = end(ChallengeResult(solved = solved, needsPerson = needsPerson))

        private fun end(result: ChallengeResult) {
            if (finished) return
            finished = true
            main.removeCallbacks(tick)
            shown?.let(surface::hide)
            destroy(view)
            callback.onResult(result)
        }
    }

    // ---- a script in an off-screen page ----

    private inner class ScriptRun(
        private val request: ScriptRequest,
        private val challenges: ChallengeSolver,
        private val callback: ScriptCallback,
    ) {
        private var view: WebView? = null
        private var finished = false
        private var ran = false
        private var escalated = false
        private var waitingSince = 0L
        private var challengeHandle: Cancellable? = null
        private val retry = Runnable { runWhenCleared() }
        private val backstop = Runnable { report("error", "The web view timed out.") }

        fun start() {
            if (finished) return
            val web = newWebView(request.userAgent, offscreen = true)
            view = web
            web.addJavascriptInterface(ScriptBridge { kind, text -> main.post { report(kind, text) } }, SCRIPT)
            val early = if (request.runBeforePageScripts) "$POST_DEFINITION\n${request.script}" else POST_DEFINITION
            val registered = addDocumentStart(web, early)
            // Without document start scripts the best a page start can do is run it as the page begins, once.
            var earlyRan = false
            web.webViewClient =
                object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        v: WebView,
                        req: WebResourceRequest,
                    ): Boolean {
                        if (!req.isForMainFrame || request.allows(req.url?.toString())) return false
                        main.post { report("error", LEFT_ALLOWED_HOSTS) }
                        return true
                    }

                    override fun onPageStarted(
                        v: WebView,
                        url: String?,
                        favicon: Bitmap?,
                    ) {
                        if (!request.allows(url)) {
                            main.post { report("error", LEFT_ALLOWED_HOSTS) }
                            return
                        }
                        if (registered || earlyRan) return
                        earlyRan = true
                        v.evaluateJavascript(early, null)
                    }

                    override fun onPageFinished(
                        v: WebView,
                        url: String?,
                    ) {
                        if (!request.runBeforePageScripts && !ran) {
                            waitingSince = SystemClock.uptimeMillis()
                            runWhenCleared()
                        }
                    }

                    override fun onReceivedError(
                        v: WebView,
                        req: WebResourceRequest,
                        error: WebResourceError,
                    ) {
                        if (isMainFrameFailure(req, error)) report("error", "The page could not be loaded.")
                    }

                    override fun onRenderProcessGone(
                        v: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        report("error", "browser engine stopped")
                        return true
                    }
                }
            if (request.runBeforePageScripts) ran = true
            main.postDelayed(backstop, BACKSTOP_MS)
            val url = request.url
            if (url !=
                null
            ) {
                web.loadUrl(url)
            } else {
                web.loadDataWithBaseURL(request.baseUrl, request.html.orEmpty(), "text/html", "UTF-8", null)
            }
        }

        fun cancel() {
            if (finished) return
            finished = true
            main.removeCallbacks(retry)
            main.removeCallbacks(backstop)
            challengeHandle?.cancel()
            destroy(view)
        }

        /** Runs the script once the page is not showing a check: at once, after a short wait, or after the check was cleared. */
        private fun runWhenCleared() {
            if (finished || ran) return
            val web = view ?: return
            web.evaluateJavascript("document.title") { raw ->
                if (finished || ran) return@evaluateJavascript
                if (!ChallengePage.isChallengeTitle(decode(raw).orEmpty())) {
                    runNow(web)
                } else if (SystemClock.uptimeMillis() - waitingSince >= QUICK_WAIT_MS) {
                    escalate(web)
                } else {
                    main.postDelayed(retry, ChallengePage.POLL_MILLIS)
                }
            }
        }

        private fun runNow(web: WebView) {
            if (ran) return
            if (!request.allows(web.url)) {
                report("error", LEFT_ALLOWED_HOSTS)
                return
            }
            ran = true
            web.evaluateJavascript(request.script, null)
        }

        /** The page is still behind a check after the quick wait: ask the challenge solver once, then reload and carry on. */
        private fun escalate(web: WebView) {
            val url = request.url
            val origin = url?.let(::originOf)
            if (url == null || origin == null) {
                runNow(web)
                return
            }
            if (escalated) {
                report("error", NOT_CLEARED)
                return
            }
            escalated = true
            challengeHandle =
                challenges.solve(ChallengeRequest(url, origin, request.userAgent, SolveReason.Request)) { result ->
                    main.post {
                        if (finished) return@post
                        if (result.solved) {
                            waitingSince = SystemClock.uptimeMillis()
                            web.loadUrl(url)
                        } else {
                            report("error", NOT_CLEARED)
                        }
                    }
                }
        }

        private fun report(
            kind: String,
            text: String,
        ) {
            if (finished) return
            finished = true
            main.removeCallbacks(retry)
            main.removeCallbacks(backstop)
            challengeHandle?.cancel()
            destroy(view)
            callback.onResult(if (kind == "result") ScriptResult.Value(text) else ScriptResult.Failure(text))
        }
    }

    // ---- a page for the reader, or a login ----

    private inner class PageRun(
        private val url: String,
        private val origin: String?,
        private val userAgent: String,
        private val onPageClosed: PageClosedCallback?,
        private val onLogin: LoginCallback?,
    ) {
        private val hint = MutableStateFlow<String?>(null)
        private var view: WebView? = null
        private var session: BrowserSession? = null
        private var finished = false

        fun start() {
            if (finished) return
            val web = newWebView(userAgent, offscreen = false)
            view = web
            web.webViewClient = WebViewClient()
            web.loadUrl(url)
            val shownSession =
                BrowserSession(
                    kind = if (onLogin != null) BrowserKind.Login else BrowserKind.Page,
                    host = Uri.parse(url).host ?: url,
                    webView = web,
                    hint = hint.asStateFlow(),
                    onDone = ::done,
                    onClose = ::close,
                )
            session = shownSession
            surface.show(shownSession)
        }

        fun cancel() {
            if (finished) return
            finished = true
            session?.let(surface::hide)
            destroy(view)
        }

        private fun close() {
            if (finished) return
            finish()
            onPageClosed?.onClosed()
            onLogin?.onResult(LoginResult(captured = false))
        }

        /** Done on a plain page just closes it. On a login it reads the cookies, and with none keeps the page open and says so. */
        private fun done() {
            if (finished) return
            val login = onLogin
            val web = view
            if (login == null || origin == null || web == null) {
                close()
                return
            }
            val cookies = CookieManager.getInstance().getCookie(origin)
            if (cookies.isNullOrBlank()) {
                hint.value = application.getString(R.string.web_login_missing)
                return
            }
            web.evaluateJavascript("navigator.userAgent") { raw ->
                if (finished) return@evaluateJavascript
                CookieManager.getInstance().flush()
                finish()
                // The Android cookie manager does not say when a cookie expires, so the shared code falls back to its default.
                login.onResult(LoginResult(captured = true, cookieHeader = cookies, userAgent = decode(raw)))
            }
        }

        private fun finish() {
            finished = true
            session?.let(surface::hide)
            destroy(view)
        }
    }

    // ---- bridges ----

    /** What Cloudflare's frame posts, by name. The page can call it with anything, so only the allowed names pass. */
    private class ProbeBridge(
        private val onEvent: (String) -> Unit,
    ) {
        @JavascriptInterface
        fun post(name: String) {
            if (name in ChallengePage.probeEvents) onEvent(name)
        }
    }

    private class ScriptBridge(
        private val onPost: (String, String) -> Unit,
    ) {
        @JavascriptInterface
        fun post(
            kind: String,
            text: String,
        ) = onPost(kind, text)
    }

    private companion object {
        const val PROBE = "BoundlessProbe"
        const val SCRIPT = "BoundlessScript"
        const val VIEWPORT_WIDTH_DP = 400
        const val VIEWPORT_HEIGHT_DP = 800
        const val QUICK_WAIT_MS = 10_000L
        const val BACKSTOP_MS = 180_000L
        const val NOT_CLEARED = "security check not cleared"
        const val LEFT_ALLOWED_HOSTS = "The page moved to a host this source may not use."
        const val FALLBACK_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        /** One read of the page: only reads, never posts or clicks. */
        const val SNAPSHOT =
            "JSON.stringify({t: document.title || '', r: document.readyState, " +
                "l: document.documentElement ? document.documentElement.outerHTML.length : 0})"

        /** The page and agent a cleared check reports. */
        const val COLLECT =
            "JSON.stringify({h: document.documentElement ? document.documentElement.outerHTML : '', " +
                "u: navigator.userAgent})"

        /** Forwards only the names Cloudflare's own challenge frame posts. It never posts, clicks or touches the frame. */
        const val LISTENER =
            "(function(){if(window.__bkProbe)return;window.__bkProbe=true;addEventListener('message',function(e){var d=e.data;" +
                "if(d&&d.source==='cloudflare-challenge'&&typeof d.event==='string'){try{BoundlessProbe.post(d.event);}catch(x){}}});})();"

        /** The function the script shim calls to end a run. */
        const val POST_DEFINITION =
            "window.__boundlessPost=function(kind,text){BoundlessScript.post(String(kind),text==null?'':String(text));};"
    }
}
