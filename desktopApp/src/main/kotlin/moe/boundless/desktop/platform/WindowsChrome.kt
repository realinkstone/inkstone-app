package moe.boundless.desktop.platform

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.ptr.IntByReference
import java.awt.Window

/**
 * The two native window touches Windows needs and Java does not give: a title bar that follows the app's dark or light look, and the
 * right to bring a window forward from another process.
 */
internal object WindowsChrome {
    private interface Dwm : Library {
        // The name is the one the native library exports, so it cannot follow the naming rule.
        @Suppress("ktlint:standard:function-naming")
        fun DwmSetWindowAttribute(
            window: WinDef.HWND,
            attribute: Int,
            value: IntByReference,
            size: Int,
        ): Int
    }

    private interface User32Foreground : Library {
        @Suppress("ktlint:standard:function-naming")
        fun AllowSetForegroundWindow(processId: Int): Boolean
    }

    private val onWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    private val dwm: Dwm? by lazy { if (onWindows) runCatching { Native.load("dwmapi", Dwm::class.java) }.getOrNull() else null }
    private val user32: User32Foreground? by lazy {
        if (onWindows) runCatching { Native.load("user32", User32Foreground::class.java) }.getOrNull() else null
    }

    /** Draws [window]'s title bar dark or light. Windows 10 1809 and older ignore it, and a failure leaves the bar as it was. */
    fun setDarkTitleBar(
        window: Window,
        dark: Boolean,
    ) {
        val api = dwm ?: return
        runCatching {
            val handle = WinDef.HWND(Native.getWindowPointer(window))
            val value = IntByReference(if (dark) 1 else 0)
            // 20 is the attribute from Windows 10 2004 on; 1809 to 1909 knew it as 19.
            if (api.DwmSetWindowAttribute(handle, IMMERSIVE_DARK_MODE, value, Int.SIZE_BYTES) != 0) {
                api.DwmSetWindowAttribute(handle, IMMERSIVE_DARK_MODE_OLD, value, Int.SIZE_BYTES)
            }
        }
    }

    /**
     * Paints what lies behind the pages of [window] with [color]. A window that grows (full screen, maximize) shows what is behind
     * the pages for the moment before the new area is drawn, and that is the colour of the app and not black or white.
     */
    fun paintBehind(
        window: Window,
        color: java.awt.Color,
    ) {
        window.background = color
        (window as? javax.swing.RootPaneContainer)?.contentPane?.let { pane ->
            pane.background = color
            pane.components.forEach { it.background = color }
        }
    }

    /** Lets the process that is about to be started bring its window forward: Windows only allows that from a process the user just used. */
    fun allowAnyProcessToTakeForeground() {
        runCatching { user32?.AllowSetForegroundWindow(ASFW_ANY) }
    }

    private const val IMMERSIVE_DARK_MODE = 20
    private const val IMMERSIVE_DARK_MODE_OLD = 19
    private const val ASFW_ANY = -1
}
