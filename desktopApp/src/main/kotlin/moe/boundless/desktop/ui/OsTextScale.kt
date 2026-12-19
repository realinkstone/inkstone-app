package moe.boundless.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.desktop.platform.SystemTheme
import moe.boundless.desktop.platform.osTextScaleOf
import moe.boundless.desktop.platform.systemThemeOfHost

/** The Windows text size as a font scale multiplier, read again each time the window regains focus. */
@Composable
internal fun rememberOsTextScale(theme: SystemTheme = remember { systemThemeOfHost() }): Float {
    var scale by remember { mutableFloatStateOf(1f) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) {
        if (focused) scale = withContext(Dispatchers.IO) { osTextScaleOf(runCatching { theme.textScalePercent() }.getOrNull()) }
    }
    return scale
}
