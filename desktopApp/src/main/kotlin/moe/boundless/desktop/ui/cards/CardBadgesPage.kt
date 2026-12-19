package moe.boundless.desktop.ui.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.cards.CardBadgesEvent
import moe.boundless.feature.settings.cards.CardBadgesViewModel
import moe.boundless.ui.app.settings.cards.CardBadgesScreen as MintCardBadgesScreen

/** The Card Badges page: the shared Mint screen. */
@Composable
internal fun CardBadgesScreen() {
    val holder = rememberHolder<CardBadgesViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: CardBadgesEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintCardBadgesScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
