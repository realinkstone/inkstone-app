package moe.boundless.desktop.platform

import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import java.awt.Window

/** What takes the whole screen for a window, and gives it back. A seam, so the logic around it is tested with no window. */
internal interface ScreenTaker {
    /** Takes the screen. False when this system cannot do it, with the window left as it was. */
    fun enter(): Boolean

    /** Takes the screen again for a window that was made after the first one took it. False when that fails. */
    fun resume(): Boolean

    /** Gives the screen back: the frame, and the place and size the window had. */
    fun leave()
}

/**
 * What a window was before it took the screen. It is kept in the [FullscreenFlag], not in the window, because a window that is made
 * again while the screen is taken must still know the exact bounds to give back.
 */
internal class WindowBefore(
    val style: Int,
    val exStyle: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/**
 * The whole screen for a window of Windows, the way a browser takes it: the frame and the title bar are taken off the window the
 * app already has and the window is stretched over the monitor it is on, so there is no second window, no change of the display
 * mode and no flash. Windows hides the taskbar by itself for a window that covers its monitor. Leaving puts back the style and the
 * exact bounds the window had, maximized or not.
 *
 * The exclusive full screen of Java was tried first: on Windows it keeps the title bar, makes the window topmost over every dialog
 * of the system, and loses the window when it is switched away from.
 */
internal class NativeFullscreen(
    private val window: Window,
    private val flag: FullscreenFlag,
) : ScreenTaker {
    override fun enter(): Boolean {
        if (flag.before != null) return true
        return runCatching { take() }.getOrDefault(false)
    }

    private fun take(): Boolean {
        val user32 = User32.INSTANCE
        val handle = handleOf(window) ?: return false
        val bounds = WinDef.RECT()
        if (!user32.GetWindowRect(handle, bounds)) return false
        val style = user32.GetWindowLong(handle, WinUser.GWL_STYLE)
        val exStyle = user32.GetWindowLong(handle, WinUser.GWL_EXSTYLE)
        if (!cover(handle)) return false
        flag.before = WindowBefore(style, exStyle, bounds.left, bounds.top, bounds.right, bounds.bottom)
        return true
    }

    override fun resume(): Boolean {
        if (flag.before == null) return false
        val covered = runCatching { handleOf(window)?.let(::cover) == true }.getOrDefault(false)
        if (!covered) flag.before = null
        return covered
    }

    /** Takes the frame off the window and stretches it over its monitor. False, with nothing changed, when the monitor is unknown. */
    private fun cover(handle: WinDef.HWND): Boolean {
        val user32 = User32.INSTANCE
        val monitor = user32.MonitorFromWindow(handle, WinUser.MONITOR_DEFAULTTONEAREST) ?: return false
        val info = WinUser.MONITORINFO()
        if (!user32.GetMonitorInfo(monitor, info).booleanValue()) return false
        val style = user32.GetWindowLong(handle, WinUser.GWL_STYLE)
        val exStyle = user32.GetWindowLong(handle, WinUser.GWL_EXSTYLE)
        user32.SetWindowLong(handle, WinUser.GWL_STYLE, style and FRAME_STYLE.inv())
        user32.SetWindowLong(handle, WinUser.GWL_EXSTYLE, exStyle and FRAME_EX_STYLE.inv())
        place(handle, info.rcMonitor.left, info.rcMonitor.top, info.rcMonitor.right, info.rcMonitor.bottom)
        return true
    }

    override fun leave() {
        val saved = flag.before ?: return
        flag.before = null
        runCatching {
            val user32 = User32.INSTANCE
            val handle = handleOf(window) ?: return
            user32.SetWindowLong(handle, WinUser.GWL_STYLE, saved.style)
            user32.SetWindowLong(handle, WinUser.GWL_EXSTYLE, saved.exStyle)
            place(handle, saved.left, saved.top, saved.right, saved.bottom)
        }
    }

    private fun place(
        handle: WinDef.HWND,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        // The frame is asked to be measured again, so the client area follows the style that was just set.
        User32.INSTANCE.SetWindowPos(
            handle,
            null,
            left,
            top,
            right - left,
            bottom - top,
            WinUser.SWP_NOZORDER or WinUser.SWP_NOACTIVATE or WinUser.SWP_FRAMECHANGED,
        )
    }

    private fun handleOf(window: Window): WinDef.HWND? =
        runCatching { Native.getWindowPointer(window) }
            .getOrNull()
            ?.let { WinDef.HWND(it) }

    private companion object {
        // WS_CAPTION (the title bar and its border) and WS_THICKFRAME (the sizing frame): what draws the frame. The system menu stays,
        // so Alt+F4 and Alt+Space still reach the window.
        const val FRAME_STYLE = 0x00C00000 or 0x00040000

        // WS_EX_DLGMODALFRAME, WS_EX_WINDOWEDGE, WS_EX_CLIENTEDGE and WS_EX_STATICEDGE.
        const val FRAME_EX_STYLE = 0x00000001 or 0x00000100 or 0x00000200 or 0x00020000
    }
}
