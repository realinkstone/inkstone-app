package moe.boundless.desktop.ui.security

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.security.applock.AppLockEvent
import moe.boundless.feature.security.applock.AppLockStage
import moe.boundless.feature.security.applock.AppLockViewModel
import moe.boundless.ui.app.settings.pages.AppLockScreen as MintAppLockScreen

private const val PIN_ONLY_NOTE = "Ask for a PIN when Reader opens. Separate from Parental Controls, which filters content."

/** App Lock: the shared Mint page. Choosing a PIN takes the page over, and the digit keys type it. */
@Composable
internal fun AppLockPage() {
    val holder = rememberHolder<AppLockViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: AppLockEvent -> holder.onEvent(event) } }
    val choosing = state.stage != AppLockStage.Settings
    // Only Windows has a device check to ask here (Windows Hello); elsewhere the page speaks of the PIN alone.
    val hello = HostOs.current == HostOs.Windows
    SettingsMintPage { padding, animate, onBack ->
        Box(
            Modifier.fillMaxSize().pinTyping(choosing, { send(AppLockEvent.Digit(it)) }, { send(AppLockEvent.Backspace) }),
        ) {
            MintAppLockScreen(
                state,
                send,
                onBack = { if (choosing) send(AppLockEvent.CancelPin) else onBack() },
                contentPadding = padding,
                animate = animate,
                biometricMissingNote =
                    if (hello) "${state.biometricName} is not set up on this computer. The PIN opens the app." else null,
                mainNote = if (hello) null else PIN_ONLY_NOTE,
            )
        }
    }
}
