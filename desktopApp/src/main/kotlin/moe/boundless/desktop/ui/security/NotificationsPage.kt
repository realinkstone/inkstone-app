package moe.boundless.desktop.ui.security

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.notifications.NotificationsEvent
import moe.boundless.feature.settings.notifications.NotificationsViewModel
import moe.boundless.ui.app.settings.pages.NotificationsScreen as MintNotificationsScreen

/** Notifications: the shared Mint page, with the way into the system's notification settings. */
@Composable
internal fun NotificationsPage() {
    val holder = rememberHolder<NotificationsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: NotificationsEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintNotificationsScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
