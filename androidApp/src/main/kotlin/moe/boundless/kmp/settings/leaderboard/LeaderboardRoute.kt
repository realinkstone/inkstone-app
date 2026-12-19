package moe.boundless.kmp.settings.leaderboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.leaderboard.LeaderboardViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.community.LeaderboardScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Leaderboards page, pushed over the tabs from the Stats tab: the shared Mint screen over the shared [LeaderboardViewModel]. */
@Composable
internal fun LeaderboardRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<LeaderboardViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintPage { padding, animate ->
        LeaderboardScreen(state, viewModel::onEvent, onBack, contentPadding = padding, animate = animate)
    }
}
