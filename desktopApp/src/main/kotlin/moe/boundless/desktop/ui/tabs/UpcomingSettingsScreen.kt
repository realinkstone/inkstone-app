package moe.boundless.desktop.ui.tabs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.library.tabs.UpcomingSettingsEvent
import moe.boundless.feature.library.tabs.UpcomingSettingsViewModel
import moe.boundless.ui.app.settings.upcoming.UpcomingSettingsScreen as MintUpcomingSettingsScreen

/** The Upcoming settings page: the shared Mint screen. Every change is kept at once. */
@Composable
internal fun UpcomingSettingsScreen() {
    val holder = rememberHolder<UpcomingSettingsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: UpcomingSettingsEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintUpcomingSettingsScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
