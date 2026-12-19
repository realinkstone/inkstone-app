package moe.boundless.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import moe.boundless.desktop.platform.HostOs

/** What a key press asks of the window. */
internal sealed interface Shortcut {
    /** Ctrl and a digit: the tab at that place. */
    data class TabDigit(
        val digit: Int,
    ) : Shortcut

    /** Ctrl+F: put the cursor in the search field of the page. */
    data object Find : Shortcut

    /** Ctrl+K: open the settings search from any page. */
    data object SettingsSearch : Shortcut

    /** F5 or Ctrl+R: look again. */
    data object Refresh : Shortcut

    /** Ctrl+Comma: the quick reading settings panel of the reader in front. */
    data object ReaderSettings : Shortcut

    /** Escape or Alt+Left, or the back button of the mouse: back out one layer. */
    data object Back : Shortcut

    /** Alt+Right or the forward button of the mouse: the page that Back took off, again. */
    data object Forward : Shortcut

    /** Ctrl+B: fold the sidebar to its rail and back. */
    data object ToggleSidebar : Shortcut

    /** F11: the window takes the whole screen or gives it back. Handled in one place only, by `FullscreenKeys`. */
    data object Fullscreen : Shortcut

    /** Ctrl+Slash or F1: the list of the shortcuts. */
    data object CheatSheet : Shortcut

    /** Ctrl+PageDown or Ctrl+Tab (+1), Ctrl+PageUp or Ctrl+Shift+Tab (-1): the page after or before, in a tab that has pages. */
    data class Page(
        val step: Int,
    ) : Shortcut
}

/** The shortcut [event] is, or null for a key press that is none. Only the press counts, never the release. */
internal fun shortcutOf(
    event: KeyEvent,
    os: HostOs = HostOs.current,
): Shortcut? {
    if (event.type != KeyEventType.KeyDown) return null
    // AltGr arrives as Ctrl and Alt together on German, French, Spanish and Czech layouts: it types @ { [ and is no shortcut.
    if ((event.isCtrlPressed && event.isAltPressed) || event.isAltGraph()) return null
    val command = event.isCtrlPressed || event.isMetaPressed
    // On a Mac, Ctrl+K, Ctrl+B and Ctrl+F are text editing keys (kill line, back, forward), and Option with an arrow moves by word in
    // a text field: those take Command, and Back and Forward are Command with the brackets, as in a browser.
    val mac = os == HostOs.MacOs
    val named = if (mac) event.isMetaPressed else command
    val digit = DIGITS[event.key]
    return when {
        mac && event.isMetaPressed && event.key == Key.LeftBracket -> Shortcut.Back
        mac && event.isMetaPressed && event.key == Key.RightBracket -> Shortcut.Forward
        command && digit != null -> Shortcut.TabDigit(digit)
        named && event.key == Key.F -> Shortcut.Find
        named && event.key == Key.K -> Shortcut.SettingsSearch
        command && event.key == Key.R -> Shortcut.Refresh
        command && event.key == Key.PageDown -> Shortcut.Page(1)
        command && event.key == Key.PageUp -> Shortcut.Page(-1)
        command && event.key == Key.Tab -> Shortcut.Page(if (event.isShiftPressed) -1 else 1)
        command && event.key == Key.Comma -> Shortcut.ReaderSettings
        named && event.key == Key.B -> Shortcut.ToggleSidebar
        command && event.key == Key.Slash -> Shortcut.CheatSheet
        !mac && event.isAltPressed && event.key == Key.DirectionLeft -> Shortcut.Back
        !mac && event.isAltPressed && event.key == Key.DirectionRight -> Shortcut.Forward
        event.key == Key.F1 -> Shortcut.CheatSheet
        event.key == Key.F5 -> Shortcut.Refresh
        event.key == Key.F11 && !command -> Shortcut.Fullscreen
        event.key == Key.Escape -> Shortcut.Back
        else -> null
    }
}

/** Whether the AltGr key is down (the native event says so where Compose has no flag for it). */
internal fun KeyEvent.isAltGraph(): Boolean = (nativeKeyEvent as? java.awt.event.KeyEvent)?.isAltGraphDown == true

private val DIGITS: Map<Key, Int> =
    mapOf(
        Key.One to 1,
        Key.Two to 2,
        Key.Three to 3,
        Key.Four to 4,
        Key.Five to 5,
        Key.Six to 6,
        Key.Seven to 7,
        Key.Eight to 8,
        Key.Nine to 9,
    )

/** Carries the shortcuts of the window to the page that is showing. */
internal class ShortcutBus {
    private val flow = MutableSharedFlow<Shortcut>(extraBufferCapacity = BUFFER)

    val events: SharedFlow<Shortcut> = flow.asSharedFlow()

    fun emit(shortcut: Shortcut) = flow.tryEmit(shortcut)

    private companion object {
        const val BUFFER = 8
    }
}

internal val LocalShortcuts = staticCompositionLocalOf { ShortcutBus() }

/** The things that can be backed out of, the newest on top: Escape closes the top one and does nothing when there is none. */
internal class BackStack {
    private val handlers = mutableStateListOf<() -> Unit>()

    fun push(handler: () -> Unit) = handlers.add(handler)

    fun remove(handler: () -> Unit) = handlers.remove(handler)

    /** Runs the newest handler. False when nothing can be backed out of. */
    fun back(): Boolean {
        val top = handlers.lastOrNull() ?: return false
        top()
        return true
    }
}

internal val LocalBackStack = staticCompositionLocalOf { BackStack() }

/** While [enabled], Escape runs [onBack] unless something newer is on top of it. */
@Composable
internal fun BackHandler(
    enabled: Boolean = true,
    onBack: () -> Unit,
) {
    val stack = LocalBackStack.current
    val current by rememberUpdatedState(onBack)
    DisposableEffect(stack, enabled) {
        val handler: () -> Unit = { current() }
        if (enabled) stack.push(handler)
        onDispose { stack.remove(handler) }
    }
}
