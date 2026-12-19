package moe.boundless.desktop.webview

import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import moe.boundless.core.webview.SolveReason

/**
 * One script in a page out of sight. It follows `docs/design/source-engine.md` section 13: define the report function, load the
 * page, wait out a visible check for a few seconds, then run the script once. A page that is still behind a check is handed to the
 * challenge solver once and reloaded. The script never runs twice. Every method runs on the host's thread.
 */
internal class ScriptRun(
    private val context: HostContext,
    private val request: ScriptRequest,
    private val challenges: ChallengeSolver,
    private val callback: ScriptCallback,
) : LockableRun {
    private var page: BrowserPage? = null
    private var finished = false
    private var ran = false
    private var escalated = false
    private var waitingSince = 0L
    private var challengeHandle: Cancellable? = null
    private var retry: Cancellable? = null
    private var backstop: Cancellable? = null
    private var drain: Cancellable? = null
    private var draining = false

    private val listener =
        object : PageListener {
            override fun onLoaded(url: String) =
                context.scheduler.post {
                    if (!request.allows(url)) {
                        report(ERROR, LEFT_ALLOWED_HOSTS)
                        return@post
                    }
                    if (!request.runBeforePageScripts && !ran) {
                        waitingSince = context.scheduler.now()
                        runWhenCleared()
                    }
                }

            override fun onLoadFailed(
                url: String,
                message: String,
            ) = context.scheduler.post { report(ERROR, "The page could not be loaded.") }

            override fun onFailed(message: String) =
                context.scheduler.post {
                    context.errors.warn("A page script could not run: $message")
                    report(ERROR, "browser engine stopped")
                }

            override fun onDone() = Unit

            override fun onWindowClosed() = Unit
        }

    fun start() {
        if (finished) return
        val opened = context.pages.create(PageSpec(context.agentOverride(request.userAgent)), listener)
        page = opened
        // Run before the page's own scripts, or at least define the report function before anything can call it.
        val early = if (request.runBeforePageScripts) "${PageScripts.POST_DEFINITION}\n${request.script}" else PageScripts.POST_DEFINITION
        if (request.runBeforePageScripts) ran = true
        backstop = context.scheduler.postDelayed(BACKSTOP_MILLIS) { report(ERROR, "The web view timed out.") }
        opened.runAtDocumentStart(early) { context.scheduler.post { begin(opened) } }
    }

    override val isFinished: Boolean get() = finished

    override fun lock() = report(ERROR, LOCKED)

    fun cancel() {
        if (finished) return
        finished = true
        stopTimers()
        challengeHandle?.cancel()
        page?.close()
    }

    private fun begin(opened: BrowserPage) {
        if (finished) return
        val url = request.url
        if (url != null) opened.load(url) else opened.loadHtml(request.html.orEmpty(), request.baseUrl)
        drain = context.scheduler.postDelayed(DRAIN_MILLIS) { readReports() }
    }

    /** The page reports through a queue it fills and the host empties, so the host reads it while the run lasts. */
    private fun readReports() {
        if (finished || draining) return
        val current = page ?: return
        draining = true
        current.evaluate(PageScripts.DRAIN) { read ->
            context.scheduler.post {
                draining = false
                if (finished) return@post
                val first = read.value?.let(HostJson::reports)?.firstOrNull()
                if (first != null) {
                    report(first.first, first.second)
                } else {
                    drain = context.scheduler.postDelayed(DRAIN_MILLIS) { readReports() }
                }
            }
        }
    }

    /** Runs the script once the page is not showing a check: at once, after a short wait, or after the check was cleared. */
    private fun runWhenCleared() {
        if (finished || ran) return
        val current = page ?: return
        current.evaluate(PageScripts.TITLE) { read ->
            context.scheduler.post {
                if (finished || ran) return@post
                when {
                    // The page is between documents: look again rather than run a script into nothing.
                    read.error != null -> retry = context.scheduler.postDelayed(ChallengePage.POLL_MILLIS) { runWhenCleared() }

                    !ChallengePage.isChallengeTitle(read.value.orEmpty()) -> runNow(current)

                    context.scheduler.now() - waitingSince >= QUICK_WAIT_MILLIS -> escalate(current)

                    else -> retry = context.scheduler.postDelayed(ChallengePage.POLL_MILLIS) { runWhenCleared() }
                }
            }
        }
    }

    private fun runNow(current: BrowserPage) {
        if (ran) return
        ran = true
        // A script that does not even parse never reports, so it ends the run here instead of at the source's timeout.
        current.evaluate(request.script) { read ->
            val error = read.error
            if (error != null && "SyntaxError" in error) context.scheduler.post { report(ERROR, error) }
        }
    }

    /** The page is still behind a check after the quick wait: ask the challenge solver once, then reload and carry on. */
    private fun escalate(current: BrowserPage) {
        val url = request.url
        val origin = url?.let(HostJson::originOf)
        if (url == null || origin == null) {
            runNow(current)
            return
        }
        if (escalated) {
            report(ERROR, NOT_CLEARED)
            return
        }
        escalated = true
        challengeHandle =
            challenges.solve(ChallengeRequest(url, origin, request.userAgent, SolveReason.Request)) { result ->
                context.scheduler.post {
                    if (finished) return@post
                    if (result.solved) {
                        waitingSince = context.scheduler.now()
                        current.load(url)
                    } else {
                        report(ERROR, NOT_CLEARED)
                    }
                }
            }
    }

    private fun report(
        kind: String,
        text: String,
    ) {
        if (finished) return
        finished = true
        stopTimers()
        challengeHandle?.cancel()
        page?.close()
        callback.onResult(if (kind == RESULT) ScriptResult.Value(text) else ScriptResult.Failure(text))
    }

    private fun stopTimers() {
        retry?.cancel()
        backstop?.cancel()
        drain?.cancel()
    }

    private companion object {
        const val RESULT = "result"
        const val ERROR = "error"
        const val DRAIN_MILLIS = 120L
        const val QUICK_WAIT_MILLIS = 10_000L
        const val BACKSTOP_MILLIS = 180_000L
        const val LOCKED = "The app locked while the page was loading. Open the title again to retry."
        const val NOT_CLEARED = "security check not cleared"
        const val LEFT_ALLOWED_HOSTS = "The page moved to a host this source may not use."
    }
}
