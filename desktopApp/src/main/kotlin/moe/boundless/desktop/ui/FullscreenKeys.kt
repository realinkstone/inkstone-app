package moe.boundless.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.filterIsInstance
import moe.boundless.desktop.platform.LocalWindowFrame

/**
 * The keys of the whole screen, for every page and not only the reader: F11 takes it and gives it back, and Escape gives it back
 * first, before anything that was opened after the window went full, so the way out is always one key.
 */
@Composable
internal fun FullscreenKeys() {
    val frame = LocalWindowFrame.current
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(frame, shortcuts) {
        shortcuts.events.filterIsInstance<Shortcut.Fullscreen>().collect { frame.toggleFullscreen() }
    }
    BackHandler(enabled = frame.fullscreen) { frame.toggleFullscreen() }
}
