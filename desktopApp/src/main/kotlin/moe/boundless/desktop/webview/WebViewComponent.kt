package moe.boundless.desktop.webview

import moe.boundless.core.common.ErrorLog
import java.util.concurrent.CompletableFuture

/**
 * Gets the optional browser component on the first page that needs it, once: a second page that asks while it comes waits for the
 * same download. It says what is happening through [notice], the line at the foot of the window, because a reader who tapped a login
 * and sees nothing for a minute would think the app had hung.
 */
internal class WebViewComponent(
    private val download: WebViewDownload,
    private val notice: (String) -> Unit,
    private val errors: ErrorLog,
) {
    private val lock = Any()
    private var running: CompletableFuture<BrowserBundle>? = null

    /** The component when it is on disk already. */
    fun installed(): BrowserBundle? = BrowserBundle.locate(installedFolder = download.bundleFolder)

    /** The component, fetched now when it is not there. The future fails with a [BrowserStartException] that says why. */
    fun ensure(): CompletableFuture<BrowserBundle> =
        synchronized(lock) {
            running?.let { return it }
            installed()?.let { return CompletableFuture.completedFuture(it) }
            val started = CompletableFuture<BrowserBundle>()
            running = started
            Thread({ fetch(started) }, "boundless-webview-download").apply { isDaemon = true }.start()
            started
        }

    private fun fetch(started: CompletableFuture<BrowserBundle>) {
        notice(WebViewText.downloading(WebViewPackage.APPROXIMATE_MEGABYTES))
        var milestone = 0
        val outcome =
            runCatching {
                download.fetch { fraction ->
                    val next = ((fraction ?: 0f) * PERCENT / MILESTONE).toInt() * MILESTONE
                    if (next > milestone && next < PERCENT) {
                        milestone = next
                        notice(WebViewText.downloadProgress(next))
                    }
                }
            }.getOrElse { WebViewOutcome.Failed(it.message ?: "the download failed") }
        synchronized(lock) { running = null }
        when (outcome) {
            is WebViewOutcome.Ready -> {
                notice(WebViewText.DOWNLOAD_READY)
                started.complete(outcome.bundle)
            }

            WebViewOutcome.NotPublished -> {
                fail(started, WebViewText.NOT_PUBLISHED)
            }

            WebViewOutcome.Mismatch -> {
                fail(started, WebViewText.CHECKSUM_FAILED)
            }

            is WebViewOutcome.Failed -> {
                fail(started, WebViewText.downloadFailed(outcome.reason))
            }
        }
    }

    private fun fail(
        started: CompletableFuture<BrowserBundle>,
        message: String,
    ) {
        notice(message)
        errors.warn(message)
        started.completeExceptionally(BrowserStartException(message))
    }

    private companion object {
        const val PERCENT = 100
        const val MILESTONE = 25
    }
}

/**
 * Pages for a PC that has no Edge or Chrome: each page waits for the component to arrive, then is a page of the component's own
 * Chromium. What the host asked of a page meanwhile is kept and done in the order it was asked.
 */
internal class LatePages(
    private val downloaded: () -> Boolean,
    private val ready: () -> CompletableFuture<BrowserPages>,
) : BrowserPages {
    override fun create(
        spec: PageSpec,
        listener: PageListener,
    ): BrowserPage = LatePage(ready(), spec, listener)

    override fun clearData(done: (Boolean) -> Unit) {
        // A component that was never downloaded never kept anything, and clearing must not start the download.
        if (!downloaded()) {
            done(true)
            return
        }
        ready().whenComplete { pages, error -> if (error == null) pages.clearData(done) else done(true) }
    }
}

/** A page whose browser is not there yet. */
internal class LatePage(
    source: CompletableFuture<BrowserPages>,
    private val spec: PageSpec,
    private val listener: PageListener,
) : BrowserPage {
    private val lock = Any()
    private var delegate: BrowserPage? = null
    private var gone = false
    private val waiting = ArrayDeque<(BrowserPage) -> Unit>()

    init {
        source.whenComplete { pages, error ->
            if (error != null) {
                val wasGone =
                    synchronized(lock) {
                        gone.also {
                            gone = true
                            waiting.clear()
                        }
                    }
                if (!wasGone) listener.onFailed((error.cause ?: error).message.orEmpty())
            } else {
                val made = pages.create(spec, listener)
                synchronized(lock) {
                    if (gone) {
                        made.close()
                    } else {
                        // Under the lock, so a call that comes while the waiting ones are made cannot overtake them.
                        delegate = made
                        while (waiting.isNotEmpty()) waiting.removeFirst()(made)
                    }
                }
            }
        }
    }

    private fun later(action: (BrowserPage) -> Unit) {
        synchronized(lock) {
            val made = delegate
            when {
                made != null -> action(made)
                !gone -> waiting.addLast(action)
            }
        }
    }

    override fun load(url: String) = later { it.load(url) }

    override fun loadHtml(
        html: String,
        baseUrl: String,
    ) = later { it.loadHtml(html, baseUrl) }

    override fun runAtDocumentStart(
        script: String,
        done: (Boolean) -> Unit,
    ) {
        synchronized(lock) { if (gone) return done(false) }
        later { it.runAtDocumentStart(script, done) }
    }

    override fun evaluate(
        script: String,
        done: (Evaluation) -> Unit,
    ) {
        synchronized(lock) { if (gone) return done(Evaluation(null, WebViewText.BROWSER_MISSING)) }
        later { it.evaluate(script, done) }
    }

    override fun cookies(
        origin: String,
        done: (List<BrowserCookie>?) -> Unit,
    ) {
        synchronized(lock) { if (gone) return done(null) }
        later { it.cookies(origin, done) }
    }

    override fun show(window: WindowSpec) = later { it.show(window) }

    override fun setHint(text: String?) = later { it.setHint(text) }

    override fun close() {
        synchronized(lock) {
            val made = delegate
            gone = true
            waiting.clear()
            made?.close()
        }
    }
}
