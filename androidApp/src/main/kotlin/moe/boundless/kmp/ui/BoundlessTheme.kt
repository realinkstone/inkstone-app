package moe.boundless.kmp.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.theme.ConfigurationOverride
import moe.boundless.kmp.ui.theme.LocalPanelTheme
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.SystemBars

/**
 * The theme of the app: Material 3 colors, shapes and type made from the resolved [look] (design 4.1), the panel look beside it
 * (`MaterialTheme.panel`), the display mode applied to everything below it, and the system bars. The default look is dark with
 * the Default accent and Normal surfaces, so a preview that passes nothing still compiles and draws.
 *
 * The display mode reaches `isSystemInDarkTheme()` through a copy of the Compose configuration, so the reader chrome follows
 * Light, Dark and AMOLED without knowing about the look.
 */
@Composable
fun BoundlessTheme(
    look: ResolvedLook = ResolvedLook.Default,
    content: @Composable () -> Unit,
) {
    val panel = remember(look) { PanelTheme(look) }
    SystemBars(panel.systemBars)
    ConfigurationOverride(dark = panel.isDark) {
        // Text with no color of its own draws in the theme's text color, not in Compose's default content color, which is black.
        CompositionLocalProvider(LocalPanelTheme provides panel, LocalContentColor provides panel.text) {
            MaterialTheme(
                colorScheme = panel.colorScheme,
                shapes = panel.shapes.material,
                typography = panel.typography.material,
                content = content,
            )
        }
    }
}
