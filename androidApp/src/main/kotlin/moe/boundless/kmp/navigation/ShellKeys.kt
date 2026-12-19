package moe.boundless.kmp.navigation

import android.view.KeyEvent
import androidx.compose.runtime.Stable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import moe.boundless.core.model.navigation.SidebarMode

/** A hardware key the shell answers. */
internal enum class ShellKey {
    /** Control and backslash: summons or dismisses the slid over sidebar, and collapses a docked one. */
    ToggleSidebar,

    /** Escape: puts the slid over sidebar away. Left alone while it is closed. */
    Escape,
}

/** The two chords of the shell, as the activity sees them. Kept apart from `KeyEvent` so a JVM test can drive them. */
internal object ShellKeyMap {
    /** The key this press stands for, or null for any other. Backslash counts only with Control held (Command is Apple's chord). */
    fun of(
        keyCode: Int,
        controlPressed: Boolean,
    ): ShellKey? =
        when {
            keyCode == KeyEvent.KEYCODE_ESCAPE -> ShellKey.Escape
            keyCode == KeyEvent.KEYCODE_BACKSLASH && controlPressed -> ShellKey.ToggleSidebar
            else -> null
        }
}

/** What the tab scaffold does with a key. */
internal enum class KeyReaction {
    /** Slide the sidebar over the page. */
    OpenSidebar,

    /** Put the slid over sidebar away. */
    CloseSidebar,

    /** Collapse the docked sidebar, which leaves the bar and a sidebar to summon. */
    CollapseSidebar,

    /** Nothing: the key is not the shell's in this window. */
    None,
}

/**
 * What [key] does in a window whose sidebar is [sidebar], with the slid over sidebar [open] or not (the Flutter `_handleKey`):
 * Control and backslash toggles the slid over sidebar, collapses a docked one, and does nothing where there is no sidebar; Escape
 * closes the slid over sidebar and is left alone while it is closed.
 */
internal fun reactionTo(
    key: ShellKey,
    sidebar: SidebarMode,
    open: Boolean,
): KeyReaction =
    when (key) {
        ShellKey.Escape -> {
            if (open) KeyReaction.CloseSidebar else KeyReaction.None
        }

        ShellKey.ToggleSidebar -> {
            when (sidebar) {
                SidebarMode.Drawer -> if (open) KeyReaction.CloseSidebar else KeyReaction.OpenSidebar
                SidebarMode.Docked -> KeyReaction.CollapseSidebar
                SidebarMode.None -> KeyReaction.None
            }
        }
    }

/**
 * Carries the shell's keys from the activity, which sees every key before any view, to the tab scaffold. A key is dropped when the
 * scaffold is not in front: the Flutter handler ignores keys while a pushed route covers the shell. The activity owns one and
 * hands it to `AppShell`; nothing else holds it.
 */
@Stable
internal class ShellKeys {
    private val shared = MutableSharedFlow<ShellKey>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The keys pressed while someone is collecting. */
    val events: Flow<ShellKey> get() = shared

    /** Offers a key press. Returns true when [key] is a chord nothing else uses, so the activity should consume it. */
    fun offer(key: ShellKey): Boolean {
        shared.tryEmit(key)
        return key == ShellKey.ToggleSidebar
    }
}
