package moe.boundless.desktop.ui.security

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.security.parental.ParentalControlsViewModel
import moe.boundless.feature.security.parental.ParentalEvent
import moe.boundless.feature.security.parental.ParentalStage
import moe.boundless.ui.app.settings.pages.ParentalScreen as MintParentalScreen

/** Parental Controls: the shared Mint page. While a PIN is typed the digit keys type it and Back cancels it. */
@Composable
internal fun ParentalPage() {
    val holder = rememberHolder<ParentalControlsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: ParentalEvent -> holder.onEvent(event) } }
    val choosing = state.stage == ParentalStage.CreatingPin || state.stage == ParentalStage.ChangingPin
    val typing = choosing || (state.stage == ParentalStage.Locked && !state.keypadLocked)
    val cancellable = choosing || state.verifying != null
    SettingsMintPage { padding, animate, onBack ->
        Box(Modifier.fillMaxSize().pinTyping(typing, { send(ParentalEvent.Digit(it)) }, { send(ParentalEvent.Backspace) })) {
            MintParentalScreen(
                state,
                send,
                onBack = { if (cancellable) send(ParentalEvent.CancelPin) else onBack() },
                contentPadding = padding,
                animate = animate,
            )
        }
    }
}
