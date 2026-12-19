package moe.boundless.desktop.webview

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.webview.EmbedSnifferRegistry
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.resilience.Resilience
import moe.boundless.desktop.webview.sniff.DesktopEmbedSniffer
import moe.boundless.desktop.webview.sniff.RuntimeBrowserSource
import moe.boundless.feature.settings.appearance.LookService
import org.koin.core.Koin
import java.nio.file.Path

/** Gives the source engine the browser of this PC, the way the Android app installs its WebView host at start. */
internal object DesktopBrowser {
    /**
     * Installs the web view host in the registry of [koin]. The host drives the Microsoft Edge or Google Chrome of the PC through the
     * DevTools protocol, so the installer carries no browser. A PC with neither gets the optional Chromium component on the first page
     * that needs it, and says so in a notice. Nothing starts here: a browser starts the first time a page is wanted.
     */
    fun install(
        koin: Koin,
        paths: DesktopPaths,
        notice: (String) -> Unit = Resilience.notices::post,
    ) {
        val root = paths.dataDirectory.resolve("browser")
        val origins = OriginLog(root.resolve("origins.txt"))
        val dark = {
            koin
                .get<LookService>()
                .look.value.dark
        }
        val errors = koin.get<ErrorLog>()
        val system = SystemBrowser.locate()
        val runtime = system?.let { ChromiumRuntime(it, root) }
        val choice =
            if (system != null && runtime != null) {
                Choice(CdpPages(CdpEnvironment(runtime, origins, dark)), system.userAgent)
            } else {
                component(paths, origins, dark, notice, errors)
            }
        koin.get<WebViewHostRegistry>().host =
            DesktopWebViewHost(
                pages = choice.pages,
                scheduler = ThreadScheduler("boundless-browser"),
                userAgent = choice.userAgent,
                appVisible = AppWindows::isVisible,
                errors = errors,
            )
        // Embed pages (a source's player page) are opened in the same browser to find the video in them. Only Edge or Chrome can do
        // that for now: a PC with neither leaves such servers to fail and the next one is tried.
        if (runtime != null) {
            val sniffers = koin.get<EmbedSnifferRegistry>()
            sniffers.sniffer = DesktopEmbedSniffer(RuntimeBrowserSource(runtime, dark), errors)
            // A page the viewer has to work on opens in a browser window over the app's.
            sniffers.assists = true
        }
    }

    private class Choice(
        val pages: BrowserPages,
        val userAgent: String,
    )

    // No Edge or Chrome: the component's own Chromium, at once when it is on disk, else after it was downloaded.
    private fun component(
        paths: DesktopPaths,
        origins: OriginLog,
        dark: () -> Boolean,
        notice: (String) -> Unit,
        errors: ErrorLog,
    ): Choice {
        val download = WebViewDownload(paths.dataDirectory.resolve("webview"), DesktopBuild.USER_AGENT)
        val component = WebViewComponent(download, notice, errors)
        // The component keeps its own profile: Edge or Chrome may be installed later, and a profile belongs to one engine.
        val source = JcefSource(paths.dataDirectory.resolve("browser-component"), origins, dark)
        val present = component.installed()
        if (present != null) return Choice(source.pagesFor(present), present.userAgent)
        val late =
            LatePages(
                downloaded = { component.installed() != null },
                ready = { component.ensure().thenApply(source::pagesFor) },
            )
        return Choice(late, ChromiumAgent.of(WebViewPackage.CHROMIUM_MAJOR))
    }

    /** The one Chromium of the component a process can start, made once for the bundle that was found or downloaded. */
    private class JcefSource(
        private val root: Path,
        private val origins: OriginLog,
        private val dark: () -> Boolean,
    ) {
        private var pages: JcefPages? = null

        @Synchronized
        fun pagesFor(bundle: BrowserBundle): BrowserPages =
            pages ?: JcefPages(JcefEnvironment(JcefRuntime(bundle, root), origins, dark)).also { pages = it }
    }
}
