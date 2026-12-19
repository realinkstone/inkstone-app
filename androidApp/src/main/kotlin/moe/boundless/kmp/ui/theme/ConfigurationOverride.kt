package moe.boundless.kmp.ui.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Makes [content] see the display mode of the app, not the phone's. `isSystemInDarkTheme()` reads the night bit of
 * `LocalConfiguration`, and the reader chrome calls it, so with this wrapper the reader follows Light, Dark and AMOLED with no
 * edit of its own. Only the Compose local is copied: the activity, its resources and the real configuration are untouched.
 */
@Composable
internal fun ConfigurationOverride(
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    val base = LocalConfiguration.current
    val configuration =
        remember(base, dark) {
            val wanted = nightUiMode(base.uiMode, dark)
            if (wanted == base.uiMode) base else Configuration(base).apply { uiMode = wanted }
        }
    CompositionLocalProvider(LocalConfiguration provides configuration, content = content)
}

/** [uiMode] with its night bits set to yes when [dark] and to no when not, every other bit (the UI type) kept. */
internal fun nightUiMode(
    uiMode: Int,
    dark: Boolean,
): Int {
    val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    return (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
}
