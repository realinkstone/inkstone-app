package app.inkstone.ios.platform

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.inkstone.ui.app.security.InkLockLayer
import app.inkstone.ui.app.security.rememberInkShade
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.feature.security.lock.AppLockGate
import org.koin.mp.KoinPlatform
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

/**
 * Draws the app and, over it, what App Lock asks for, as the Android app does: Inkstone's lock screen while the lock holds, and the
 * plain cover when Hide in App Switcher is on and the app is not in front, in the app's own light or dark. The app stays composed
 * underneath, so its screens keep their place through a lock, but a screen reader cannot reach it while the lock is up. The gate
 * hears the app's comings and goings from the startup, not from here, so it follows them even before this is drawn.
 */
@Composable
internal fun IosLockOverlay(content: @Composable () -> Unit) {
    val koin = remember { KoinPlatform.getKoin() }
    val gate = remember(koin) { koin.get<AppLockGate>() }
    val appearance = remember(koin) { koin.get<AppearancePreferences>() }
    val state by gate.state.collectAsState()
    val shade = rememberInkShade(appearance, isSystemInDarkTheme())
    Box(Modifier.fillMaxSize()) {
        Box(if (state.blocksApp) Modifier.clearAndSetSemantics { } else Modifier) { content() }
        if (state.blocksApp || state.coverShown) {
            InkLockLayer(
                state,
                gate::onEvent,
                dark = shade.dark,
                black = shade.black,
                contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
                animate = !UIAccessibilityIsReduceMotionEnabled(),
            )
        }
    }
}
