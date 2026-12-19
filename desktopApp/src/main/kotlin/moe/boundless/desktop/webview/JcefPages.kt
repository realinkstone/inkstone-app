package moe.boundless.desktop.webview

import org.cef.network.CefCookieManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** The pages of the embedded Chromium, and the clearing of what it kept. */
internal class JcefPages(
    private val env: JcefEnvironment,
) : BrowserPages {
    override fun create(
        spec: PageSpec,
        listener: PageListener,
    ): BrowserPage = JcefPage(env, spec, listener)

    override fun clearData(done: (Boolean) -> Unit) {
        // Waiting for the browser would hold the caller's thread, so the clearing has a thread of its own.
        Thread({ done(runCatching { clear() }.getOrDefault(false)) }, "boundless-browser-clear").apply { isDaemon = true }.start()
    }

    private fun clear(): Boolean {
        val runtime = env.runtime
        // A browser that never started holds nothing open, so its folder can simply go.
        if (!runtime.started) return runtime.wipeNow().also { if (it) env.origins.clear() }
        // A running one gives up its cookies and the web storage of every site it loaded at once; the rest of its folder goes at the
        // next start, when nothing holds it open.
        val cookies = deleteCookies()
        val storage = clearStorage(env.origins.all())
        runtime.requestWipeAtNextStart()
        env.origins.clear()
        return cookies && storage
    }

    private fun deleteCookies(): Boolean {
        val manager = CefCookieManager.getGlobalManager()
        if (!manager.deleteCookies("", "")) return false
        val flushed = CompletableFuture<Unit>()
        manager.flushStore { flushed.complete(Unit) }
        return runCatching { flushed.get(FLUSH_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.isSuccess
    }

    /** Asks a page out of sight to empty the storage of each site, which only a page can do. */
    private fun clearStorage(origins: List<String>): Boolean {
        val finished = CompletableFuture<Boolean>()
        val page =
            JcefPage(
                env,
                PageSpec(userAgent = null),
                object : PageListener {
                    override fun onLoaded(url: String) = Unit

                    override fun onLoadFailed(
                        url: String,
                        message: String,
                    ) = Unit

                    override fun onFailed(message: String) {
                        finished.complete(false)
                    }

                    override fun onDone() = Unit

                    override fun onWindowClosed() = Unit
                },
            )
        page.clearStorage(origins) { finished.complete(it) }
        return try {
            finished.get(STORAGE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            false
        } finally {
            page.close()
        }
    }

    private companion object {
        const val FLUSH_TIMEOUT_SECONDS = 10L
        const val STORAGE_TIMEOUT_SECONDS = 60L
    }
}
