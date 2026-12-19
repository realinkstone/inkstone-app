package moe.boundless.desktop.ui.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.cards.LibraryCardsEvent
import moe.boundless.feature.settings.cards.LibraryCardsViewModel
import moe.boundless.ui.app.settings.cards.LibraryCardsScreen as MintLibraryCardsScreen

/** The Library Cards page: the shared Mint screen. */
@Composable
internal fun LibraryCardsScreen() {
    val holder = rememberHolder<LibraryCardsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: LibraryCardsEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintLibraryCardsScreen(state, send, onBack, contentPadding = padding, animate = animate)
    }
}
