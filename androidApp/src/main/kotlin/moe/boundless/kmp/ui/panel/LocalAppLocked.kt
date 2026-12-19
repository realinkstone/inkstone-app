package moe.boundless.kmp.ui.panel

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True while App Lock covers the app. Dialogs, sheets and menus open their own windows above the lock screen, so every wrapper of
 * them draws nothing while this is true and comes back, with its state, when the app unlocks.
 */
internal val LocalAppLocked = staticCompositionLocalOf { false }
