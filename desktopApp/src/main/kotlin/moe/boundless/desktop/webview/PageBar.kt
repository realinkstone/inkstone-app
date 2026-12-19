package moe.boundless.desktop.webview

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import moe.boundless.desktop.platform.HostOs
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Frame
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JWindow
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.UIManager

/** Where a window for the reader opens, over the app's own window, with room above for the [PageBar]. */
internal object WindowPlacement {
    private const val DEFAULT_WIDTH = 1180
    private const val DEFAULT_HEIGHT = 780
    private const val MIN_WIDTH = 720
    private const val MIN_HEIGHT = 520
    private const val MAX_WIDTH = 1400
    private const val MAX_HEIGHT = 1000
    private const val SHARE = 0.85

    fun over(main: Frame?): WindowBounds {
        val width = ((main?.width ?: DEFAULT_WIDTH) * SHARE).toInt().coerceIn(MIN_WIDTH, MAX_WIDTH)
        val height = ((main?.height ?: DEFAULT_HEIGHT) * SHARE).toInt().coerceIn(MIN_HEIGHT, MAX_HEIGHT)
        val x = if (main != null) main.x + (main.width - width) / 2 else 0
        val y = if (main != null) main.y + (main.height - height) / 2 else 0
        return WindowBounds(x.coerceAtLeast(0), (y + PageBar.HEIGHT).coerceAtLeast(PageBar.HEIGHT), width, height)
    }
}

/**
 * The strip that sits on the edge of the reader's browser window: the line of help, the name of what the window is for and, for a
 * page or a login, the Done button. The browser's own window is another program's, so this is a small window of the app that follows
 * it: it is owned by the browser's window, so it stays above it and goes away with it when that is minimized, and a timer keeps it on
 * the window's top edge (or its bottom edge, where the screen has no room above). It never takes the keyboard. Everything here runs on
 * the event thread.
 */
internal class PageBar(
    private val spec: WindowSpec,
    private val dark: () -> Boolean,
    private val onDone: () -> Unit,
    initialHint: String?,
) {
    private val hint = JLabel(initialHint?.takeIf { it.isNotBlank() } ?: " ")
    private var window: JWindow? = null
    private var follow: Timer? = null
    private var browserWindow: WinDef.HWND? = null
    private var owned = false

    /** Shows the bar for the browser whose process is [processId], as soon as that process has its window. */
    fun show(processId: Long) {
        if (HostOs.current != HostOs.Windows) return
        BrowserWindow.useSystemLook()
        val made = build()
        window = made
        follow =
            Timer(FOLLOW_MILLIS) { track(made, processId) }.apply {
                initialDelay = 0
                start()
            }
    }

    fun setHint(text: String?) {
        hint.text = text?.takeIf { it.isNotBlank() } ?: " "
    }

    fun toFront() {
        window?.takeIf { it.isShowing }?.toFront()
    }

    fun dispose() {
        follow?.stop()
        follow = null
        window?.dispose()
        window = null
    }

    private fun build(): JWindow {
        val night = dark()
        val background = if (night) Color(BAR_DARK) else UIManager.getColor("Panel.background") ?: Color.WHITE
        val foreground = if (night) Color(TEXT_DARK) else UIManager.getColor("Label.foreground") ?: Color.BLACK
        val title =
            JLabel(titleOf()).apply {
                this.foreground = foreground
                font = font.deriveFont(java.awt.Font.BOLD, LABEL_SIZE)
            }
        hint.foreground = foreground
        hint.font = hint.font.deriveFont(LABEL_SIZE)
        val bar =
            JPanel(BorderLayout(BAR_GAP, 0)).apply {
                this.background = background
                border = BorderFactory.createEmptyBorder(BAR_PAD_Y, BAR_PAD_X, BAR_PAD_Y, BAR_PAD_X)
                add(title, BorderLayout.WEST)
                add(hint, BorderLayout.CENTER)
                if (spec.kind != WindowKind.Check) {
                    add(
                        JButton(WebViewText.DONE).apply {
                            font = font.deriveFont(LABEL_SIZE)
                            isFocusable = false
                            addActionListener { onDone() }
                        },
                        BorderLayout.EAST,
                    )
                }
            }
        return JWindow().apply {
            focusableWindowState = false
            contentPane.background = background
            contentPane.add(bar, BorderLayout.CENTER)
            size = Dimension(MIN_BAR_WIDTH, HEIGHT)
        }
    }

    private fun titleOf(): String =
        when (spec.kind) {
            WindowKind.Check -> WebViewText.checkTitle(spec.host)
            WindowKind.Login -> WebViewText.loginTitle(spec.host)
            WindowKind.Page -> spec.host
            WindowKind.Viewer -> WebViewText.viewerTitle(spec.host)
        }

    // One tick: find the browser's window, then keep the bar on its edge, or out of sight while the window is minimized.
    private fun track(
        bar: JWindow,
        processId: Long,
    ) {
        val target = browserWindow?.takeIf { NativeWindows.exists(it) } ?: NativeWindows.windowOf(processId).also { browserWindow = it }
        if (target == null || !NativeWindows.isShown(target)) {
            if (bar.isVisible && target != null) bar.isVisible = false
            return
        }
        val frame = NativeWindows.frameOf(target) ?: return
        val scale = bar.graphicsConfiguration?.defaultTransform?.scaleY ?: 1.0
        val height = (HEIGHT * scale).toInt()
        val above = frame.top - height >= 0
        val top = if (above) frame.top - height else frame.bottom
        if (!bar.isVisible) bar.isVisible = true
        val handle = WinDef.HWND(Native.getWindowPointer(bar))
        if (!owned) owned = NativeWindows.ownBy(handle, target)
        NativeWindows.place(handle, frame.left, top, frame.right - frame.left, height)
    }

    companion object {
        /** The height of the bar in logical pixels. */
        const val HEIGHT = 44
        private const val FOLLOW_MILLIS = 150
        private const val MIN_BAR_WIDTH = 480
        private const val LABEL_SIZE = 13f
        private const val BAR_GAP = 12
        private const val BAR_PAD_X = 12
        private const val BAR_PAD_Y = 6
        private const val BAR_DARK = 0x1F2024
        private const val TEXT_DARK = 0xE8E8EC
    }
}

/** The few Win32 calls the bar needs to find a browser's window and sit against it. */
internal object NativeWindows {
    /** The edges of a window on the screen, in pixels. */
    class Frame(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    )

    private interface Dwm : Library {
        // The name is the one the native library exports, so it cannot follow the naming rule.
        @Suppress("ktlint:standard:function-naming")
        fun DwmGetWindowAttribute(
            window: WinDef.HWND,
            attribute: Int,
            value: WinDef.RECT,
            size: Int,
        ): Int
    }

    private interface Minimized : Library {
        // The name is the one the native library exports, so it cannot follow the naming rule.
        @Suppress("ktlint:standard:function-naming")
        fun IsIconic(window: WinDef.HWND): Boolean
    }

    private val user32: User32 get() = User32.INSTANCE
    private val minimized: Minimized? by lazy { runCatching { Native.load("user32", Minimized::class.java) }.getOrNull() }
    private val dwm: Dwm? by lazy { runCatching { Native.load("dwmapi", Dwm::class.java) }.getOrNull() }

    /** The top level window of the browser with process [processId] that a person can see, or null while it has none. */
    fun windowOf(processId: Long): WinDef.HWND? {
        val found = mutableListOf<WinDef.HWND>()
        val name = CharArray(CLASS_NAME_LENGTH)
        user32.EnumWindows(
            { window, _ ->
                val owner = IntByReference()
                user32.GetWindowThreadProcessId(window, owner)
                if (owner.value.toLong() == processId && user32.IsWindowVisible(window)) {
                    val length = user32.GetClassName(window, name, name.size)
                    if (String(name, 0, length) == BROWSER_WINDOW_CLASS) found += window
                }
                true
            },
            null,
        )
        // A browser has small windows of its own besides the page's (a tooltip, a menu): the page's is the largest.
        return found.maxByOrNull { window ->
            val rect = WinDef.RECT()
            if (user32.GetWindowRect(window, rect)) (rect.right - rect.left).toLong() * (rect.bottom - rect.top) else 0L
        }
    }

    fun exists(window: WinDef.HWND): Boolean = user32.IsWindow(window)

    /** Whether the window is on screen: visible and not minimized. */
    fun isShown(window: WinDef.HWND): Boolean = user32.IsWindowVisible(window) && minimized?.IsIconic(window) != true

    /** The visible edges of the window, without the invisible resize border Windows draws around it. */
    fun frameOf(window: WinDef.HWND): Frame? {
        val rect = WinDef.RECT()
        val read = dwm?.DwmGetWindowAttribute(window, EXTENDED_FRAME_BOUNDS, rect, rect.size()) == 0 || user32.GetWindowRect(window, rect)
        return if (read) Frame(rect.left, rect.top, rect.right, rect.bottom) else null
    }

    /** Makes [owned] a window owned by [owner]: it stays above it and is minimized and closed with it. */
    fun ownBy(
        owned: WinDef.HWND,
        owner: WinDef.HWND,
    ): Boolean = runCatching { user32.SetWindowLongPtr(owned, WinUser.GWL_HWNDPARENT, owner.pointer) }.isSuccess

    fun place(
        window: WinDef.HWND,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
    ) {
        user32.SetWindowPos(window, null, x, y, width, height, WinUser.SWP_NOACTIVATE or WinUser.SWP_NOZORDER)
    }

    private const val BROWSER_WINDOW_CLASS = "Chrome_WidgetWin_1"
    private const val CLASS_NAME_LENGTH = 256
    private const val EXTENDED_FRAME_BOUNDS = 9
}

/** Runs [block] on the event thread, now when this is it. */
internal fun onEventThread(block: () -> Unit) {
    if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeLater(block)
}
