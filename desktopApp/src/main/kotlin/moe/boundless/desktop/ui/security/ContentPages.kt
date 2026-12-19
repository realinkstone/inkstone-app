package moe.boundless.desktop.ui.security

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsViewModel
import moe.boundless.ui.app.settings.content.ContentScreen
import moe.boundless.ui.app.settings.sources.SourcePreferencesScreen

/** Source Preferences: the shared Mint page. */
@Composable
internal fun SourcePreferencesPage() {
    val holder = rememberHolder<SettingsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SettingsEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        SourcePreferencesScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}

/** Content: the shared Mint page, covers and ratings. */
@Composable
internal fun ContentSettingsPage() {
    val holder = rememberHolder<SettingsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SettingsEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        ContentScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
