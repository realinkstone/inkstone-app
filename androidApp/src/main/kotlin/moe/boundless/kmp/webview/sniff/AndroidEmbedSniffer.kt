package moe.boundless.kmp.webview.sniff

import android.annotation.SuppressLint
import android.app.Application
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.suspendCancellableCoroutine
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeWatch
import moe.boundless.core.webview.EmbedSniffer
import moe.boundless.core.webview.SniffFailure
import moe.boundless.core.webview.SniffRequest
import moe.boundless.core.webview.SniffResult
import moe.boundless.core.webview.SniffedMedia
import moe.boundless.kmp.webview.PageProbe
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * The Android [EmbedSniffer]: opens a player page in a hidden WebView and reports the first media file the page asks for. One web
 * view per run, created and destroyed on the main thread, off screen at a phone sized viewport, over the shared cookie store (a check
 * the viewer cleared carries over). `shouldInterceptRequest` sees every request: ad hosts are answered with an empty 204, the first
 * media request ends the run (and is itself answered with a 204, so a one time address is not used up), and playback is started
 * muted by a script. Popups, file choosers, permission prompts, downloads and navigations off the page's site are refused.
 * See `docs/design/video-embed-sniffing.md`.
 */
internal class AndroidEmbedSniffer(
    private val application: Application,
) : EmbedSniffer {
    private val main = Handler(Looper.getMainLooper())
    private val density = application.resources.displayMetrics.density

    override suspend fun sniff(request: SniffRequest): SniffResult =
        suspendCancellableCoroutine { continuation ->
            val run = SniffRun(request) { result -> continuation.resume(result) }
            continuation.invokeOnCancellation { main.post { run.cancel() } }
            main.post { run.start() }
        }

    private inner class SniffRun(
        private val request: SniffRequest,
        private val report: (SniffResult) -> Unit,
    ) {
        private val page = parseWebUrl(request.pageUrl)
        private val pageHost = page?.host.orEmpty()
        private val navigation = SniffNavigation(request.allowedHosts)
        private val watch = ChallengeWatch()
        private val claimed = AtomicBoolean(false)
        private val refused = AtomicInteger(0)
        private var view: WebView? = null
        private var finished = false
        private var pageLoaded = false
        private var showingCheck = false
        private var startedAt = 0L
        private var lastStartAt = 0L
        private val tick = Runnable { poll() }

        // A media request already claimed is about to end the run with its file; the clock does not take it away.
        private val deadline = Runnable { if (!claimed.get()) finish(SniffResult.Failed(timeUp())) }

        fun start() {
            if (finished) return
            if (page == null) {
                finish(SniffResult.Failed(SniffFailure.Blocked))
                return
            }
            startedAt = SystemClock.uptimeMillis()
            val web =
                try {
                    newWebView()
                } catch (_: RuntimeException) {
                    // No WebView is installed or it could not start.
                    finish(SniffResult.Failed(SniffFailure.Unsupported))
                    return
                }
            view = web
            web.addJavascriptInterface(PageProbe.ProbeBridge { name -> main.post { onProbe(name) } }, PageProbe.PROBE)
            web.addJavascriptInterface(SniffBridge { url, frame -> main.post { onPlaylist(url, frame) } }, SniffScripts.BRIDGE)
            val early = PageProbe.LISTENER + SniffScripts.documentStart()
            val registered = addDocumentStart(web, early)
            web.webViewClient = client(early, registered)
            web.webChromeClient = chrome()
            // The caller's time is the whole run, and a run never hangs.
            main.postDelayed(deadline, request.timeoutMillis)
            main.postDelayed(tick, ChallengePage.POLL_MILLIS)
            val headers =
                request.referer
                    ?.takeIf { it.isNotBlank() }
                    ?.let { mapOf("Referer" to it) }
                    .orEmpty()
            web.loadUrl(request.pageUrl, headers)
        }

        fun cancel() {
            if (finished) return
            finished = true
            main.removeCallbacks(tick)
            main.removeCallbacks(deadline)
            destroy()
        }

        @SuppressLint("SetJavaScriptEnabled")
        private fun newWebView(): WebView {
            val web = WebView(application)
            web.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                userAgentString = request.userAgent.ifBlank { userAgentString }
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                allowFileAccess = false
                allowContentAccess = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                setGeolocationEnabled(false)
            }
            // Nothing is saved or filled in: the view takes no part in autofill and password saving.
            web.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            // A download is refused and counted, never saved.
            web.setDownloadListener { _, _, _, _, _ -> refused.incrementAndGet() }
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(web, true)
            }
            PageProbe.layOut(web, density)
            return web
        }

        private fun addDocumentStart(
            web: WebView,
            script: String,
        ): Boolean {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
            WebViewCompat.addDocumentStartJavaScript(web, script, setOf("*"))
            return true
        }

        private fun client(
            early: String,
            registered: Boolean,
        ): WebViewClient =
            object : WebViewClient() {
                override fun onPageStarted(
                    v: WebView,
                    url: String?,
                    favicon: Bitmap?,
                ) {
                    if (!registered && !finished) v.evaluateJavascript(early, null)
                }

                override fun onPageFinished(
                    v: WebView,
                    url: String?,
                ) {
                    if (finished) return
                    if (!pageLoaded) {
                        pageLoaded = true
                        navigation.settle(url.orEmpty())
                    }
                    startPlayback(v)
                }

                override fun shouldOverrideUrlLoading(
                    v: WebView,
                    req: WebResourceRequest,
                ): Boolean {
                    if (navigation.allows(req.url.toString())) return false
                    onRefused()
                    return true
                }

                override fun shouldInterceptRequest(
                    v: WebView,
                    req: WebResourceRequest,
                ): WebResourceResponse? = intercept(req)

                override fun onReceivedError(
                    v: WebView,
                    req: WebResourceRequest,
                    error: WebResourceError,
                ) {
                    // The page itself did not come; a failed picture or script does not matter.
                    val aborted = error.description.toString().contains("ERR_ABORTED", ignoreCase = true)
                    if (req.isForMainFrame && !aborted && !claimed.get()) finish(SniffResult.Failed(SniffFailure.NoStream))
                }

                override fun onRenderProcessGone(
                    v: WebView,
                    detail: RenderProcessGoneDetail,
                ): Boolean {
                    finish(SniffResult.Failed(SniffFailure.NoStream))
                    return true
                }
            }

        // Answers on a web view thread, not the main one.
        private fun intercept(req: WebResourceRequest): WebResourceResponse? {
            val url = req.url.toString()
            if (claimed.get()) return empty()
            if (req.isForMainFrame && !navigation.allows(url)) {
                onRefused()
                return empty()
            }
            return when (val verdict = SniffRequests.verdict(url, header(req, "Accept"), pageHost)) {
                RequestVerdict.Pass -> {
                    null
                }

                RequestVerdict.Block -> {
                    empty()
                }

                is RequestVerdict.Media -> {
                    if (claimed.compareAndSet(false, true)) {
                        // The Referer the request carries names the frame that asked (a cross site frame's origin).
                        val found = verdict.media.copy(cookieHeader = cookiesFor(url), frameUrl = header(req, "Referer"))
                        main.post { finish(SniffResult.Found(listOf(found))) }
                    }
                    empty()
                }
            }
        }

        // A playlist the page's scripts found by its first bytes: judged as a request the run saw itself would be.
        private fun onPlaylist(
            url: String,
            frame: String,
        ) {
            if (finished || claimed.get()) return
            val verdict = SniffRequests.verdict(url, SniffScripts.PLAYLIST_TYPE, pageHost) as? RequestVerdict.Media ?: return
            if (!claimed.compareAndSet(false, true)) return
            finish(SniffResult.Found(listOf(verdict.media.copy(cookieHeader = cookiesFor(url), frameUrl = frame.ifBlank { null }))))
        }

        private fun header(
            req: WebResourceRequest,
            name: String,
        ): String? =
            req.requestHeaders
                ?.entries
                ?.firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value

        private fun cookiesFor(url: String): String? =
            runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.takeIf { it.isNotBlank() }

        private fun empty(): WebResourceResponse =
            WebResourceResponse("text/plain", "utf-8", NO_CONTENT, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        // A navigation the guards refused. During the first chain the page itself cannot be reached, so the run ends at once.
        private fun onRefused() {
            refused.incrementAndGet()
            if (navigation.firstChain) main.post { finish(SniffResult.Failed(SniffFailure.Blocked)) }
        }

        private fun chrome(): WebChromeClient =
            object : WebChromeClient() {
                override fun onCreateWindow(
                    v: WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message,
                ): Boolean = false

                override fun onShowFileChooser(
                    v: WebView,
                    filePathCallback: ValueCallback<Array<android.net.Uri>>,
                    fileChooserParams: FileChooserParams,
                ): Boolean = false

                override fun onPermissionRequest(permission: PermissionRequest) = permission.deny()

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String,
                    callback: GeolocationPermissions.Callback,
                ) = callback.invoke(origin, false, false)

                // A page dialog has nobody to answer it: it is dismissed so the page's script goes on.
                override fun onJsAlert(
                    v: WebView,
                    url: String,
                    message: String,
                    result: JsResult,
                ): Boolean = dismiss(result)

                override fun onJsConfirm(
                    v: WebView,
                    url: String,
                    message: String,
                    result: JsResult,
                ): Boolean = dismiss(result)

                override fun onJsBeforeUnload(
                    v: WebView,
                    url: String,
                    message: String,
                    result: JsResult,
                ): Boolean = dismiss(result)

                override fun onJsPrompt(
                    v: WebView,
                    url: String,
                    message: String,
                    defaultValue: String?,
                    result: JsPromptResult,
                ): Boolean = dismiss(result)

                private fun dismiss(result: JsResult): Boolean {
                    result.cancel()
                    return true
                }
            }

        private fun onProbe(name: String) {
            if (finished) return
            watch.onProbe(name, elapsed())
        }

        // The page finished: start playback now, and again every few seconds from the tick until a media request was seen.
        private fun startPlayback(web: WebView) {
            lastStartAt = SystemClock.uptimeMillis()
            web.evaluateJavascript(SniffScripts.start(), null)
        }

        private fun elapsed(): Long = SystemClock.uptimeMillis() - startedAt

        private fun poll() {
            if (finished) return
            val web = view ?: return
            web.evaluateJavascript(PageProbe.SNAPSHOT) { raw -> onSnapshot(raw) }
            if (pageLoaded && SystemClock.uptimeMillis() - lastStartAt >= SniffScripts.RUN_EVERY_MILLIS) startPlayback(web)
            main.postDelayed(tick, ChallengePage.POLL_MILLIS)
        }

        // The title and length of the page, read by the rules of a security check. A check the page cannot clear by itself ends the run.
        private fun onSnapshot(raw: String?) {
            if (finished) return
            val snapshot = PageProbe.decode(raw)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val title = snapshot?.optString("t").orEmpty()
            showingCheck = ChallengePage.isChallengeTitle(title)
            val step =
                if (snapshot == null) {
                    watch.onUnreadable(elapsed())
                } else {
                    watch.onSnapshot(elapsed(), title, snapshot.optInt("l"))
                }
            if (step == ChallengeWatch.Step.GiveUpHidden && watch.needsPerson && showingCheck) finish(SniffResult.Failed(checkFailure()))
        }

        private fun checkFailure(): SniffFailure.NeedsCheck {
            val current = view?.url?.let(::parseWebUrl) ?: page
            return SniffFailure.NeedsCheck(current?.origin ?: request.pageUrl)
        }

        private fun timeUp(): SniffFailure {
            val origin = if (showingCheck) checkFailure().origin else null
            return SniffEnd.failure(origin, refused.get(), pageLoaded)
        }

        private fun finish(result: SniffResult) {
            if (finished) return
            finished = true
            main.removeCallbacks(tick)
            main.removeCallbacks(deadline)
            destroy()
            report(result)
        }

        private fun destroy() {
            val web = view ?: return
            view = null
            web.stopLoading()
            web.webViewClient = WebViewClient()
            web.webChromeClient = null
            web.removeJavascriptInterface(PageProbe.PROBE)
            web.removeJavascriptInterface(SniffScripts.BRIDGE)
            web.destroy()
        }
    }

    private companion object {
        const val NO_CONTENT = 204
    }
}
