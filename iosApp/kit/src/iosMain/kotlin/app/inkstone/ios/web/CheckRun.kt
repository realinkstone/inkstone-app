package app.inkstone.ios.web

import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeWatch
import platform.WebKit.WKContentWorld
import platform.WebKit.WKWebView

/**
 * One security check. The page loads out of sight and is read every [ChallengePage.POLL_MILLIS] by the rules of [ChallengeWatch].
 * When it cannot finish by itself and the caller allows a browser, the same web view, with its page and its progress, moves into a
 * sheet for the reader to finish. Nothing here clicks, posts to or solves the check: only the reader does. Main queue only.
 */
internal class CheckRun(
    private val request: ChallengeRequest,
    private val callback: ChallengeCallback,
) {
    private val watch = ChallengeWatch()
    private val tick = MainTimer()
    private var clock = Stopwatch()
    private var view: WKWebView? = null
    private var events: NavigationEvents? = null
    private var shown: SheetSession? = null
    private var finished = false
    private var reading = false

    fun start() {
        if (finished) return
        clock = Stopwatch()
        val probe = MessageHandler { message -> onProbe(message.body as? String) }
        val web =
            WebViews.create(request.userAgent) { config ->
                // The listener and its handler live in the app's own script world, so the page cannot see either.
                config.userContentController.addScriptMessageHandler(probe, WKContentWorld.defaultClientWorld, PageProbe.PROBE)
                WebViews.documentStart(config, PageProbe.LISTENER, mainFrameOnly = true, world = WKContentWorld.defaultClientWorld)
            }
        view = web
        val delegate =
            NavigationEvents(
                finished = { poll() },
                // The page never came, so there is nothing for a person to do.
                failed = { if (!watch.needsPerson) end(solved = false, needsPerson = false) },
                terminated = { end(solved = false, needsPerson = false) },
            )
        events = delegate
        web.navigationDelegate = delegate
        WebViews.park(web)
        if (!WebViews.load(web, request.url)) {
            end(solved = false, needsPerson = false)
            return
        }
        tick.schedule(ChallengePage.POLL_MILLIS) { poll() }
    }

    fun cancel() {
        if (finished) return
        finished = true
        tick.cancel()
        shown?.let(WebSheets::hide)
        WebViews.destroy(view)
        view = null
    }

    private fun onProbe(name: String?) {
        if (finished || name == null || name !in ChallengePage.probeEvents) return
        watch.onProbe(name, clock.millis())
        if (name == "complete" || name == "interactiveEnd") poll()
    }

    private fun poll() {
        if (finished || reading) return
        tick.cancel()
        val web = view ?: return
        reading = true
        web.read(PageProbe.SNAPSHOT) { value ->
            reading = false
            if (finished) return@read
            val snapshot = PageProbe.snapshot(value)
            val step =
                if (snapshot == null) {
                    watch.onUnreadable(clock.millis())
                } else {
                    watch.onSnapshot(clock.millis(), snapshot.first, snapshot.second)
                }
            when (step) {
                ChallengeWatch.Step.Cleared -> collect(web)
                ChallengeWatch.Step.GiveUpHidden -> giveUpHidden()
                ChallengeWatch.Step.TimedOut -> end(solved = false, needsPerson = true)
                ChallengeWatch.Step.Wait -> tick.schedule(ChallengePage.POLL_MILLIS) { poll() }
            }
        }
    }

    /** The invisible attempt is over: put the page in front of the reader if the caller allows it, else report what it needs. */
    private fun giveUpHidden() {
        val web = view ?: return
        if (shown != null) return
        if (!request.mayOpenBrowser || !WebViews.canShow) {
            end(solved = false, needsPerson = watch.needsPerson)
            return
        }
        val session =
            SheetSession(
                kind = SheetKind.Check,
                host = WebAddress.hostOf(request.origin) ?: request.origin,
                webView = web,
                onDone = { },
                // Closing it is the reader giving up, and the site still needs them.
                onClose = { end(solved = false, needsPerson = true) },
            )
        shown = session
        watch.browserShown(clock.millis())
        WebSheets.show(session)
        tick.schedule(ChallengePage.POLL_MILLIS) { poll() }
    }

    private fun collect(web: WKWebView) {
        web.read(PageProbe.COLLECT) { value ->
            if (finished) return@read
            val parts = value as? List<*>
            val sameDocument = WebAddress.sameDocument(web.URL?.absoluteString, request.url)
            val html = (parts?.getOrNull(0) as? String)?.takeIf { it.isNotEmpty() && sameDocument }
            val agent = (parts?.getOrNull(1) as? String)?.takeIf { it.isNotBlank() }
            WebCookies.forUrl(request.origin.trimEnd('/') + "/") { jar ->
                end(
                    ChallengeResult(
                        solved = true,
                        html = html,
                        cookieHeader = jar.header,
                        userAgent = agent,
                        cookieExpiresAtEpochMillis = jar.expiryOf(CLEARANCE),
                    ),
                )
            }
        }
    }

    private fun end(
        solved: Boolean,
        needsPerson: Boolean,
    ) = end(ChallengeResult(solved = solved, needsPerson = needsPerson))

    private fun end(result: ChallengeResult) {
        if (finished) return
        finished = true
        tick.cancel()
        shown?.let(WebSheets::hide)
        WebViews.destroy(view)
        view = null
        callback.onResult(result)
    }

    private companion object {
        const val CLEARANCE = "cf_clearance"
    }
}
