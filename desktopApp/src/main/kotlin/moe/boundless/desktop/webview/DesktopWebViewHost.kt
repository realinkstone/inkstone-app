package moe.boundless.desktop.webview

import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.webview.BrowserDataClearedCallback
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.LoginCallback
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.PageClosedCallback
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.WebViewHost

/**
 * The Windows [WebViewHost]: security checks, scripts, the reader's login and plain pages, all in the Edge or Chrome of the PC (or, on
 * a PC with neither, in the optional Chromium component that is downloaded on first need). It follows `docs/design/source-engine.md` section 13, as the Android host does. The host holds no browser itself: each
 * request is a run (a state machine on one thread) that drives a [BrowserPage], so the rules are the same whatever draws the page.
 *
 * The shared code calls from any thread, so each entry point moves to the host's thread and a returned handle moves its cancel
 * there too.
 */
internal class DesktopWebViewHost(
    private val pages: BrowserPages,
    private val scheduler: HostScheduler,
    override val userAgent: String,
    appVisible: () -> Boolean,
    errors: ErrorLog,
) : WebViewHost {
    private val context = HostContext(pages, scheduler, userAgent, appVisible, errors)
    private val active = LinkedHashSet<LockableRun>()

    init {
        BrowserLock.onLock { scheduler.post { lockAll() } }
    }

    // Runs on the host's thread. A request that comes while the app is locked fails at once, so no window opens over the lock.
    private fun begin(
        run: LockableRun,
        start: () -> Unit,
    ) {
        if (BrowserLock.locked) {
            run.lock()
            return
        }
        active.removeAll { it.isFinished }
        active += run
        start()
    }

    private fun lockAll() {
        val runs = active.toList()
        active.clear()
        runs.forEach { it.lock() }
    }

    override fun solveChallenge(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        val run = CheckRun(context, request, callback)
        scheduler.post { begin(run) { run.start() } }
        return Cancellable { scheduler.post { run.cancel() } }
    }

    override fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable {
        val run = ScriptRun(context, request, challenges, callback)
        scheduler.post { begin(run) { run.start() } }
        return Cancellable { scheduler.post { run.cancel() } }
    }

    override fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable {
        val run = PageRun(context, url = url, origin = null, userAgent = userAgent, onPageClosed = callback, onLogin = null)
        scheduler.post { begin(run) { run.start() } }
        return Cancellable { scheduler.post { run.cancel() } }
    }

    override fun captureLogin(
        request: LoginRequest,
        callback: LoginCallback,
    ): Cancellable {
        val run =
            PageRun(
                context,
                url = request.url,
                origin = request.origin,
                userAgent = request.userAgent,
                onPageClosed = null,
                onLogin = callback,
            )
        scheduler.post { begin(run) { run.start() } }
        return Cancellable { scheduler.post { run.cancel() } }
    }

    override fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable {
        pages.clearData { cleared -> callback.onCleared(cleared) }
        return Cancellable { }
    }
}
