package moe.boundless.desktop.webview

import moe.boundless.core.common.Cancellable
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeWatch

/**
 * One Cloudflare check. It starts out of sight and reads the page about every [ChallengePage.POLL_MILLIS] with the rules of
 * [ChallengeWatch]. When it cannot finish and the caller allows a browser, the same page, with its progress, moves into a window for
 * the reader to finish. Every method runs on the host's thread.
 */
internal class CheckRun(
    private val context: HostContext,
    private val request: ChallengeRequest,
    private val callback: ChallengeCallback,
) : LockableRun {
    private val watch = ChallengeWatch()
    private var page: BrowserPage? = null
    private var startedAt = 0L
    private var finished = false
    private var shown = false
    private var reading = false
    private var collecting = false
    private var tick: Cancellable? = null

    private val listener =
        object : PageListener {
            override fun onLoaded(url: String) = context.scheduler.post { poll() }

            // The page never came, so there is nothing for a person to do.
            override fun onLoadFailed(
                url: String,
                message: String,
            ) = context.scheduler.post { if (!watch.needsPerson) end(ChallengeResult(solved = false)) }

            override fun onFailed(message: String) =
                context.scheduler.post {
                    context.errors.warn("A security check for ${request.origin} could not run: $message")
                    end(ChallengeResult(solved = false))
                }

            override fun onDone() = Unit

            // Closing it is the reader giving up, and the site still needs them.
            override fun onWindowClosed() = context.scheduler.post { if (shown) end(ChallengeResult(solved = false, needsPerson = true)) }
        }

    fun start() {
        if (finished) return
        startedAt = context.scheduler.now()
        val opened = context.pages.create(PageSpec(context.agentOverride(request.userAgent)), listener)
        page = opened
        // The listener goes in before the page loads, so the check's first message is not missed.
        opened.runAtDocumentStart(PageScripts.PROBE) { context.scheduler.post { begin(opened) } }
    }

    override val isFinished: Boolean get() = finished

    // The app locked: the window goes and the check fails, which asks the reader to try again once the app is open.
    override fun lock() {
        if (finished) return
        context.errors.warn("A security check for ${request.origin} was stopped because the app locked. Open the title again to retry.")
        end(ChallengeResult(solved = false, needsPerson = true))
    }

    fun cancel() {
        if (finished) return
        finished = true
        tick?.cancel()
        page?.close()
    }

    private fun begin(opened: BrowserPage) {
        if (finished) return
        opened.load(request.url)
        tick = context.scheduler.postDelayed(ChallengePage.POLL_MILLIS) { poll() }
    }

    private fun elapsed(): Long = context.scheduler.now() - startedAt

    private fun poll() {
        if (finished || reading || collecting) return
        val current = page ?: return
        tick?.cancel()
        reading = true
        current.evaluate(PageScripts.SNAPSHOT) { read ->
            context.scheduler.post {
                reading = false
                onSnapshot(read)
            }
        }
    }

    private fun onSnapshot(read: Evaluation) {
        if (finished) return
        val snapshot = read.value?.let(HostJson::snapshot)
        val step =
            if (snapshot == null) {
                watch.onUnreadable(elapsed())
            } else {
                snapshot.events.forEach { watch.onProbe(it, elapsed()) }
                watch.onSnapshot(elapsed(), snapshot.title, snapshot.length)
            }
        when (step) {
            ChallengeWatch.Step.Cleared -> collect()
            ChallengeWatch.Step.GiveUpHidden -> giveUpHidden()
            ChallengeWatch.Step.TimedOut -> end(ChallengeResult(solved = false, needsPerson = true))
            ChallengeWatch.Step.Wait -> tick = context.scheduler.postDelayed(ChallengePage.POLL_MILLIS) { poll() }
        }
    }

    /** The invisible attempt is over: put the page in front of the reader if the caller allows it, else report what it needs. */
    private fun giveUpHidden() {
        val current = page ?: return
        if (!request.mayOpenBrowser || !context.appVisible()) {
            end(ChallengeResult(solved = false, needsPerson = watch.needsPerson))
            return
        }
        shown = true
        watch.browserShown(elapsed())
        current.setHint(WebViewText.CHECK_INSTRUCTION)
        current.show(WindowSpec(WindowKind.Check, HostJson.hostOf(request.origin) ?: request.origin))
        tick = context.scheduler.postDelayed(ChallengePage.POLL_MILLIS) { poll() }
    }

    private fun collect() {
        val current = page ?: return
        collecting = true
        current.evaluate(PageScripts.COLLECT) { read ->
            context.scheduler.post {
                if (finished) return@post
                val parts = read.value?.let(HostJson::parseObject)
                // The markup answers the request only when the browser ended on the page that was asked for.
                val onAskedPage = parts != null && HostJson.sameDocument(HostJson.string(parts, "l"), request.url)
                val html = parts?.let { HostJson.string(it, "h") }?.takeIf { onAskedPage && it.isNotEmpty() }
                val agent = parts?.let { HostJson.string(it, "u") }?.takeIf { it.isNotBlank() }
                current.cookies(request.origin) { cookies ->
                    context.scheduler.post {
                        val clearance = cookies?.firstOrNull { it.name == CLEARANCE_COOKIE }
                        end(
                            ChallengeResult(
                                solved = true,
                                html = html,
                                cookieHeader = HostJson.cookieHeader(cookies),
                                userAgent = agent,
                                cookieExpiresAtEpochMillis = clearance?.expiresAtEpochMillis,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun end(result: ChallengeResult) {
        if (finished) return
        finished = true
        tick?.cancel()
        page?.close()
        callback.onResult(result)
    }

    private companion object {
        const val CLEARANCE_COOKIE = "cf_clearance"
    }
}
