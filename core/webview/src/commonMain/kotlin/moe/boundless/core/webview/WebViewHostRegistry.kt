package moe.boundless.core.webview

import moe.boundless.core.common.Cancellable
import kotlin.concurrent.Volatile

/** The host used until the UI installs one: every check fails at once and every script reports that no browser exists. */
public object NoWebViewHost : WebViewHost {
    override val userAgent: String = "Mozilla/5.0 (compatible)"

    override fun solveChallenge(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        callback.onResult(ChallengeResult(solved = false))
        return Cancellable { }
    }

    override fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable {
        callback.onResult(ScriptResult.Failure("No web view is available."))
        return Cancellable { }
    }

    override fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable {
        callback.onClosed()
        return Cancellable { }
    }

    override fun captureLogin(
        request: LoginRequest,
        callback: LoginCallback,
    ): Cancellable {
        callback.onResult(LoginResult(captured = false))
        return Cancellable { }
    }

    // No web view was ever opened, so it holds nothing to clear.
    override fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable {
        callback.onCleared(true)
        return Cancellable { }
    }
}

/** Holds the installed [WebViewHost]. The UI sets it once at start up, before any source runs. */
public class WebViewHostRegistry {
    @Volatile
    public var host: WebViewHost = NoWebViewHost
}
