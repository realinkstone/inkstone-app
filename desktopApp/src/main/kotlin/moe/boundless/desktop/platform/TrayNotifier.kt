package moe.boundless.desktop.platform

import java.awt.GraphicsEnvironment
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import javax.imageio.ImageIO

/**
 * What the app tells the person through the notification area of the taskbar: a tooltip that follows a long job, a message when
 * something ended, and a menu of a few actions. A test puts a recorder in its place.
 */
internal interface Notifier {
    /** Keeps the icon in the notification area with [tooltip] under the pointer. */
    fun showProgress(tooltip: String)

    /** Shows [title] and [body] as a message, and keeps the icon long enough for it to be read. */
    fun notify(
        title: String,
        body: String,
        warning: Boolean = false,
    )

    /** Takes the icon away once the message on screen has had its time. */
    fun clear()
}

/** One entry of the menu of the icon. */
internal class TrayAction(
    val label: String,
    val run: () -> Unit,
)

/**
 * The notification area of Windows through `java.awt.SystemTray`. The icon is added only while there is something to say, so a
 * quiet app leaves nothing in the corner of the taskbar. A click on the icon or on its message runs [onOpen]. A host with no tray
 * (a headless run, a desktop without one) makes every call do nothing.
 */
internal class TrayNotifier(
    private val onOpen: () -> Unit,
    private val actions: List<TrayAction> = emptyList(),
) : Notifier {
    private val supported: Boolean = !GraphicsEnvironment.isHeadless() && SystemTray.isSupported()
    private var icon: TrayIcon? = null

    @Synchronized
    override fun showProgress(tooltip: String) {
        val shown = ensure() ?: return
        shown.toolTip = tooltip.take(MAX_TOOLTIP)
    }

    @Synchronized
    override fun notify(
        title: String,
        body: String,
        warning: Boolean,
    ) {
        val shown = ensure() ?: return
        shown.displayMessage(title, body, if (warning) TrayIcon.MessageType.WARNING else TrayIcon.MessageType.INFO)
    }

    @Synchronized
    override fun clear() {
        val shown = icon ?: return
        icon = null
        runCatching { SystemTray.getSystemTray().remove(shown) }
    }

    private fun ensure(): TrayIcon? {
        if (!supported) return null
        icon?.let { return it }
        val image =
            Thread
                .currentThread()
                .contextClassLoader
                ?.getResourceAsStream("icon.png")
                ?.use { ImageIO.read(it) } ?: return null
        val menu = PopupMenu()
        for (action in actions) {
            val item = MenuItem(action.label)
            item.addActionListener { action.run() }
            menu.add(item)
        }
        val made = TrayIcon(image, "Inkstone", menu)
        made.isImageAutoSize = true
        made.addActionListener { onOpen() }
        return if (runCatching { SystemTray.getSystemTray().add(made) }.isSuccess) made.also { icon = it } else null
    }

    private companion object {
        // The notification area of Windows cuts a tooltip at 127 characters.
        const val MAX_TOOLTIP = 120
    }
}
