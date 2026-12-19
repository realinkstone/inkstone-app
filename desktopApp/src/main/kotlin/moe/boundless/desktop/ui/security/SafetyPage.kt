package moe.boundless.desktop.ui.security

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.security.safety.SourceSafetyEvent
import moe.boundless.feature.security.safety.SourceSafetyViewModel
import moe.boundless.ui.app.settings.pages.SourceSafetyScreen as MintSourceSafetyScreen

/** Source Safety: the shared Mint page. */
@Composable
internal fun SourceSafetyPage() {
    val holder = rememberHolder<SourceSafetyViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SourceSafetyEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintSourceSafetyScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
