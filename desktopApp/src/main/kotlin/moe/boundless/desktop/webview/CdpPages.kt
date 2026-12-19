package moe.boundless.desktop.webview

/** The pages of the Edge or Chrome of this PC, and the clearing of what it kept. */
internal class CdpPages(
    private val env: CdpEnvironment,
) : BrowserPages {
    override fun create(
        spec: PageSpec,
        listener: PageListener,
    ): BrowserPage = CdpPage(env, spec, listener)

    override fun clearData(done: (Boolean) -> Unit) {
        // Closing the browser waits for it, which would hold the caller's thread, so the clearing has a thread of its own.
        Thread({ done(runCatching { clear() }.getOrDefault(false)) }, "boundless-browser-clear").apply { isDaemon = true }.start()
    }

    // The browser that holds the cookies and the web storage is closed and its folder is deleted: that is the whole of it. A page that
    // was running ends with an error, the way a page does when the browser goes. A folder that Windows still holds is deleted at the
    // next start.
    private fun clear(): Boolean {
        val wiped = env.runtime.wipeNow()
        if (!wiped) env.runtime.requestWipeAtNextStart()
        env.origins.clear()
        return wiped
    }
}
