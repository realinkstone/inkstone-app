package app.inkstone.ios.web

import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import moe.boundless.core.webview.SolveReason
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.WebKit.WKContentWorld
import platform.WebKit.WKWebView

/**
 * One script in a page out of sight: define the report function, load the page, wait out a check for a few seconds, then run the
 * script once. A page still behind a check is handed to the challenge solver once and reloaded. The script never runs twice, and
 * never on a page of a host the request does not allow. Main queue only.
 */
internal class ScriptRun(
    private val request: ScriptRequest,
    private val challenges: ChallengeSolver,
    private val callback: ScriptCallback,
) {
    private var view: WKWebView? = null
    private var events: NavigationEvents? = null
    private var finished = false
    private var ran = false
    private var escalated = false
    private var waitingSince = Stopwatch()
    private var challengeHandle: Cancellable? = null
    private val retry = MainTimer()
    private val backstop = MainTimer()

    fun start() {
        if (finished) return
        val handler = MessageHandler { message -> if (message.frameInfo.mainFrame) onPost(message.body) }
        // Before the page's own scripts, or at least the report function before anything can call it.
        val early = if (request.runBeforePageScripts) "$POST_DEFINITION\n${request.script}" else POST_DEFINITION
        val web =
            WebViews.create(request.userAgent) { config ->
                config.userContentController.addScriptMessageHandler(handler, WKContentWorld.pageWorld, HANDLER)
                WebViews.documentStart(config, early, mainFrameOnly = true)
            }
        view = web
        val delegate =
            NavigationEvents(
                allowAction = { action ->
                    val mainFrame = action.targetFrame?.mainFrame ?: true
                    val allowed = !mainFrame || request.allows(action.request.URL?.absoluteString)
                    if (!allowed) onMain { report(ERROR, LEFT_ALLOWED_HOSTS) }
                    allowed
                },
                finished = { onLoaded(web) },
                failed = { report(ERROR, "The page could not be loaded.") },
                terminated = { report(ERROR, "browser engine stopped") },
            )
        events = delegate
        web.navigationDelegate = delegate
        WebViews.park(web)
        if (request.runBeforePageScripts) ran = true
        backstop.schedule(BACKSTOP_MILLIS) { report(ERROR, "The web view timed out.") }
        val url = request.url
        if (url != null) {
            if (!WebViews.load(web, url)) report(ERROR, "The page could not be loaded.")
        } else {
            web.loadHTMLString(request.html.orEmpty(), baseURL = NSURL.URLWithString(request.baseUrl))
        }
    }

    fun cancel() {
        if (finished) return
        finished = true
        stopTimers()
        challengeHandle?.cancel()
        WebViews.destroy(view)
        view = null
    }

    private fun onLoaded(web: WKWebView) {
        if (finished) return
        if (!request.allows(web.URL?.absoluteString)) {
            report(ERROR, LEFT_ALLOWED_HOSTS)
            return
        }
        if (!request.runBeforePageScripts && !ran) {
            waitingSince = Stopwatch()
            runWhenCleared()
        }
    }

    private fun onPost(body: Any?) {
        val parts = body as? List<*> ?: return
        val kind = parts.getOrNull(0) as? String ?: return
        report(kind, parts.getOrNull(1) as? String ?: "")
    }

    /** Runs the script once the page is not showing a check: at once, after a short wait, or after the check was cleared. */
    private fun runWhenCleared() {
        if (finished || ran) return
        val web = view ?: return
        web.read(TITLE) { value ->
            if (finished || ran) return@read
            val title = value as? String
            when {
                // The page is between documents: look again rather than run a script into nothing.
                title == null -> retry.schedule(ChallengePage.POLL_MILLIS) { runWhenCleared() }

                !ChallengePage.isChallengeTitle(title) -> runNow(web)

                waitingSince.millis() >= QUICK_WAIT_MILLIS -> escalate(web)

                else -> retry.schedule(ChallengePage.POLL_MILLIS) { runWhenCleared() }
            }
        }
    }

    private fun runNow(web: WKWebView) {
        if (ran) return
        if (!request.allows(web.URL?.absoluteString)) {
            report(ERROR, LEFT_ALLOWED_HOSTS)
            return
        }
        ran = true
        // A script that does not even parse never reports, so it ends the run here instead of at the source's timeout.
        web.evaluateJavaScript(request.script, inFrame = null, inContentWorld = WKContentWorld.pageWorld) { _, error ->
            val message = error?.let(::exceptionOf)
            if (message != null && "SyntaxError" in message) report(ERROR, message)
        }
    }

    private fun exceptionOf(error: NSError): String =
        (error.userInfo["WKJavaScriptExceptionMessage"] as? String) ?: error.localizedDescription

    /** The page is still behind a check after the quick wait: ask the challenge solver once, then reload and carry on. */
    private fun escalate(web: WKWebView) {
        val url = request.url
        val origin = WebAddress.originOf(url)
        if (url == null || origin == null) {
            runNow(web)
            return
        }
        if (escalated) {
            report(ERROR, NOT_CLEARED)
            return
        }
        escalated = true
        challengeHandle =
            challenges.solve(ChallengeRequest(url, origin, request.userAgent, SolveReason.Request)) { result ->
                onMain {
                    if (finished) return@onMain
                    if (result.solved) {
                        waitingSince = Stopwatch()
                        WebViews.load(web, url)
                    } else {
                        report(ERROR, NOT_CLEARED)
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
        stopTimers()
        challengeHandle?.cancel()
        WebViews.destroy(view)
        view = null
        callback.onResult(if (kind == RESULT) ScriptResult.Value(text) else ScriptResult.Failure(text))
    }

    private fun stopTimers() {
        retry.cancel()
        backstop.cancel()
    }

    private companion object {
        const val RESULT = "result"
        const val ERROR = "error"
        const val HANDLER = "inkstoneScript"
        const val QUICK_WAIT_MILLIS = 10_000L
        const val BACKSTOP_MILLIS = 180_000L
        const val NOT_CLEARED = "security check not cleared"
        const val LEFT_ALLOWED_HOSTS = "The page moved to a host this source may not use."
        const val TITLE = "document.title"

        /** The function the script shim calls to end a run. */
        const val POST_DEFINITION =
            "window.__boundlessPost=function(kind,text){try{window.webkit.messageHandlers.$HANDLER.postMessage(" +
                "[String(kind),text==null?'':String(text)]);}catch(e){}};"
    }
}
