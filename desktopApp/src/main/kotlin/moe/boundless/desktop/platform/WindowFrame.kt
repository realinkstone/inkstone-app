package moe.boundless.desktop.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import kotlinx.coroutines.delay
import java.awt.Component
import java.awt.Frame
import java.awt.KeyboardFocusManager
import javax.swing.SwingUtilities

/** What a page may ask of the window around it: a title of its own, and the whole screen. */
internal interface WindowFrame {
    /** Whether the window fills the screen with no frame. Reading it from a composable follows the changes. */
    val fullscreen: Boolean

    /** Fills the screen with the window, or gives it back to the size it had. */
    fun toggleFullscreen()

    /** The window as a parent for a dialog of the system, or null when there is none. */
    val parent: Frame?

    /** Shows [title] in the title bar, or the name of the app for null. */
    fun title(title: String?)
}

/** The window of a test, which has no frame: every ask is a quiet no. */
internal object NoWindowFrame : WindowFrame {
    override val fullscreen: Boolean = false

    override val parent: Frame? = null

    override fun toggleFullscreen() = Unit

    override fun title(title: String?) = Unit
}

/**
 * Whether the window has taken the screen, and what is needed to give it back: a state the pages read, and the saving of the window
 * bounds looks at it. It lives above the window, so a window that is made again (see the key of the window in `main`) still finds the
 * screen taken and the exact bounds and style to give back.
 */
internal class FullscreenFlag {
    var on: Boolean by mutableStateOf(false)
        internal set

    /** What the window was before the native full screen took it, or null while it has not. */
    internal var before: WindowBefore? = null

    /** The placement the window had before the full screen of the window state took it (the fallback). */
    internal var placementBefore: WindowPlacement = WindowPlacement.Floating
}

/**
 * The one switch of the full screen: F11, Escape and the button of the reader all end here. [taker] covers the monitor with the
 * window itself (see [NativeFullscreen]); with none, or when it fails, the full screen of the window state is the fallback.
 */
internal class FullscreenSwitch(
    private val state: WindowState,
    private val flag: FullscreenFlag,
    private val taker: ScreenTaker?,
) {
    val fullscreen: Boolean get() = flag.on || state.placement == WindowPlacement.Fullscreen

    fun toggle() {
        if (fullscreen) leave() else enter()
    }

    /** A window made while the screen was taken takes it again. When that fails the flag is cleared, so no page believes in a full screen. */
    fun resume() {
        if (flag.on && taker?.resume() != true) flag.on = false
    }

    private fun enter() {
        if (taker?.enter() == true) {
            flag.on = true
        } else {
            flag.placementBefore = state.placement
            state.placement = WindowPlacement.Fullscreen
        }
    }

    private fun leave() {
        if (flag.on) {
            taker?.leave()
            flag.on = false
        } else {
            state.placement = flag.placementBefore
        }
    }
}

/**
 * The frame around the pages: the window the app opened, and the state that holds its place. On Windows the screen is taken by the
 * window itself, with no frame (see [NativeFullscreen]); anywhere else, or when that fails, by the full screen of the window state.
 */
internal class ComposeWindowFrame(
    private val window: Frame,
    state: WindowState,
    flag: FullscreenFlag,
    private val appTitle: String,
    taker: ScreenTaker? = if (HostOs.current == HostOs.Windows) NativeFullscreen(window, flag) else null,
) : WindowFrame {
    private val screen = FullscreenSwitch(state, flag, taker)

    override val fullscreen: Boolean get() = screen.fullscreen

    override val parent: Frame get() = window

    override fun toggleFullscreen() {
        val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner
        screen.toggle()
        keepFocus(owner)
    }

    /** For a window that was made while the screen was taken: waits for the window to exist, then covers the monitor again. */
    suspend fun resume() {
        if (!screen.fullscreen) return
        var waited = 0L
        while (!window.isDisplayable && waited < DISPLAY_WAIT_MILLIS) {
            delay(DISPLAY_STEP_MILLIS)
            waited += DISPLAY_STEP_MILLIS
        }
        screen.resume()
        WindowFocus.focusPages(window)
    }

    // The switch must not take the keys with it: whatever had the focus asks for it again once the window has settled.
    private fun keepFocus(owner: Component?) {
        if (owner == null || !SwingUtilities.isDescendingFrom(owner, window)) return
        owner.requestFocusInWindow()
        SwingUtilities.invokeLater { owner.requestFocusInWindow() }
    }

    override fun title(title: String?) {
        window.title = title ?: appTitle
    }

    private companion object {
        const val DISPLAY_WAIT_MILLIS = 2_000L
        const val DISPLAY_STEP_MILLIS = 20L
    }
}

/** The frame of the window the page is in. */
internal val LocalWindowFrame = staticCompositionLocalOf<WindowFrame> { NoWindowFrame }
