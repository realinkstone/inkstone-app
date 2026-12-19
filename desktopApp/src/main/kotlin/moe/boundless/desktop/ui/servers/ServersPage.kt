package moe.boundless.desktop.ui.servers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.servers.ServersEvent
import moe.boundless.feature.settings.servers.ServersViewModel
import moe.boundless.ui.app.settings.servers.ServersScreen as MintServersScreen

/** The Servers page: the shared Mint screen. */
@Composable
internal fun ServersScreen() {
    val holder = rememberHolder<ServersViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: ServersEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintServersScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
