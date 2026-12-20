package app.inkstone.ios.web.sniff

import app.inkstone.ios.web.MainTimer
import app.inkstone.ios.web.MessageHandler
import app.inkstone.ios.web.NavigationEvents
import app.inkstone.ios.web.PageProbe
import app.inkstone.ios.web.SheetKind
import app.inkstone.ios.web.SheetSession
import app.inkstone.ios.web.Stopwatch
import app.inkstone.ios.web.WebCookies
import app.inkstone.ios.web.WebSheets
import app.inkstone.ios.web.WebViews
import app.inkstone.ios.web.onMain
import app.inkstone.ios.web.read
import kotlinx.coroutines.suspendCancellableCoroutine
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeWatch
import moe.boundless.core.webview.EmbedSniffer
import moe.boundless.core.webview.SniffFailure
import moe.boundless.core.webview.SniffGuards
import moe.boundless.core.webview.SniffRequest
import moe.boundless.core.webview.SniffResult
import moe.boundless.core.webview.SniffedMedia
import platform.WebKit.WKAudiovisualMediaTypeNone
import platform.WebKit.WKContentRuleList
import platform.WebKit.WKContentWorld
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKWebView
import kotlin.coroutines.resume

/**
 * The iPhone [EmbedSniffer]: opens a player page in a WKWebView out of sight and reports the first media file the page asks for.
 * One web view per run, made and thrown away on the main queue, at a phone sized viewport, over the shared cookie store (a check
 * the viewer cleared carries over).
 *
 * WKWebView shows an app none of the requests a page makes, so the page reports them itself ([SniffScripts]): a script that runs
 * before the page's own, in every frame, passes on what it fetches, what it gives a video and what it loaded. The navigation
 * delegate also sees every frame's answer, and an answer of a media type ends the run there (and is not loaded, so a one time
 * address is not used up). Ad and tracker hosts are blocked ([SniffBlocker]), playback is started muted, and popups, downloads and
 * navigations off the page's site are refused. A page the viewer has to work on ([SniffRequest.assisted]) is shown in a sheet,
 * where nothing is started or clicked for them; closing it ends the run as [SniffFailure.Cancelled].
 */
internal class IosEmbedSniffer : EmbedSniffer {
    override suspend fun sniff(request: SniffRequest): SniffResult =
        suspendCancellableCoroutine { continuation ->
            val run = SniffRun(request) { result -> if (continuation.isActive) continuation.resume(result) }
            continuation.invokeOnCancellation { onMain { run.cancel() } }
            onMain { SniffBlocker.whenReady { blocker -> run.start(blocker) } }
        }
}

/** One run. Main queue only. */
private class SniffRun(
    private val request: SniffRequest,
    private val report: (SniffResult) -> Unit,
) {
    private val page = parseWebUrl(request.pageUrl)
    private val pageHost = page?.host.orEmpty()
    private val navigation = SniffNavigation(request.allowedHosts)
    private val watch = ChallengeWatch()
    private val tick = MainTimer()
    private val deadline = MainTimer()
    private var clock = Stopwatch()
    private var view: WKWebView? = null
    private var events: NavigationEvents? = null
    private var sheet: SheetSession? = null
    private var finished = false
    private var claimed = false
    private var refused = 0
    private var pageLoaded = false
    private var showingCheck = false
    private var reading = false
    private var lastStartAt = 0L

    fun start(blocker: WKContentRuleList?) {
        if (finished) return
        if (page == null) {
            finish(SniffResult.Failed(SniffFailure.Blocked))
            return
        }
        if (request.assisted && !WebViews.canShow) {
            // There is nobody to show the page to.
            finish(SniffResult.Failed(SniffFailure.Unsupported))
            return
        }
        clock = Stopwatch()
        val sniff = MessageHandler(::onReport)
        val probe = MessageHandler { message -> onProbe(message.body as? String) }
        val web =
            WebViews.create(request.userAgent) { config ->
                config.mediaTypesRequiringUserActionForPlayback = WKAudiovisualMediaTypeNone
                config.preferences.javaScriptCanOpenWindowsAutomatically = false
                // The page's own host is never blocked, so a page on a listed host gets no blocker at all.
                if (blocker != null && !SniffGuards.isIgnoredHost(pageHost)) config.userContentController.addContentRuleList(blocker)
                config.userContentController.addScriptMessageHandler(sniff, WKContentWorld.pageWorld, SniffScripts.HANDLER)
                WebViews.documentStart(config, SniffScripts.documentStart(request.assisted), mainFrameOnly = false)
                config.userContentController.addScriptMessageHandler(probe, WKContentWorld.defaultClientWorld, PageProbe.PROBE)
                WebViews.documentStart(config, PageProbe.LISTENER, mainFrameOnly = true, world = WKContentWorld.defaultClientWorld)
            }
        view = web
        val delegate =
            NavigationEvents(
                allowAction = ::allowAction,
                allowResponse = ::allowResponse,
                finished = { onLoaded(web) },
                // The page itself did not come; a failed picture or script does not matter.
                failed = { if (!claimed) finish(SniffResult.Failed(SniffFailure.NoStream)) },
                terminated = { finish(SniffResult.Failed(SniffFailure.NoStream)) },
            )
        events = delegate
        web.navigationDelegate = delegate
        // The caller's time is the whole run, and a run never hangs.
        deadline.schedule(request.timeoutMillis) { if (!claimed) finish(SniffResult.Failed(timeUp())) }
        if (request.assisted) {
            val session =
                SheetSession(
                    kind = SheetKind.Player,
                    host = pageHost,
                    webView = web,
                    onDone = { },
                    // The viewer closing the page they were asked to work in is them giving up.
                    onClose = { if (!claimed) finish(SniffResult.Failed(SniffFailure.Cancelled)) },
                )
            sheet = session
            WebSheets.show(session)
        } else {
            WebViews.park(web)
            tick.schedule(ChallengePage.POLL_MILLIS) { poll() }
        }
        WebViews.load(web, request.pageUrl, request.referer)
    }

    fun cancel() {
        if (finished) return
        finished = true
        stop()
    }

    // A top level navigation the guards refuse is stopped; a new window is never opened.
    private fun allowAction(action: WKNavigationAction): Boolean {
        if (finished) return false
        val url =
            action.request.URL
                ?.absoluteString
                .orEmpty()
        val frame = action.targetFrame
        if (action.shouldPerformDownload) {
            refused++
            return false
        }
        if (frame == null) return false
        if (!frame.mainFrame) return url.isEmpty() || parseWebUrl(url) != null || isLocal(url)
        if (navigation.allows(url)) return true
        onRefused()
        return false
    }

    // A frame's answer: a media type ends the run with it and is not loaded; one the view cannot show is a download, refused.
    private fun allowResponse(response: WKNavigationResponse): Boolean {
        if (finished || claimed) return false
        val url =
            response.response.URL
                ?.absoluteString
                .orEmpty()
        val verdict = SniffRequests.verdict(url, response.response.MIMEType, pageHost)
        if (verdict is RequestVerdict.Media) {
            claim(verdict.media, frameUrl = null)
            return false
        }
        if (!response.canShowMIMEType) {
            refused++
            return false
        }
        return true
    }

    private fun isLocal(url: String): Boolean = LOCAL_SCHEMES.any { url.startsWith(it, ignoreCase = true) }

    private fun onReport(message: WKScriptMessage) {
        if (finished || claimed) return
        val body = message.body as? Map<*, *> ?: return
        val url = body["u"] as? String ?: return
        val type = (body["t"] as? String)?.takeIf { it.isNotEmpty() }
        if (url.length > MAX_LENGTH || parseWebUrl(url) == null) return
        val verdict = SniffRequests.verdict(url, type, pageHost) as? RequestVerdict.Media ?: return
        // The frame that asked, when it is not the page: the media host answers that frame, not the page around it.
        val frame =
            message.frameInfo
                .takeIf { !it.mainFrame }
                ?.request
                ?.URL
                ?.absoluteString
                ?.takeIf { parseWebUrl(it) != null }
        claim(verdict.media, frame)
    }

    private fun claim(
        media: SniffedMedia,
        frameUrl: String?,
    ) {
        if (claimed || finished) return
        claimed = true
        WebCookies.forUrl(media.url) { jar ->
            finish(SniffResult.Found(listOf(media.copy(cookieHeader = jar.header, frameUrl = frameUrl))))
        }
    }

    // A navigation the guards refused. During the first chain the page itself cannot be reached, so the run ends at once.
    private fun onRefused() {
        refused++
        if (navigation.firstChain) onMain { finish(SniffResult.Failed(SniffFailure.Blocked)) }
    }

    private fun onLoaded(web: WKWebView) {
        if (finished) return
        if (!pageLoaded) {
            pageLoaded = true
            navigation.settle(web.URL?.absoluteString.orEmpty())
        }
        if (!request.assisted && !showingCheck) startPlayback(web)
    }

    private fun onProbe(name: String?) {
        if (finished || name == null || name !in ChallengePage.probeEvents) return
        watch.onProbe(name, clock.millis())
    }

    private fun startPlayback(web: WKWebView) {
        lastStartAt = clock.millis()
        web.evaluateJavaScript(SniffScripts.start(), inFrame = null, inContentWorld = WKContentWorld.pageWorld, completionHandler = null)
    }

    // One tick: read the page for a security check, and start playback again when it has been a while and none shows.
    private fun poll() {
        if (finished) return
        val web = view ?: return
        tick.schedule(ChallengePage.POLL_MILLIS) { poll() }
        if (reading) return
        reading = true
        web.read(PageProbe.SNAPSHOT) { value ->
            reading = false
            if (finished) return@read
            val snapshot = PageProbe.snapshot(value)
            showingCheck = snapshot != null && ChallengePage.isChallengeTitle(snapshot.first)
            val step =
                if (snapshot == null) {
                    watch.onUnreadable(clock.millis())
                } else {
                    watch.onSnapshot(clock.millis(), snapshot.first, snapshot.second)
                }
            if (step == ChallengeWatch.Step.GiveUpHidden && watch.needsPerson && showingCheck) {
                finish(SniffResult.Failed(checkFailure()))
                return@read
            }
            if (pageLoaded && !showingCheck && clock.millis() - lastStartAt >= SniffScripts.RUN_EVERY_MILLIS) startPlayback(web)
        }
    }

    private fun checkFailure(): SniffFailure.NeedsCheck {
        val current = view?.URL?.absoluteString?.let(::parseWebUrl) ?: page
        return SniffFailure.NeedsCheck(current?.origin ?: request.pageUrl)
    }

    private fun timeUp(): SniffFailure {
        val origin = if (showingCheck) checkFailure().origin else null
        return SniffEnd.failure(origin, refused, pageLoaded)
    }

    private fun finish(result: SniffResult) {
        if (finished) return
        finished = true
        stop()
        report(result)
    }

    private fun stop() {
        tick.cancel()
        deadline.cancel()
        sheet?.let(WebSheets::hide)
        sheet = null
        WebViews.destroy(view)
        view = null
    }

    private companion object {
        const val MAX_LENGTH = 4096
        val LOCAL_SCHEMES = listOf("about:", "data:", "blob:")
    }
}
