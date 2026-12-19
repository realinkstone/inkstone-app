package moe.boundless.kmp.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import moe.boundless.kmp.community.CommunityHomeRoute
import moe.boundless.kmp.community.CommunityNav
import moe.boundless.kmp.community.DiscoverRoute
import moe.boundless.kmp.community.FriendPrivacyRoute
import moe.boundless.kmp.community.FriendRequestsRoute
import moe.boundless.kmp.community.GuildLookRoute
import moe.boundless.kmp.community.GuildPageRoute
import moe.boundless.kmp.community.GuildSettingsRoute
import moe.boundless.kmp.community.MembersRoute
import moe.boundless.kmp.community.RanksEditorRoute
import moe.boundless.kmp.community.ReaderProfileRoute
import moe.boundless.kmp.community.ReaderTarget
import moe.boundless.kmp.community.RequestsQueueRoute
import moe.boundless.kmp.community.ShareInboxRoute

/** The Community pages pushed over the tabs, one destination for each screen. */
internal fun NavGraphBuilder.communityPages(actions: TabsActions) {
    composable<CommunityDest> { CommunityHomeRoute(nav = rememberNav(actions)) }
    composable<FriendRequestsDest> { FriendRequestsRoute(nav = rememberNav(actions)) }
    composable<FriendPrivacyDest> { FriendPrivacyRoute(nav = rememberNav(actions)) }
    composable<ShareInboxDest> { ShareInboxRoute(nav = rememberNav(actions)) }
    composable<ReaderProfileDest> { entry ->
        ReaderProfileRoute(target = ReaderTarget.of(entry.toRoute<ReaderProfileDest>()), nav = rememberNav(actions))
    }
    composable<DiscoverDest> { DiscoverRoute(nav = rememberNav(actions)) }
    composable<GuildDest> { entry -> GuildPageRoute(slug = entry.toRoute<GuildDest>().slug, nav = rememberNav(actions)) }
    composable<GuildMembersDest> { entry -> MembersRoute(slug = entry.toRoute<GuildMembersDest>().slug, nav = rememberNav(actions)) }
    composable<GuildRequestsDest> { entry ->
        RequestsQueueRoute(slug = entry.toRoute<GuildRequestsDest>().slug, nav = rememberNav(actions))
    }
    composable<GuildRanksDest> { entry -> RanksEditorRoute(slug = entry.toRoute<GuildRanksDest>().slug, nav = rememberNav(actions)) }
    composable<GuildSettingsDest> { entry ->
        GuildSettingsRoute(slug = entry.toRoute<GuildSettingsDest>().slug, nav = rememberNav(actions))
    }
    composable<GuildLookDest> { entry -> GuildLookRoute(slug = entry.toRoute<GuildLookDest>().slug, nav = rememberNav(actions)) }
}

@Composable
internal fun rememberNav(actions: TabsActions): CommunityNav =
    remember(actions) {
        CommunityNav(
            back = actions::back,
            openRequests = actions::openFriendRequests,
            openPrivacy = actions::openFriendPrivacy,
            openDiscover = actions::openDiscover,
            openGuild = actions::openGuild,
            openReader = { target -> actions.openReader(target.toDest()) },
            openMembers = actions::openGuildMembers,
            openGuildRequests = actions::openGuildRequests,
            openRanks = actions::openGuildRanks,
            openSettings = actions::openGuildSettings,
            openLook = actions::openGuildLook,
            openShares = actions::openShareInbox,
            openSeries = actions::openSeries,
            openSearchFor = actions::searchFor,
        )
    }
