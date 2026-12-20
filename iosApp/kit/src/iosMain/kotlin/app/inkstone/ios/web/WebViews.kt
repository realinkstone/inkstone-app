@file:OptIn(ExperimentalForeignApi::class)

package app.inkstone.ios.web

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSError
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.setValue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.WebKit.WKContentWorld
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.WebKit.WKWindowFeatures
import platform.darwin.NSObject

/** Making, hiding and throwing away the web views. Main queue only. */
internal object WebViews {
    /** A normal phone sized viewport: a tiny or zero one is itself a signal that a bot is looking. */
    private const val VIEWPORT_WIDTH = 400.0
    private const val VIEWPORT_HEIGHT = 800.0

    /** Almost, but not quite, invisible: WebKit slows a page it takes for hidden. */
    private const val PARKED_ALPHA = 0.01

    /** WebKit's code for a load a policy decision stopped, which is not a failure of the page. */
    private const val FRAME_LOAD_INTERRUPTED = 102L

    /**
     * A web view over the shared website data store (the cookies every solve, login, script and sniff share), browsing as [agent].
     * [setUp] adds scripts and handlers before the view exists, so a document start script is in place for the first page.
     */
    fun create(
        agent: String,
        setUp: (WKWebViewConfiguration) -> Unit = {},
    ): WKWebView {
        val config = WKWebViewConfiguration()
        config.websiteDataStore = WKWebsiteDataStore.defaultDataStore()
        config.userContentController = WKUserContentController()
        config.allowsInlineMediaPlayback = true
        config.allowsPictureInPictureMediaPlayback = false
        config.allowsAirPlayForMediaPlayback = false
        setUp(config)
        val view = WKWebView(frame = CGRectMake(0.0, 0.0, VIEWPORT_WIDTH, VIEWPORT_HEIGHT), configuration = config)
        if (agent.isNotBlank() && !WebAgent.isFallback(agent)) view.customUserAgent = agent
        return view
    }

    /** Puts [view] in the app's window, behind everything and nearly transparent, so WebKit runs it at full speed out of sight. */
    fun park(view: WKWebView) {
        view.alpha = PARKED_ALPHA
        view.userInteractionEnabled = false
        view.setFrame(CGRectMake(0.0, 0.0, VIEWPORT_WIDTH, VIEWPORT_HEIGHT))
        val window = keyWindow() ?: return
        window.insertSubview(view, atIndex = 0)
    }

    /** Takes [view] out of the window and lets go of everything it holds. Safe on a view that was never shown. */
    fun destroy(view: WKWebView?) {
        view ?: return
        view.stopLoading()
        view.navigationDelegate = null
        view.UIDelegate = null
        view.configuration.userContentController.removeAllScriptMessageHandlers()
        view.configuration.userContentController.removeAllUserScripts()
        view.removeFromSuperview()
    }

    /** A script that runs before the page's own, in [world]. */
    fun documentStart(
        config: WKWebViewConfiguration,
        source: String,
        mainFrameOnly: Boolean,
        world: WKContentWorld = WKContentWorld.pageWorld,
    ) {
        config.userContentController.addUserScript(
            WKUserScript(
                source = source,
                injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                forMainFrameOnly = mainFrameOnly,
                inContentWorld = world,
            ),
        )
    }

    /** Loads [url], with a Referer when one is given. False when [url] is not an address. */
    fun load(
        view: WKWebView,
        url: String,
        referer: String? = null,
    ): Boolean {
        val address = NSURL.URLWithString(url) ?: return false
        val request = NSMutableURLRequest.requestWithURL(address)
        if (!referer.isNullOrBlank()) request.setValue(referer, forHTTPHeaderField = "Referer")
        view.loadRequest(request)
        return true
    }

    /** True for a load that really failed, not one cancelled by a newer navigation or a policy decision. */
    fun isRealFailure(error: NSError): Boolean {
        if (error.domain == NSURLErrorDomain && error.code == NSURLErrorCancelled) return false
        if (error.domain == "WebKitErrorDomain" && error.code == FRAME_LOAD_INTERRUPTED) return false
        return true
    }

    /** The window of the app in front, or any window it has. */
    fun keyWindow(): UIWindow? {
        val scenes =
            UIApplication.sharedApplication.connectedScenes
                .filterIsInstance<UIWindowScene>()
                .sortedBy { if (it.activationState == UISceneActivationStateForegroundActive) 0 else 1 }
        for (scene in scenes) {
            scene.keyWindow?.let { return it }
        }
        return scenes.flatMap { it.windows.filterIsInstance<UIWindow>() }.firstOrNull()
    }

    /** True while the app is on screen with a window, which is when a page can be put in front of the reader. */
    val canShow: Boolean
        get() =
            UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateBackground &&
                keyWindow()?.rootViewController != null
}

/** Runs [script] and hands back what it gave, as WebKit converts it (a string, a list, a map), or null on any error. */
internal fun WKWebView.read(
    script: String,
    world: WKContentWorld = WKContentWorld.defaultClientWorld,
    done: (Any?) -> Unit,
) {
    evaluateJavaScript(script, inFrame = null, inContentWorld = world) { result, error ->
        done(if (error != null) null else result)
    }
}

/** The navigation events a run cares about, as plain functions. WebKit holds its delegate weakly, so the run keeps this object. */
internal class NavigationEvents(
    /** A navigation the page wants to make. False cancels it. */
    private val allowAction: (WKNavigationAction) -> Boolean = { true },
    /** The answer of a frame's navigation, before it is shown. False cancels it. */
    private val allowResponse: (WKNavigationResponse) -> Boolean = { true },
    private val finished: () -> Unit = {},
    /** The main frame's load failed for real ([WebViews.isRealFailure]). */
    private val failed: (NSError) -> Unit = {},
    /** The page's process ended (it crashed or was killed for memory). */
    private val terminated: () -> Unit = {},
) : NSObject(),
    WKNavigationDelegateProtocol {
    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        val allowed = allowAction(decidePolicyForNavigationAction)
        decisionHandler(
            if (allowed) {
                WKNavigationActionPolicy.WKNavigationActionPolicyAllow
            } else {
                WKNavigationActionPolicy.WKNavigationActionPolicyCancel
            },
        )
    }

    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationResponse: WKNavigationResponse,
        decisionHandler: (WKNavigationResponsePolicy) -> Unit,
    ) {
        val allowed = allowResponse(decidePolicyForNavigationResponse)
        decisionHandler(
            if (allowed) {
                WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow
            } else {
                WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel
            },
        )
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFinishNavigation: WKNavigation?,
    ) = finished()

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailProvisionalNavigation: WKNavigation?,
        withError: NSError,
    ) {
        if (WebViews.isRealFailure(withError)) failed(withError)
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailNavigation: WKNavigation?,
        withError: NSError,
    ) {
        if (WebViews.isRealFailure(withError)) failed(withError)
    }

    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) = terminated()
}

/** Forwards what a page posts to a named handler. WebKit holds it strongly until [WebViews.destroy] removes it. */
internal class MessageHandler(
    private val onMessage: (WKScriptMessage) -> Unit,
) : NSObject(),
    WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) = onMessage(didReceiveScriptMessage)
}

/** Keeps a page that wants a new window in the same view, as the phone's other web views do. */
internal class SameWindow :
    NSObject(),
    WKUIDelegateProtocol {
    override fun webView(
        webView: WKWebView,
        createWebViewWithConfiguration: WKWebViewConfiguration,
        forNavigationAction: WKNavigationAction,
        windowFeatures: WKWindowFeatures,
    ): WKWebView? {
        if (forNavigationAction.targetFrame == null) webView.loadRequest(forNavigationAction.request)
        return null
    }
}

/** Small helpers on addresses, the way WebKit sees them. */
internal object WebAddress {
    /** `scheme://host[:port]` of [url], or null when it has none. */
    fun originOf(url: String?): String? {
        val address = url?.let { NSURL.URLWithString(it) } ?: return null
        val scheme = address.scheme ?: return null
        val host = address.host ?: return null
        val port = address.port?.let { ":$it" }.orEmpty()
        return "$scheme://$host$port"
    }

    fun hostOf(url: String?): String? = url?.let { NSURL.URLWithString(it) }?.host

    /** Whether two addresses are the same page: the same host and path, a trailing slash ignored. */
    fun sameDocument(
        current: String?,
        asked: String,
    ): Boolean {
        val a = current?.let { NSURL.URLWithString(it) } ?: return false
        val b = NSURL.URLWithString(asked) ?: return false
        return a.host.equals(b.host, ignoreCase = true) && a.path.orEmpty().trimEnd('/') == b.path.orEmpty().trimEnd('/')
    }
}

/** The scripts that read a page. They only read: nothing here posts, clicks or touches a check. */
internal object PageProbe {
    /** The name the check frame's events come in under, in the app's own script world, which the page cannot see. */
    const val PROBE = "inkstoneProbe"

    /** One read of the page: its title and the length of its HTML. */
    const val SNAPSHOT =
        "[document.title || '', String(document.documentElement ? document.documentElement.outerHTML.length : 0)]"

    /** The page and agent a cleared check reports. */
    const val COLLECT = "[document.documentElement ? document.documentElement.outerHTML : '', navigator.userAgent]"

    /** Forwards only the names Cloudflare's own challenge frame posts. It never posts to, clicks or touches the frame. */
    const val LISTENER =
        "(function(){if(window.__inkProbe)return;window.__inkProbe=true;addEventListener('message',function(e){var d=e.data;" +
            "if(d&&d.source==='cloudflare-challenge'&&typeof d.event==='string'){" +
            "try{window.webkit.messageHandlers.$PROBE.postMessage(d.event);}catch(x){}}});})();"

    /** The title and HTML length of a [SNAPSHOT] reading, or null when the page could not be read. */
    fun snapshot(value: Any?): Pair<String, Int>? {
        val parts = value as? List<*> ?: return null
        val title = parts.getOrNull(0) as? String ?: return null
        val length = (parts.getOrNull(1) as? String)?.toIntOrNull() ?: return null
        return title to length
    }
}
