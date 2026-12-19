package moe.boundless.kmp.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.feature.settings.appearance.LookEnvironmentHub

/**
 * Feeds the [hub] with what Android says: the system dark mode, the wallpaper color on Android 12 and later, battery saver, the
 * thermal status and the high contrast text switch. Put it above [BoundlessTheme], never inside it, because the theme overrides
 * the night bit that `isSystemInDarkTheme()` reads here. It draws nothing and listens only while the app is started.
 */
@Composable
internal fun LookEnvironmentSource(hub: LookEnvironmentHub) {
    val context = LocalContext.current
    // The wallpaper color arrives with a configuration change, so the configuration keys the read.
    val configuration = LocalConfiguration.current
    val systemDark = isSystemInDarkTheme()
    val first = remember(context) { DeviceSignals.read(context) }
    val signals by remember(context) { DeviceSignals.changes(context) }.collectAsStateWithLifecycle(initialValue = first)
    val seed = remember(context, configuration) { wallpaperSeed(context) }
    val environment =
        LookEnvironments.of(
            systemDark = systemDark,
            wallpaperSeed = seed,
            lowPower = signals.lowPower,
            thermalStatus = signals.thermalStatus,
            highContrast = signals.highContrast,
        )
    LaunchedEffect(hub, environment) { hub.update(environment) }
}

/**
 * Gives the [hub] its first value at once, before the first frame, so a phone in dark mode on the System display setting does
 * not draw one light frame. It reads the same things [LookEnvironmentSource] does; the night bit comes from the real
 * configuration of [context], which nothing has overridden yet.
 */
internal fun primeLookEnvironment(
    context: Context,
    hub: LookEnvironmentHub,
) {
    val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    hub.update(currentEnvironment(context, systemDark = night == Configuration.UI_MODE_NIGHT_YES))
}

private fun currentEnvironment(
    context: Context,
    systemDark: Boolean,
): LookEnvironment {
    val signals = DeviceSignals.read(context)
    return LookEnvironments.of(systemDark, wallpaperSeed(context), signals.lowPower, signals.thermalStatus, signals.highContrast)
}

// The dynamic scheme's primary is the Wallpaper accent seed. Before Android 12 there is none, and the accent shows Default.
private fun wallpaperSeed(context: Context): Int? =
    if (Build.VERSION.SDK_INT >=
        Build.VERSION_CODES.S
    ) {
        dynamicDarkColorScheme(context).primary.toArgb()
    } else {
        null
    }
