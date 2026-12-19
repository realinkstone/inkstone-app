package moe.boundless.desktop.platform

import java.awt.Desktop
import java.net.URI
import java.nio.file.Path

/** Hands an address or a folder to the system: the browser for a link, the file manager for a folder. */
internal object ExternalLinks {
    private val WEB_SCHEMES = setOf("http", "https")

    /** Whether [url] is an address a browser should be given. A page from the internet never gets to name any other kind. */
    fun isWebAddress(url: String): Boolean =
        try {
            URI(url).scheme?.lowercase() in WEB_SCHEMES
        } catch (e: java.net.URISyntaxException) {
            false
        }

    /** Opens [url] in the default browser. False when it is not a web address or the system has no browser to give it to. */
    fun browse(url: String): Boolean {
        if (!isWebAddress(url) || !supports(Desktop.Action.BROWSE)) return false
        return runCatching { Desktop.getDesktop().browse(URI(url)) }.isSuccess
    }

    /** Shows [folder] in the file manager. False when it cannot be shown. */
    fun open(folder: Path): Boolean {
        if (!supports(Desktop.Action.OPEN)) return false
        return runCatching { Desktop.getDesktop().open(folder.toFile()) }.isSuccess
    }

    private fun supports(action: Desktop.Action): Boolean = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(action)
}
