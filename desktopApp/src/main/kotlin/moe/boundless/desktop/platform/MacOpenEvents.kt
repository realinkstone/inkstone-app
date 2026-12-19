package moe.boundless.desktop.platform

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.awt.Desktop

/**
 * What macOS hands a running app: a `boundless://` link and a file opened with it arrive as events, not as a second process, so the
 * single instance lock never sees them. They are kept until the window takes them, each once, as the text a second launch would have
 * carried (a link, or a file path), so the same code reads both.
 */
internal object MacOpenEvents {
    private val queue = Channel<String>(Channel.UNLIMITED)

    /** The links and files, oldest first. Events that came before the window existed are still here. */
    val events: Flow<String> = queue.receiveAsFlow()

    /** Starts listening. Call once, early, on a Mac; anywhere else it does nothing. */
    fun install(os: HostOs = HostOs.current) {
        if (os != HostOs.MacOs || !Desktop.isDesktopSupported()) return
        val desktop = Desktop.getDesktop()
        runCatching {
            if (desktop.isSupported(Desktop.Action.APP_OPEN_URI)) desktop.setOpenURIHandler { queue.trySend(it.uri.toString()) }
            if (desktop.isSupported(Desktop.Action.APP_OPEN_FILE)) {
                desktop.setOpenFileHandler { event -> event.files.forEach { queue.trySend(it.absolutePath) } }
            }
        }
    }
}
