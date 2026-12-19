package moe.boundless.desktop.ui.moderation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.common.dateOnly
import moe.boundless.desktop.ui.common.dateTime
import moe.boundless.desktop.ui.common.relativeTime
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.moderation.ModerationEvent
import moe.boundless.feature.settings.moderation.ModerationViewModel
import moe.boundless.ui.app.settings.moderation.ModerationScreen as MintModerationScreen

/** The moderation panel (Route.Moderation), opened from the Profile page of the creator: the shared Mint screen. */
@Composable
internal fun ModerationScreen() {
    val holder = rememberHolder<ModerationViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: ModerationEvent -> holder.onEvent(event) } }
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts) {
        shortcuts.events.collect { if (it is Shortcut.Refresh) send(ModerationEvent.Refresh) }
    }
    SettingsMintPage { padding, animate, onBack ->
        MintModerationScreen(
            state,
            send,
            relative = { relativeTime(it.toLongOrNull()) },
            dateTime = { dateTime(it.toLongOrNull()) },
            dateOnly = { dateOnly(it.toLongOrNull()) },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}
