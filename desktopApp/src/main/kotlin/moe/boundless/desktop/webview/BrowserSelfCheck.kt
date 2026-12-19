package moe.boundless.desktop.webview

import java.awt.GraphicsEnvironment
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * The browser's part of `Boundless --smoke`: it starts the Microsoft Edge or Google Chrome of the PC out of sight, loads a page from
 * memory as if it came from a site and reads the page's title back. A PC whose browser cannot be driven fails here instead of at the
 * reader's first security check. A PC with neither browser is not a failure: the component is fetched on first need, and the line
 * says so.
 */
internal object BrowserSelfCheck {
    private const val LOAD_SECONDS = 60L
    private const val READ_SECONDS = 30L

    /** What the check found, in a line. Throws when the browser is there and does not work. [root] is a throwaway folder. */
    fun run(root: Path): String {
        val system = SystemBrowser.locate()
        if (system != null) {
            // A test run has no desktop to give a browser; the installed app and the probe do.
            if (GraphicsEnvironment.isHeadless()) return "${system.name} ${system.major} found, not started because there is no display"
            return checkSystem(system, root)
        }
        val bundle = BrowserBundle.locate() ?: return "no Edge or Chrome on this PC, so the browser component is downloaded on first need"
        if (GraphicsEnvironment.isHeadless()) return "Chromium ${bundle.chromiumMajor} files found, not started because there is no display"
        val environment = JcefEnvironment(JcefRuntime(bundle, root), OriginLog(root.resolve("origins.txt")), dark = { false })
        loadsAPage(JcefPages(environment))
        return "Chromium ${bundle.chromiumMajor} (component) loaded a page"
    }

    /** Starts [system] as the host does, loads a page and reads it. Used by the smoke run and by the probe. */
    fun checkSystem(
        system: SystemBrowser,
        root: Path,
    ): String {
        val runtime = ChromiumRuntime(system, root)
        try {
            loadsAPage(CdpPages(CdpEnvironment(runtime, OriginLog(root.resolve("origins.txt")), dark = { false })))
        } finally {
            runtime.shutdown()
        }
        return "${system.name} ${system.major} loaded a page"
    }

    private fun loadsAPage(pages: BrowserPages) {
        val loaded = CompletableFuture<Unit>()
        val listener =
            object : PageListener {
                override fun onLoaded(url: String) {
                    loaded.complete(Unit)
                }

                override fun onLoadFailed(
                    url: String,
                    message: String,
                ) {
                    loaded.completeExceptionally(IllegalStateException("the page did not load: $message"))
                }

                override fun onFailed(message: String) {
                    loaded.completeExceptionally(IllegalStateException(message))
                }

                override fun onDone() = Unit

                override fun onWindowClosed() = Unit
            }
        val page = pages.create(PageSpec(userAgent = null), listener)
        try {
            page.loadHtml("<html><head><title>smoke</title></head><body>smoke</body></html>", "https://smoke.invalid/")
            loaded.get(LOAD_SECONDS, TimeUnit.SECONDS)
            val read = CompletableFuture<Evaluation>()
            page.evaluate("document.title") { read.complete(it) }
            val title = read.get(READ_SECONDS, TimeUnit.SECONDS)
            check(title.value == "smoke") { "the page's title read ${title.value ?: title.error}" }
        } finally {
            page.close()
        }
    }
}
