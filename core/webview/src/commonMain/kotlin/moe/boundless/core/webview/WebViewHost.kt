package moe.boundless.core.webview

import moe.boundless.core.common.Cancellable

/** Called when the reader closes a page shown with [WebViewHost.showPage]. */
public fun interface PageClosedCallback {
    public fun onClosed()
}

/** Receives the end of [WebViewHost.cookieHeaderFor], once, on any thread. [header] is null when the web view holds none for the address. */
public fun interface CookieHeaderCallback {
    public fun onHeader(header: String?)
}

/** Receives the end of [WebViewHost.clearBrowserData], once, on any thread. [cleared] is false when the platform refused. */
public fun interface BrowserDataClearedCallback {
    public fun onCleared(cleared: Boolean)
}

/**
 * Everything the source engine needs a real browser for. The app's UI layer implements this once per platform (an
 * Android WebView, a WKWebView) and installs it in [WebViewHostRegistry]; the engine never touches a web view itself.
 * The implementations belong to a later UI slice: until one is installed, [NoWebViewHost] fails every request.
 *
 * The shared code guarantees the host is asked for **one thing at a time per method**: it queues, de-duplicates and
 * times out before it calls. Methods may be called on any thread, so a host moves to its main thread itself. All
 * results are callbacks, not suspend functions, so Swift implements this without coroutines. Each method returns a
 * handle: cancelling it means nobody waits any more (every waiter timed out), so the host stops, closes any sheet or
 * web view, and need not call back. A callback that still arrives after a cancel is ignored.
 */
public interface WebViewHost {
    /**
     * The device WebView's own user agent. A source request presents the live session's agent first, then the source's
     * own non blank one, and this one only when neither exists, never the HTTP library's. A Cloudflare solve always runs
     * under it, whatever agent the source named, and the session it saves records the agent the browser really used.
     */
    public val userAgent: String

    /**
     * Opens [request] URL in a web view with [ChallengeRequest.userAgent], waits for the site's check to clear
     * (try invisibly for about 30 seconds, then a visible sheet the reader can tap through), and reports the cookies.
     * The title "Just a moment..." means the check is still showing.
     */
    public fun solveChallenge(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable

    /**
     * Runs a script in an off-screen web view. If the page still shows a check when it loads, [challenges] may be
     * asked to clear it and the page reloaded before the script runs. Reports through [callback] exactly once.
     */
    public fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable

    /** Shows [url] to the reader (a sheet or window) and calls [callback] when they close it. */
    public fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable

    /**
     * Shows the site's own page so the reader can log in as they would in a browser, with a Done button. On Done it
     * reads every cookie the web view holds for [LoginRequest.origin] from the platform's shared cookie store, which is
     * the same store a Cloudflare solve reads, so a later solve carries the login forward. With no cookie yet it keeps
     * the page open and tells the reader to log in and tap Done again. Closing the page reports a result that is not
     * [LoginResult.captured].
     */
    public fun captureLogin(
        request: LoginRequest,
        callback: LoginCallback,
    ): Cancellable

    /**
     * Deletes everything the web view kept on its own: the shared cookie store, web storage (local storage, IndexedDB,
     * caches) and saved HTTP credentials. "Clear saved logins and browser data" needs it, because a later Cloudflare
     * solve or login capture reads that shared cookie store, so a login forgotten only in the app's own session store
     * would come back on the next solve. Reports [BrowserDataClearedCallback.onCleared] exactly once, false when any part
     * could not be cleared. Cancelling the handle means nobody waits any more.
     */
    public fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable

    /**
     * The `Cookie` header the web view would send to [url] right now, built from its shared cookie store (the one a solve, a
     * login and a script run all use), with the cookies the page's own script set, `HttpOnly` ones included, and only the ones that
     * apply to the address (host, path, `Secure`, not expired). Null when it holds none. A picture host that answers 403 without a cookie
     * the site's script set needs it, and the cookie may live only minutes, so it is read when the request is made. Reports exactly
     * once. The default holds none, for a host with no web view to ask.
     */
    public fun cookieHeaderFor(
        url: String,
        callback: CookieHeaderCallback,
    ): Cancellable {
        callback.onHeader(null)
        return Cancellable { }
    }
}
