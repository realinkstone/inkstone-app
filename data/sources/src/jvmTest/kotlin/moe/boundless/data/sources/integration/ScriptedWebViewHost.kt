package moe.boundless.data.sources.integration

import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.BrowserDataClearedCallback
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.LoginCallback
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.LoginResult
import moe.boundless.core.webview.PageClosedCallback
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.WebViewHost
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.Volatile

/**
 * A browser that answers a security check at once with whatever the test set, and never finishes a script, which is how a
 * test sees a script wait out its own timeout. It records every call, from any thread.
 */
internal class ScriptedWebViewHost(
    override val userAgent: String = "ScriptedWebView/1.0",
) : WebViewHost {
    /** What a security check ends with. The default clears it with a clearance cookie. */
    @Volatile
    var challengeResult: ChallengeResult =
        ChallengeResult(
            solved = true,
            html = "<html><body>cleared</body></html>",
            cookieHeader = "cf_clearance=cleared",
            userAgent = "ScriptedWebView/1.0",
            cookieExpiresAtEpochMillis = null,
        )

    val challenges = CopyOnWriteArrayList<ChallengeRequest>()
    val scripts = CopyOnWriteArrayList<ScriptRequest>()
    val clears = CopyOnWriteArrayList<Unit>()

    override fun solveChallenge(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        challenges += request
        callback.onResult(challengeResult)
        return Cancellable { }
    }

    override fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable {
        scripts += request
        return Cancellable { }
    }

    override fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable = Cancellable { }

    override fun captureLogin(
        request: LoginRequest,
        callback: LoginCallback,
    ): Cancellable {
        callback.onResult(LoginResult(captured = false))
        return Cancellable { }
    }

    override fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable {
        clears += Unit
        callback.onCleared(true)
        return Cancellable { }
    }
}
