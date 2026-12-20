package app.inkstone.ios.web

import moe.boundless.core.webview.LoginCallback
import moe.boundless.core.webview.LoginResult
import moe.boundless.core.webview.PageClosedCallback
import platform.WebKit.WKWebView

/**
 * A page for the reader, or a site's login page, in a sheet. Done on a plain page closes it. Done on a login reads the cookies of
 * the origin from the shared store, and with none keeps the page open and says so. Close is the reader backing out. Main queue only.
 */
internal class PageRun(
    private val url: String,
    private val origin: String?,
    private val userAgent: String,
    private val onPageClosed: PageClosedCallback?,
    private val onLogin: LoginCallback?,
) {
    private var view: WKWebView? = null
    private var windows: SameWindow? = null
    private var session: SheetSession? = null
    private var finished = false
    private var checking = false

    fun start() {
        if (finished) return
        val web = WebViews.create(userAgent)
        view = web
        // A login that opens its provider in a new window stays in this one.
        val sameWindow = SameWindow()
        windows = sameWindow
        web.UIDelegate = sameWindow
        web.allowsBackForwardNavigationGestures = true
        WebViews.load(web, url)
        val shownSession =
            SheetSession(
                kind = if (onLogin != null) SheetKind.Login else SheetKind.Page,
                host = WebAddress.hostOf(url) ?: url,
                webView = web,
                onDone = ::done,
                onClose = ::close,
            )
        session = shownSession
        WebSheets.show(shownSession)
    }

    fun cancel() {
        if (finished) return
        finish()
    }

    private fun close() {
        if (finished) return
        finish()
        onPageClosed?.onClosed()
        onLogin?.onResult(LoginResult(captured = false))
    }

    private fun done() {
        if (finished || checking) return
        val login = onLogin
        val web = view
        if (login == null || origin == null || web == null) {
            close()
            return
        }
        checking = true
        WebCookies.forUrl(origin.trimEnd('/') + "/") { jar ->
            val header = jar.header
            if (finished) return@forUrl
            if (header == null) {
                checking = false
                session?.hint = WebSheets.LOGIN_MISSING
                return@forUrl
            }
            web.read("navigator.userAgent") { agent ->
                if (finished) return@read
                finish()
                login.onResult(
                    LoginResult(
                        captured = true,
                        cookieHeader = header,
                        userAgent = (agent as? String)?.takeIf { it.isNotBlank() },
                        longestCookieExpiresAtEpochMillis = jar.longestExpiry,
                    ),
                )
            }
        }
    }

    private fun finish() {
        finished = true
        session?.let(WebSheets::hide)
        WebViews.destroy(view)
        view = null
    }
}
