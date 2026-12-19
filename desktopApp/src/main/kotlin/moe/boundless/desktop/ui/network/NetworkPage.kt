package moe.boundless.desktop.ui.network

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.network.NetworkEvent
import moe.boundless.feature.settings.network.NetworkViewModel
import moe.boundless.ui.app.settings.network.NetworkScreen as MintNetworkScreen

/** The Network page: the shared Mint screen, and the Security Checks sheet where a check can be reviewed. */
@Composable
internal fun NetworkScreen() {
    val holder = rememberHolder<NetworkViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: NetworkEvent -> holder.onEvent(event) } }
    val registry = LocalKoin.current.get<WebViewHostRegistry>()
    var checks by remember { mutableStateOf(false) }
    SettingsMintPage { padding, animate, onBack ->
        MintNetworkScreen(state, send, onBack, { checks = true }, contentPadding = padding, animate = animate)
    }
    if (checks) SecurityChecksSheet(canVerify = registry.host !== NoWebViewHost, onDismiss = { checks = false })
}
