package moe.boundless.desktop.platform

import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.SwingUtilities
import javax.swing.Timer

/** Brings the window of the app forward from outside the composition: a click on the notification icon, say. */
internal object WindowFocus {
    /** Restores the window from the taskbar when it was minimized and puts it in front. Does nothing when no window is open. */
    fun bringToFront() {
        if (GraphicsEnvironment.isHeadless()) return
        SwingUtilities.invokeLater {
            val frame = Frame.getFrames().firstOrNull { it.isDisplayable && it.isVisible } ?: return@invokeLater
            if (frame.extendedState and Frame.ICONIFIED != 0) frame.extendedState = frame.extendedState and Frame.ICONIFIED.inv()
            frame.toFront()
            focusPages(frame)
        }
    }

    /**
     * Puts the keyboard back in the pages: in the component that reads the keys, never in the frame around it. Asking the frame for the
     * focus makes the frame itself the owner, and then no shortcut reaches the pages until the first click.
     */
    fun focusPages(window: Window) {
        val target = window.focusTraversalPolicy?.getInitialComponent(window) ?: return
        if (target !== window) target.requestFocusInWindow()
    }

    /**
     * Keeps the keys of the pages alive: whenever the window gains the focus with nobody to read the keys (a window that opened
     * maximized, one that came back from the tray), the pages get it. Also once shortly after the window is shown.
     */
    fun keepKeysInPages(window: Window): () -> Unit {
        val listener =
            object : WindowAdapter() {
                override fun windowGainedFocus(event: WindowEvent) {
                    SwingUtilities.invokeLater { restoreIfLost(window) }
                }
            }
        window.addWindowFocusListener(listener)
        val first = Timer(FIRST_CHECK_MILLIS) { restoreIfLost(window) }.apply { isRepeats = false }
        first.start()
        return {
            first.stop()
            window.removeWindowFocusListener(listener)
        }
    }

    private fun restoreIfLost(window: Window) {
        if (!window.isFocused) return
        val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner
        if (owner == null || owner === window) focusPages(window)
    }

    private const val FIRST_CHECK_MILLIS = 400
}
