package moe.boundless.desktop.webview

import moe.boundless.core.webview.LoginCallback
import moe.boundless.core.webview.LoginResult
import moe.boundless.core.webview.PageClosedCallback

/**
 * A page for the reader, or a login. A window opens on [url] with a Done button. Done on a plain page just closes it. On a login it
 * reads the cookies the browser holds for [origin]; with none it keeps the page open and says so, and with some it reports them
 * with the agent the browser used and the longest expiry among them. Closing the window gives up. Every method runs on the host's
 * thread.
 */
internal class PageRun(
    private val context: HostContext,
    private val url: String,
    private val origin: String?,
    private val userAgent: String,
    private val onPageClosed: PageClosedCallback?,
    private val onLogin: LoginCallback?,
) : LockableRun {
    private var page: BrowserPage? = null
    private var finished = false
    private var reading = false

    private val listener =
        object : PageListener {
            override fun onLoaded(url: String) = Unit

            // The window stays up and shows the browser's own error page, so the reader can see what went wrong and retry.
            override fun onLoadFailed(
                url: String,
                message: String,
            ) = Unit

            override fun onFailed(message: String) =
                context.scheduler.post {
                    context.errors.warn("A page for the reader could not be shown: $message")
                    close()
                }

            override fun onDone() = context.scheduler.post { done() }

            override fun onWindowClosed() = context.scheduler.post { close() }
        }

    fun start() {
        if (finished) return
        val kind = if (onLogin != null) WindowKind.Login else WindowKind.Page
        val host = HostJson.hostOf(url) ?: url
        val opened = context.pages.create(PageSpec(context.agentOverride(userAgent), WindowSpec(kind, host)), listener)
        page = opened
        if (kind == WindowKind.Login) opened.setHint(WebViewText.LOGIN_INSTRUCTION)
        opened.load(url)
    }

    override val isFinished: Boolean get() = finished

    // The app locked: the window closes and the reader gave up, with no cookies read.
    override fun lock() = close()

    fun cancel() {
        if (finished) return
        finished = true
        page?.close()
    }

    private fun close() {
        if (finished) return
        finish()
        onPageClosed?.onClosed()
        onLogin?.onResult(LoginResult(captured = false))
    }

    private fun finish() {
        finished = true
        page?.close()
    }

    /** Done on a plain page just closes it. On a login it reads the cookies, and with none keeps the page open and says so. */
    private fun done() {
        if (finished || reading) return
        val login = onLogin
        val current = page
        if (login == null || origin == null || current == null) {
            close()
            return
        }
        reading = true
        current.cookies(origin) { cookies ->
            context.scheduler.post {
                if (finished) return@post
                if (cookies.isNullOrEmpty()) {
                    reading = false
                    current.setHint(WebViewText.LOGIN_MISSING)
                    return@post
                }
                current.evaluate(PageScripts.USER_AGENT) { read ->
                    context.scheduler.post {
                        if (finished) return@post
                        finish()
                        login.onResult(
                            LoginResult(
                                captured = true,
                                cookieHeader = HostJson.cookieHeader(cookies),
                                userAgent = read.value?.takeIf { it.isNotBlank() },
                                longestCookieExpiresAtEpochMillis = cookies.mapNotNull { it.expiresAtEpochMillis }.maxOrNull(),
                            ),
                        )
                    }
                }
            }
        }
    }
}
