package moe.boundless.desktop.platform

import java.awt.Taskbar
import javax.imageio.ImageIO

/** Puts the app's icon in the Dock for runs that are not a packaged app. */
internal object MacDockIcon {
    fun set() {
        if (!Taskbar.isTaskbarSupported() || !Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) return
        val image = MacDockIcon::class.java.getResourceAsStream("/icon.png")?.use(ImageIO::read) ?: return
        runCatching { Taskbar.getTaskbar().iconImage = image }
    }
}
