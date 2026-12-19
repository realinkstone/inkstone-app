package moe.boundless.desktop.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.ptr.IntByReference
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.platform.LocalWindowFrame
import java.awt.Window

/**
 * The title bar in the colors of the page, on Windows 11, so the window reads as one piece of glass and not a dark strip over it. Older
 * Windows ignores the attributes and keeps its own bar, which the dark mode switch of [moe.boundless.desktop.platform.WindowsChrome]
 * still draws.
 */
internal object TitleBar {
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

    private val dwm: Dwm? by lazy {
        if (HostOs.current == HostOs.Windows) runCatching { Native.load("dwmapi", Dwm::class.java) }.getOrNull() else null
    }

    /** The COLORREF of an ARGB color: blue, green, red from the high byte down. */
    internal fun colorRef(argb: Int): Int = ((argb and 0xFF) shl 16) or (argb and 0xFF00) or ((argb shr 16) and 0xFF)

    /** Paints [window]'s caption, border and title with [background], [border] and [text]. A failure leaves the bar as it was. */
    fun paint(
        window: Window,
        background: Color,
        border: Color,
        text: Color,
    ) {
        val api = dwm ?: return
        runCatching {
            val handle = WinDef.HWND(Native.getWindowPointer(window))
            api.DwmSetWindowAttribute(handle, CAPTION_COLOR, IntByReference(colorRef(background.toArgb())), Int.SIZE_BYTES)
            api.DwmSetWindowAttribute(handle, BORDER_COLOR, IntByReference(colorRef(border.toArgb())), Int.SIZE_BYTES)
            api.DwmSetWindowAttribute(handle, TEXT_COLOR, IntByReference(colorRef(text.toArgb())), Int.SIZE_BYTES)
        }
    }

    private const val BORDER_COLOR = 34
    private const val CAPTION_COLOR = 35
    private const val TEXT_COLOR = 36
}

/** Keeps the title bar in the colors of the page while the look changes. A window of a test has no bar and nothing happens. */
@Composable
internal fun TitleBarColors(
    background: Color,
    border: Color,
    text: Color,
) {
    val window = LocalWindowFrame.current.parent
    LaunchedEffect(window, background, border, text) { window?.let { TitleBar.paint(it, background, border, text) } }
}
