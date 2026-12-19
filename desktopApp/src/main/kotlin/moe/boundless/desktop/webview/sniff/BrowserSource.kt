package moe.boundless.desktop.webview.sniff

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.desktop.webview.AppWindows
import moe.boundless.desktop.webview.BrowserProcess
import moe.boundless.desktop.webview.BrowserStartException
import moe.boundless.desktop.webview.CdpChannel
import moe.boundless.desktop.webview.ChromiumRuntime
import moe.boundless.desktop.webview.PageBar
import moe.boundless.desktop.webview.WebViewText
import moe.boundless.desktop.webview.WindowKind
import moe.boundless.desktop.webview.WindowPlacement
import moe.boundless.desktop.webview.WindowSpec
import moe.boundless.desktop.webview.onEventThread
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** A browser a run has borrowed. [close] gives it back, and is safe to call twice. */
internal interface BrowserLease : AutoCloseable {
    /** The DevTools socket of the browser. */
    val channel: CdpChannel

    /** The agent the browser presents when a run does not ask for another, and its Chromium major, for the client hints. */
    val userAgent: String
    val major: Int

    /** The page a window browser opened with, which the run attaches to; null for a browser that lets the run make its own tab. */
    val page: String? get() = null

    /** Completes when the viewer closed the window or the browser ended; null for a tab of the background browser, which has none. */
    val gone: CompletableFuture<Unit>? get() = null
}

/** Where a run gets its browser: the app's own, or a scripted one in a test. */
internal interface BrowserSource {
    /** Starts the browser if it is not running and lends it. Blocks for a second or two; call it from a worker thread. */
    fun acquire(): BrowserLease

    /**
     * A browser in a window of its own over the app's, for a page the viewer works on (a check the app never does for them), titled for
     * [host]. Null when there is no window to put it over: the app is minimized or has none. Blocks like [acquire].
     */
    fun openWindow(host: String): BrowserLease? = null
}

/** The Microsoft Edge or Google Chrome of the PC, started out of sight the first time a run wants it and closed when it is idle. */
internal class RuntimeBrowserSource(
    private val runtime: ChromiumRuntime,
    /** Whether the viewer's windows are drawn dark, which follows the app's look. */
    private val dark: () -> Boolean = { false },
) : BrowserSource {
    override fun acquire(): BrowserLease {
        val process = runtime.acquire()
        val returned = AtomicBoolean(false)
        return object : BrowserLease {
            override val channel: CdpChannel = process.connection
            override val userAgent: String = runtime.install.userAgent
            override val major: Int = runtime.install.major

            override fun close() {
                if (returned.compareAndSet(false, true)) runtime.release()
            }
        }
    }

    // A browser of its own in a window, with what the background browser earned (a cleared check) copied in, and what the viewer earns
    // copied back when it closes. The bar of the app sits on the window's edge and says what the window is for.
    override fun openWindow(host: String): BrowserLease? {
        val main = AppWindows.main() ?: return null
        val process = runtime.openWindow(WindowPlacement.over(main))
        try {
            val target = awaitPageTarget(process)
            copyCookiesIn(process)
            val bar = PageBar(WindowSpec(WindowKind.Viewer, host), dark, onDone = {}, initialHint = WebViewText.VIEWER_INSTRUCTION)
            onEventThread { bar.show(process.pid) }
            val closed = AtomicBoolean(false)
            return object : BrowserLease {
                override val channel: CdpChannel = process.connection
                override val userAgent: String = runtime.install.userAgent
                override val major: Int = runtime.install.major
                override val page: String = target
                override val gone: CompletableFuture<Unit> = process.connection.closed

                override fun close() {
                    if (!closed.compareAndSet(false, true)) return
                    onEventThread { bar.dispose() }
                    runCatching { runtime.keepCookiesOf(process) }
                    runtime.closeWindow(process)
                }
            }
        } catch (e: Exception) {
            runtime.closeWindow(process)
            throw e
        }
    }

    private fun awaitPageTarget(process: BrowserProcess): String {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WINDOW_SECONDS)
        while (System.nanoTime() < deadline) {
            val targets =
                process.connection
                    .call("Target.getTargets")
                    .get(COMMAND_SECONDS, TimeUnit.SECONDS)["targetInfos"]
                    ?.jsonArray
                    .orEmpty()
            val page = targets.map { it.jsonObject }.firstOrNull { it["type"]?.jsonPrimitive?.content == "page" }
            page
                ?.get("targetId")
                ?.jsonPrimitive
                ?.content
                ?.let { return it }
            Thread.sleep(POLL_MILLIS)
        }
        throw BrowserStartException("The browser opened no window.")
    }

    private fun copyCookiesIn(window: BrowserProcess) {
        val store = runCatching { runtime.acquire() }.getOrNull() ?: return
        try {
            runtime.exportCookies(store)?.let { runtime.importCookies(window, it) }
        } finally {
            runtime.release()
        }
    }

    private companion object {
        const val WINDOW_SECONDS = 15L
        const val COMMAND_SECONDS = 15L
        const val POLL_MILLIS = 100L
    }
}
