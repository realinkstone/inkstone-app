package moe.boundless.data.sources.fakes

import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.BrowserDataClearedCallback
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.CookieHeaderCallback
import moe.boundless.core.webview.LoginCallback
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.LoginResult
import moe.boundless.core.webview.PageClosedCallback
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import moe.boundless.core.webview.WebViewHost

/**
 * A [WebViewHost] with no browser. It keeps every call and its callback, and a test finishes each one when it wants to,
 * which is how a test checks queueing, de-duplication and timeouts.
 */
internal class FakeWebViewHost(
    override val userAgent: String = "FakeWebView/1.0",
) : WebViewHost {
    class Pending<R, C>(
        val request: R,
        val callback: C,
    ) {
        var cancelled = false
            private set

        fun cancel() {
            cancelled = true
        }
    }

    val challenges = mutableListOf<Pending<ChallengeRequest, ChallengeCallback>>()
    val scripts = mutableListOf<Pending<ScriptRequest, ScriptCallback>>()
    val pages = mutableListOf<Pending<String, PageClosedCallback>>()
    val logins = mutableListOf<Pending<LoginRequest, LoginCallback>>()
    val clears = mutableListOf<Pending<Unit, BrowserDataClearedCallback>>()

    /** What the web view's cookie store holds for any address, and the addresses it was asked for. */
    var liveCookie: String? = null
    val cookieAsks = mutableListOf<String>()

    override fun solveChallenge(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable = track(challenges, Pending(request, callback))

    override fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable = track(scripts, Pending(request, callback))

    override fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable = track(pages, Pending(url, callback))

    override fun captureLogin(
        request: LoginRequest,
        callback: LoginCallback,
    ): Cancellable = track(logins, Pending(request, callback))

    override fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable = track(clears, Pending(Unit, callback))

    override fun cookieHeaderFor(
        url: String,
        callback: CookieHeaderCallback,
    ): Cancellable {
        cookieAsks += url
        callback.onHeader(liveCookie)
        return Cancellable { }
    }

    private fun <R, C> track(
        into: MutableList<Pending<R, C>>,
        pending: Pending<R, C>,
    ): Cancellable {
        into += pending
        return Cancellable { pending.cancel() }
    }

    fun finishChallenge(
        index: Int,
        result: ChallengeResult,
    ) = challenges[index].callback.onResult(result)

    fun finishScript(
        index: Int,
        result: ScriptResult,
    ) = scripts[index].callback.onResult(result)

    fun closePage(index: Int) = pages[index].callback.onClosed()

    fun finishLogin(
        index: Int,
        result: LoginResult,
    ) = logins[index].callback.onResult(result)

    fun finishClear(
        index: Int,
        cleared: Boolean,
    ) = clears[index].callback.onCleared(cleared)
}
