package moe.boundless.kmp.settings.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.cards.CardBadgesEvent
import moe.boundless.feature.settings.cards.CardBadgesViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.cards.CardBadgesScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Card Badges page over the shared Mint [CardBadgesScreen]. */
@Composable
fun CardBadgesRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<CardBadgesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (CardBadgesEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> CardBadgesScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
