package moe.boundless.kmp.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.social.friends.FriendPrivacyEvent
import moe.boundless.feature.social.friends.FriendPrivacyViewModel
import moe.boundless.feature.social.friends.FriendRequestsEvent
import moe.boundless.feature.social.friends.FriendRequestsViewModel
import moe.boundless.feature.social.friends.UserProfileActionsEvent
import moe.boundless.feature.social.friends.UserProfileActionsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.community.FriendPrivacyScreen
import moe.boundless.ui.app.community.FriendRequestsScreen
import moe.boundless.ui.app.community.ReaderProfileScreen
import moe.boundless.ui.app.community.ReaderProfileTarget
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Friend requests, sent and received, and nudges: the shared Mint page over the shared holder. */
@Composable
internal fun FriendRequestsRoute(nav: CommunityNav) {
    val viewModel = koinViewModel<FriendRequestsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (FriendRequestsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val actions = rememberHomeActions(nav, nav.back)
    val options = rememberCommunityOptions()
    MintPage { padding, animate ->
        FriendRequestsScreen(state, onEvent, nav.back, actions, options, contentPadding = padding, animate = animate)
    }
}

/** What friends can see, who may nudge, and the block list: the shared Mint page over the shared holder. */
@Composable
internal fun FriendPrivacyRoute(nav: CommunityNav) {
    val viewModel = koinViewModel<FriendPrivacyViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (FriendPrivacyEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate ->
        FriendPrivacyScreen(state, onEvent, nav.back, contentPadding = padding, animate = animate)
    }
}

/** Another reader's card and the friend buttons that fit how the two of you stand: the shared Mint page. */
@Composable
internal fun ReaderProfileRoute(
    target: ReaderTarget,
    nav: CommunityNav,
) {
    val viewModel =
        koinViewModel<UserProfileActionsViewModel>(
            key = "reader-${target.username}",
            parameters = { parametersOf(target.username, target.friend) },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (UserProfileActionsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val options = rememberCommunityOptions()
    val shared =
        remember(target) { ReaderProfileTarget(target.username, target.name, target.portrait, target.accent, target.friend, target.look) }
    MintPage { padding, animate ->
        ReaderProfileScreen(shared, state, onEvent, nav.back, options, contentPadding = padding, animate = animate)
    }
}
