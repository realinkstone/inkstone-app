package moe.boundless.kmp.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.theme.LocalPanelTheme
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.ui.mint.MintNoIndication

/**
 * The theme of the window: Material 3 colors, shapes and type made from the resolved [look], and the panel look beside it
 * (`MaterialTheme.panel`). The page color fills the window, so a resize never shows another color behind the content.
 */
@Composable
internal fun BoundlessTheme(
    look: ResolvedLook = ResolvedLook.Default,
    content: @Composable () -> Unit,
) {
    val panel = remember(look) { PanelTheme(look) }
    CompositionLocalProvider(LocalPanelTheme provides panel, LocalContentColor provides panel.text) {
        MaterialTheme(
            colorScheme = panel.colorScheme,
            shapes = panel.shapes.material,
            typography = panel.typography.material,
        ) {
            // No stock hover box or ripple anywhere in the window: every control draws its own.
            CompositionLocalProvider(LocalIndication provides MintNoIndication) {
                Box(Modifier.fillMaxSize().background(panel.background)) { content() }
            }
        }
    }
}
