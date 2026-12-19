package moe.boundless.kmp.settings.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.cards.LibraryCardsEvent
import moe.boundless.feature.settings.cards.LibraryCardsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.cards.LibraryCardsScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Library Cards page over the shared Mint [LibraryCardsScreen]. */
@Composable
fun LibraryCardsRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<LibraryCardsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (LibraryCardsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate -> LibraryCardsScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
