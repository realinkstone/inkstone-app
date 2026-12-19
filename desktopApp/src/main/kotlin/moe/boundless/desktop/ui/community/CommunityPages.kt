package moe.boundless.desktop.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.channels.Channel
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.TitleShare
import moe.boundless.core.model.navigation.AppLink
import moe.boundless.core.model.navigation.AppLinkParser
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.ui.LocalKoinOrNull
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.relativeTime
import moe.boundless.desktop.ui.nav.CommunityRoute
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.desktop.ui.shell.LocalSidebarChoice
import moe.boundless.desktop.ui.tabs.TabsText
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.social.friends.FriendPrivacyViewModel
import moe.boundless.feature.social.friends.FriendRequestsEvent
import moe.boundless.feature.social.friends.FriendRequestsViewModel
import moe.boundless.feature.social.friends.FriendsListEvent
import moe.boundless.feature.social.friends.FriendsListViewModel
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.friends.UserProfileActionsViewModel
import moe.boundless.feature.social.guilds.ApplySheetViewModel
import moe.boundless.feature.social.guilds.DiscoverViewModel
import moe.boundless.feature.social.guilds.GuildLookEditorViewModel
import moe.boundless.feature.social.guilds.GuildPageViewModel
import moe.boundless.feature.social.guilds.GuildSettingsViewModel
import moe.boundless.feature.social.guilds.MembersViewModel
import moe.boundless.feature.social.guilds.RanksEditorViewModel
import moe.boundless.feature.social.guilds.RequestsQueueViewModel
import moe.boundless.feature.social.guilds.SeasonEndedViewModel
import moe.boundless.feature.social.home.BoardPhase
import moe.boundless.feature.social.home.CommunityHomeEvent
import moe.boundless.feature.social.home.CommunityHomeViewModel
import moe.boundless.feature.social.home.CommunitySegment
import moe.boundless.feature.social.shares.ShareCardViewModel
import moe.boundless.feature.social.shares.ShareInboxEvent
import moe.boundless.feature.social.shares.ShareInboxViewModel
import moe.boundless.ui.app.community.CommunityHomeActions
import moe.boundless.ui.app.community.CommunityHomeScreen
import moe.boundless.ui.app.community.CommunityOptions
import moe.boundless.ui.app.community.CommunitySidebar
import moe.boundless.ui.app.community.FriendPrivacyScreen
import moe.boundless.ui.app.community.FriendRequestsScreen
import moe.boundless.ui.app.community.GuildApplySheet
import moe.boundless.ui.app.community.GuildDiscoverScreen
import moe.boundless.ui.app.community.GuildLookScreen
import moe.boundless.ui.app.community.GuildMembersScreen
import moe.boundless.ui.app.community.GuildNav
import moe.boundless.ui.app.community.GuildPageScreen
import moe.boundless.ui.app.community.GuildQueueScreen
import moe.boundless.ui.app.community.GuildRanksScreen
import moe.boundless.ui.app.community.GuildSettingsScreen
import moe.boundless.ui.app.community.ReaderProfileScreen
import moe.boundless.ui.app.community.ReaderProfileTarget
import moe.boundless.ui.app.community.ShareCardScreen
import moe.boundless.ui.app.community.ShareInboxScreen
import moe.boundless.ui.app.community.ShareNav
import moe.boundless.ui.app.community.ViewerCommunity
import org.koin.core.parameter.parametersOf
import java.net.URLEncoder
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** The Community pages as the window draws them: each route to the Mint screen every platform shares, over its state holder. */
internal object CommunityPages {
    @Composable
    fun Page(route: CommunityRoute) {
        val nav = rememberCommunityNav()
        when (route) {
            CommunityRoute.Home -> CommunityHome(nav, tab = false)
            CommunityRoute.Requests -> RequestsPage(nav)
            CommunityRoute.Privacy -> PrivacyPage(nav)
            CommunityRoute.Discover -> DiscoverPage(nav)
            CommunityRoute.Shares -> SharesPage(nav)
            is CommunityRoute.Reader -> ReaderPage(route.target, nav)
            is CommunityRoute.Guild -> GuildPage(route.slug, nav)
            is CommunityRoute.GuildRequests -> QueuePage(route.slug, nav)
            is CommunityRoute.GuildRanks -> RanksPage(route.slug, nav)
            is CommunityRoute.GuildSettings -> SettingsPage(route.slug, nav)
            is CommunityRoute.GuildLook -> LookPage(route.slug, nav)
            is CommunityRoute.GuildMembers -> MembersPage(route.slug, nav)
        }
    }

    /** Searches [text] on the Search tab by queueing the `boundless://search` link the shell already routes. */
    fun searchVia(links: AppLinkRequests): (String) -> Unit =
        { text -> links.offer("boundless://search?q=" + URLEncoder.encode(text.trim(), Charsets.UTF_8)) }
}

/** The Community page as a tab of the sidebar: the same page without a back button. */
@Composable
internal fun CommunityTab() {
    CommunityHome(rememberCommunityNav(), tab = true)
}

/** Where the Community pages lead, as pushes on the window's navigator. */
private class CommunityNav(
    val back: () -> Unit,
    val push: (Route) -> Unit,
    val searchFor: (String) -> Unit,
) {
    fun openReader(target: ReaderProfileTarget) = push(CommunityRoute.Reader(target))

    fun openReader(person: Person) = openReader(readerTarget(person))

    val guild =
        GuildNav(
            back = back,
            openDiscover = { push(CommunityRoute.Discover) },
            openGuild = { push(CommunityRoute.Guild(it)) },
            openReader = { openReader(it) },
            openMembers = { push(CommunityRoute.GuildMembers(it)) },
            openRequests = { push(CommunityRoute.GuildRequests(it)) },
            openRanks = { push(CommunityRoute.GuildRanks(it)) },
            openSettings = { push(CommunityRoute.GuildSettings(it)) },
            openLook = { push(CommunityRoute.GuildLook(it)) },
        )

    fun home(onBack: (() -> Unit)?) =
        CommunityHomeActions(
            onBack = onBack,
            openRequests = { push(CommunityRoute.Requests) },
            openPrivacy = { push(CommunityRoute.Privacy) },
            openDiscover = { push(CommunityRoute.Discover) },
            openShares = { push(CommunityRoute.Shares) },
            openGuild = { push(CommunityRoute.Guild(it)) },
            openReader = { openReader(it) },
        )
}

@Composable
private fun rememberCommunityNav(): CommunityNav {
    val navigator = LocalNavigator.current
    val links = LocalKoinOrNull.current?.getOrNull<AppLinkRequests>()
    return remember(navigator, links) {
        val search = links?.let { CommunityPages.searchVia(it) } ?: {}
        CommunityNav(back = { navigator.pop() }, push = { navigator.push(it) }, searchFor = search)
    }
}

private fun readerTarget(person: Person) =
    ReaderProfileTarget(person.username, person.displayName, person.portrait, person.accent, friend = false, look = person.frame)

/** What the Community screens ask of the desktop: relative times, month names, the clipboard and the browser. */
@Composable
private fun rememberCommunityOptions(): CommunityOptions {
    val clipboard = LocalClipboardWriter.current
    val notices = LocalNotices.current
    return remember(clipboard, notices) {
        CommunityOptions(
            ago = { relativeTime(it) },
            monthName = { season -> seasonMonthName(season) },
            onCopy = { text -> if (clipboard.write(text)) notices(TabsText.COPIED) },
            onShareText = { text -> if (clipboard.write(text)) notices(TabsText.COPIED) },
            language = Locale.getDefault().language,
            onOpenUrl = { ExternalLinks.browse(it) },
        )
    }
}

/** "YYYY-MM" as the long name of the month, or the word itself when it does not parse. */
private fun seasonMonthName(season: String?): String? {
    if (season == null) return null
    val month = season.substringAfter('-', "").toIntOrNull()?.takeIf { it in 1..12 } ?: return season
    return Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
}

/** Runs [block] each time the page comes back to the front after being covered by another page. */
@Composable
private fun OnReturn(
    front: Boolean,
    block: () -> Unit,
) {
    val latest by rememberUpdatedState(block)
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(front) {
        if (front && seen) latest()
        if (front) seen = true
    }
}

/** Whether [route] is the page in front: a pushed page is when it is the top, the tab when nothing is pushed. */
@Composable
private fun isFront(route: Route?): Boolean {
    val navigator = LocalNavigator.current
    return navigator.top == route
}

/** The frame and chip the reader's own card wears, read from their guild once. Empty when signed out or without the social module. */
@Composable
private fun rememberViewerCommunity(): ViewerCommunity {
    val koin = LocalKoinOrNull.current
    var viewer by remember(koin) { mutableStateOf(ViewerCommunity()) }
    LaunchedEffect(koin) {
        val repository = koin?.getOrNull<GuildsRepository>() ?: return@LaunchedEffect
        val result = runCatching { repository.mine() }.getOrNull()
        if (result is CommunityResult.Success) viewer = ViewerCommunity.of(result.value?.card)
    }
    return viewer
}

@Composable
private fun CommunityHome(
    nav: CommunityNav,
    tab: Boolean,
) {
    val holder = rememberHolder<CommunityHomeViewModel>()
    val state by holder.state.collectAsState()
    val friends = rememberHolder<FriendsListViewModel>()
    val friendsState by friends.state.collectAsState()
    val requests = rememberHolder<FriendRequestsViewModel>()
    val requestState by requests.state.collectAsState()
    val shares = rememberHolder<ShareInboxViewModel>(key = "friends-shares")
    val shareState by shares.state.collectAsState()
    val season = rememberHolder<SeasonEndedViewModel>()
    val seasonState by season.state.collectAsState()
    val send = remember(holder) { { event: CommunityHomeEvent -> holder.onEvent(event) } }
    val front = isFront(if (tab) null else CommunityRoute.Home)
    OnReturn(front) {
        if (state.phase != BoardPhase.Loading) send(CommunityHomeEvent.Refresh)
        if (friendsState.phase != SocialPhase.Loading) friends.onEvent(FriendsListEvent.Refresh)
        if (requestState.phase != SocialPhase.Loading) requests.onEvent(FriendRequestsEvent.Refresh)
        if (shareState.phase != SocialPhase.Loading) shares.onEvent(ShareInboxEvent.Refresh)
    }
    // A request accepted on this page makes one friend more: the list reads again.
    var knownFriends by remember { mutableStateOf(0) }
    LaunchedEffect(requestState.counts.friends) {
        val now = requestState.counts.friends
        if (knownFriends > 0 && now == knownFriends + 1) friends.onEvent(FriendsListEvent.Refresh)
        knownFriends = now
    }
    // boundless://friends lands on the Friends segment, whether the page was open or opens now.
    LaunchedEffect(FriendsLinks.wantFriends) {
        if (FriendsLinks.wantFriends) {
            send(CommunityHomeEvent.SelectSegment(CommunitySegment.Friends))
            FriendsLinks.taken()
        }
    }
    val viewer = rememberViewerCommunity()
    val options = rememberCommunityOptions()
    val actions = remember(nav, tab) { nav.home(if (tab) null else nav.back) }
    val choice = LocalSidebarChoice.current
    val sidebar = choice?.let { CommunitySidebar(it.community) { on -> it.showCommunity(on) } }
    MintPushed { padding, animate ->
        CommunityHomeScreen(
            state = state,
            onEvent = send,
            friends = friendsState,
            onFriendsEvent = friends::onEvent,
            requests = requestState,
            onRequestsEvent = requests::onEvent,
            unopenedShares = shareState.unopened,
            season = seasonState,
            onSeasonEvent = season::onEvent,
            viewer = viewer,
            actions = actions,
            options = options,
            contentPadding = padding,
            animate = animate,
            sidebar = sidebar,
        )
    }
}

@Composable
private fun RequestsPage(nav: CommunityNav) {
    val holder = rememberHolder<FriendRequestsViewModel>()
    val state by holder.state.collectAsState()
    val actions = remember(nav) { nav.home(nav.back) }
    val options = rememberCommunityOptions()
    MintPushed { padding, animate ->
        FriendRequestsScreen(state, holder::onEvent, nav.back, actions, options, contentPadding = padding, animate = animate)
    }
}

@Composable
private fun PrivacyPage(nav: CommunityNav) {
    val holder = rememberHolder<FriendPrivacyViewModel>()
    val state by holder.state.collectAsState()
    MintPushed { padding, animate ->
        FriendPrivacyScreen(state, holder::onEvent, nav.back, contentPadding = padding, animate = animate)
    }
}

@Composable
private fun SharesPage(nav: CommunityNav) {
    val holder = rememberHolder<ShareInboxViewModel>()
    val state by holder.state.collectAsState()
    OnReturn(isFront(CommunityRoute.Shares)) {
        if (state.phase != SocialPhase.Loading) holder.onEvent(ShareInboxEvent.Refresh)
    }
    val shareNav =
        remember(nav) {
            ShareNav(
                openSeries = { series, resume ->
                    if (resume) ShareResume.request(series)
                    nav.push(Route.Series(series.sourceId, series.mangaId))
                },
                searchFor = nav.searchFor,
            )
        }
    MintPushed { padding, animate ->
        ShareInboxScreen(
            state,
            holder::onEvent,
            nav.back,
            card = { share, box, close -> ShareCardHost(share, box, shareNav, close, padding, animate) },
            contentPadding = padding,
            animate = animate,
        )
    }
}

@Composable
private fun ShareCardHost(
    share: TitleShare,
    box: ShareBox,
    nav: ShareNav,
    onClose: () -> Unit,
    padding: androidx.compose.foundation.layout.PaddingValues,
    animate: Boolean,
) {
    val holder = rememberScopedHolder<ShareCardViewModel>("share-card-${share.id}-$box") { parametersOf(share, box) }
    val state by holder.state.collectAsState()
    ShareCardScreen(state, holder::onEvent, nav, onClose, contentPadding = padding, animate = animate)
}

@Composable
private fun ReaderPage(
    target: ReaderProfileTarget,
    nav: CommunityNav,
) {
    val holder =
        rememberHolder<UserProfileActionsViewModel>(key = "reader-${target.username}") { parametersOf(target.username, target.friend) }
    val state by holder.state.collectAsState()
    val options = rememberCommunityOptions()
    MintPushed { padding, animate ->
        ReaderProfileScreen(target, state, holder::onEvent, nav.back, options, contentPadding = padding, animate = animate)
    }
}

@Composable
private fun DiscoverPage(nav: CommunityNav) {
    val holder = rememberHolder<DiscoverViewModel>()
    val state by holder.state.collectAsState()
    MintPushed { padding, animate ->
        GuildDiscoverScreen(state, holder::onEvent, nav.guild, Locale.getDefault().language, contentPadding = padding, animate = animate)
    }
}

@Composable
private fun GuildPage(
    slug: String?,
    nav: CommunityNav,
) {
    val holder =
        rememberHolder<GuildPageViewModel>(key = "guild-${slug.orEmpty()}") { if (slug == null) parametersOf() else parametersOf(slug) }
    val state by holder.state.collectAsState()
    MintPushed { padding, animate ->
        GuildPageScreen(
            state,
            holder::onEvent,
            nav.guild,
            apply = { guild, onDismiss, onSent -> ApplyHost(guild, animate, onDismiss, onSent) },
            contentPadding = padding,
            animate = animate,
        )
    }
}

/** The apply sheet of one guild over its own holder, fresh per open so a reopened sheet does not keep the old answer. */
@Composable
private fun ApplyHost(
    slug: String,
    animate: Boolean,
    onDismiss: () -> Unit,
    onSent: () -> Unit,
) {
    val holder = rememberScopedHolder<ApplySheetViewModel>("apply-$slug") { parametersOf(slug) }
    val state by holder.state.collectAsState()
    GuildApplySheet(state, holder::onEvent, onDismiss, onSent, animate)
}

@Composable
private fun MembersPage(
    slug: String,
    nav: CommunityNav,
) {
    val holder = rememberHolder<MembersViewModel>(key = "members-$slug") { parametersOf(slug) }
    val state by holder.state.collectAsState()
    MintPushed { padding, animate -> GuildMembersScreen(state, holder::onEvent, nav.guild, contentPadding = padding, animate = animate) }
}

@Composable
private fun QueuePage(
    slug: String,
    nav: CommunityNav,
) {
    val holder = rememberHolder<RequestsQueueViewModel>(key = "queue-$slug") { parametersOf(slug) }
    val state by holder.state.collectAsState()
    MintPushed { padding, animate -> GuildQueueScreen(state, holder::onEvent, nav.guild, contentPadding = padding, animate = animate) }
}

@Composable
private fun SettingsPage(
    slug: String,
    nav: CommunityNav,
) {
    val holder = rememberHolder<GuildSettingsViewModel>(key = "settings-$slug") { parametersOf(slug) }
    val state by holder.state.collectAsState()
    val options = rememberCommunityOptions()
    MintPushed { padding, animate ->
        GuildSettingsScreen(state, holder::onEvent, nav.guild, options, contentPadding = padding, animate = animate)
    }
}

@Composable
private fun LookPage(
    slug: String,
    nav: CommunityNav,
) {
    val holder = rememberHolder<GuildLookEditorViewModel>(key = "look-$slug") { parametersOf(slug) }
    val state by holder.state.collectAsState()
    MintPushed { padding, animate -> GuildLookScreen(slug, state, holder::onEvent, nav.guild, contentPadding = padding, animate = animate) }
}

@Composable
private fun RanksPage(
    slug: String,
    nav: CommunityNav,
) {
    val holder = rememberHolder<RanksEditorViewModel>(key = "ranks-$slug") { parametersOf(slug) }
    val state by holder.state.collectAsState()
    MintPushed { padding, animate -> GuildRanksScreen(state, holder::onEvent, nav.guild, contentPadding = padding, animate = animate) }
}

/**
 * A link to the Friends segment (`boundless://friends`) that arrives while the app runs. The window offers every link text here
 * first; the shell pushes the Community page and the page opens on its Friends segment. Other links are left alone.
 */
internal object FriendsLinks {
    private val inbox = Channel<Unit>(Channel.UNLIMITED)

    /** Set by a link and taken by the Community page once it shows, so a page that is not on screen yet still lands on Friends. */
    var wantFriends: Boolean by mutableStateOf(false)
        private set

    /** Whether [text] is the Friends link. */
    fun isFriendsLink(text: String): Boolean = AppLinkParser.parse(text) == AppLink.OpenFriends

    /** Takes [text] when it is the Friends link and returns true; the caller passes it on otherwise. */
    fun offer(text: String): Boolean {
        if (!isFriendsLink(text)) return false
        wantFriends = true
        inbox.trySend(Unit)
        return true
    }

    /** The Community page took the request. */
    fun taken() {
        wantFriends = false
    }

    /** Runs [open] for every Friends link, as they arrive, for as long as the caller composes. */
    @Composable
    fun Collect(open: () -> Unit) {
        LaunchedEffect(Unit) { for (ignored in inbox) open() }
    }
}

/**
 * Guild links that arrive while the app runs. A link to `boundless://guild/<slug>` is not one the shared router knows, so the
 * window offers every link text here first; the shell opens the guild it names. A link that is not a guild link is left alone.
 */
internal object GuildLinks {
    private val inbox = Channel<String>(Channel.UNLIMITED)

    /** Takes [text] when it names a guild and returns true; the caller passes it on otherwise. */
    fun offer(text: String): Boolean {
        val slug = CommunityLogic.guildSlugOf(text) ?: return false
        inbox.trySend(slug)
        return true
    }

    /** Runs [open] for every guild link, as they arrive, for as long as the caller composes. */
    @Composable
    fun Collect(open: (String) -> Unit) {
        LaunchedEffect(Unit) { for (slug in inbox) open(slug) }
    }
}
