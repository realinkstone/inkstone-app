package moe.boundless.kmp.community

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.social.friends.FriendRequestsEvent
import moe.boundless.feature.social.friends.FriendRequestsViewModel
import moe.boundless.feature.social.friends.FriendsListEvent
import moe.boundless.feature.social.friends.FriendsListViewModel
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.SeasonEndedUiState
import moe.boundless.feature.social.guilds.SeasonEndedViewModel
import moe.boundless.feature.social.home.BoardPhase
import moe.boundless.feature.social.home.CommunityHomeEvent
import moe.boundless.feature.social.home.CommunityHomeViewModel
import moe.boundless.feature.social.home.CommunitySegment
import moe.boundless.feature.social.shares.ShareInboxEvent
import moe.boundless.feature.social.shares.ShareInboxViewModel
import moe.boundless.kmp.navigation.LocalTabBarClearance
import moe.boundless.kmp.ui.MintPage
import moe.boundless.kmp.ui.panel.LocalAppLocked
import moe.boundless.ui.app.community.CommunityHomeActions
import moe.boundless.ui.app.community.CommunityHomeScreen
import moe.boundless.ui.app.community.ReaderProfileTarget
import org.koin.compose.viewmodel.koinViewModel

/** The Community home, pushed over the tabs or as a tab root ([asTab], no back arrow): the shared Mint screen over the shared holders. */
@Composable
internal fun CommunityHomeRoute(
    nav: CommunityNav,
    asTab: Boolean = false,
) {
    val viewModel = koinViewModel<CommunityHomeViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (CommunityHomeEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    OnReturn(loaded = state.phase != BoardPhase.Loading) { if (state.phase != BoardPhase.Loading) onEvent(CommunityHomeEvent.Refresh) }
    // The push of a shared title links to the Friends segment.
    val friendsLink by FriendsLinkRequests.pending.collectAsStateWithLifecycle()
    LaunchedEffect(friendsLink) {
        if (!friendsLink) return@LaunchedEffect
        onEvent(CommunityHomeEvent.SelectSegment(CommunitySegment.Friends))
        FriendsLinkRequests.consume()
    }
    val friends = koinViewModel<FriendsListViewModel>()
    val friendsState by friends.state.collectAsStateWithLifecycle()
    OnReturn(loaded = friendsState.phase != SocialPhase.Loading) {
        if (friendsState.phase != SocialPhase.Loading) friends.onEvent(FriendsListEvent.Refresh)
    }
    // The counts of the menu: requests and unopened shares, kept fresh whichever segment is open.
    val requests = koinViewModel<FriendRequestsViewModel>()
    val requestState by requests.state.collectAsStateWithLifecycle()
    OnReturn(loaded = requestState.phase != SocialPhase.Loading) {
        if (requestState.phase != SocialPhase.Loading) requests.onEvent(FriendRequestsEvent.Refresh)
    }
    val shares = koinViewModel<ShareInboxViewModel>(key = "friends-shares")
    val shareState by shares.state.collectAsStateWithLifecycle()
    OnReturn(loaded = shareState.phase != SocialPhase.Loading) {
        if (shareState.phase != SocialPhase.Loading) shares.onEvent(ShareInboxEvent.Refresh)
    }
    val season = koinViewModel<SeasonEndedViewModel>()
    val seasonState by season.state.collectAsStateWithLifecycle()
    val viewer = rememberViewerCommunity(signedIn = true)
    val options = rememberCommunityOptions()
    val actions = rememberHomeActions(nav, if (asTab) null else nav.back)
    val clearance = LocalTabBarClearance.current
    MintPage { padding, animate ->
        CommunityHomeScreen(
            state = state,
            onEvent = onEvent,
            friends = friendsState,
            onFriendsEvent = friends::onEvent,
            requests = requestState,
            onRequestsEvent = requests::onEvent,
            unopenedShares = shareState.unopened,
            season = if (LocalAppLocked.current) SeasonEndedUiState() else seasonState,
            onSeasonEvent = season::onEvent,
            viewer = viewer,
            actions = actions,
            options = options,
            contentPadding =
                PaddingValues(
                    start = padding.calculateLeftPadding(LayoutDirection.Ltr),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateRightPadding(LayoutDirection.Ltr),
                    bottom = padding.calculateBottomPadding() + clearance,
                ),
            animate = animate,
        )
    }
}

/** The pages the shared Community screens lead to, as the lambdas of [nav]. */
@Composable
internal fun rememberHomeActions(
    nav: CommunityNav,
    onBack: (() -> Unit)?,
): CommunityHomeActions =
    remember(nav, onBack) {
        CommunityHomeActions(
            onBack = onBack,
            openRequests = nav.openRequests,
            openPrivacy = nav.openPrivacy,
            openDiscover = nav.openDiscover,
            openShares = nav.openShares,
            openGuild = nav.openGuild,
            openReader = { target: ReaderProfileTarget ->
                nav.openReader(ReaderTarget(target.username, target.name, target.portrait, target.accent, target.friend, target.look))
            },
        )
    }
