package moe.boundless.ui.app.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.data.social.CommunityError
import moe.boundless.feature.social.friends.FriendRequestsEvent
import moe.boundless.feature.social.friends.FriendRequestsUiState
import moe.boundless.feature.social.friends.FriendsListEvent
import moe.boundless.feature.social.friends.FriendsListUiState
import moe.boundless.feature.social.guilds.SeasonEndedEvent
import moe.boundless.feature.social.guilds.SeasonEndedUiState
import moe.boundless.feature.social.guilds.SeasonPhase
import moe.boundless.feature.social.home.BoardPhase
import moe.boundless.feature.social.home.CommunityHomeEvent
import moe.boundless.feature.social.home.CommunityHomeUiState
import moe.boundless.feature.social.home.CommunitySegment
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cf_add_body
import moe.boundless.ui.app.resources.cf_add_hint
import moe.boundless.ui.app.resources.cf_add_open
import moe.boundless.ui.app.resources.cf_add_title
import moe.boundless.ui.app.resources.cf_board_empty_body
import moe.boundless.ui.app.resources.cf_board_empty_friends
import moe.boundless.ui.app.resources.cf_board_empty_guild
import moe.boundless.ui.app.resources.cf_board_empty_guilds
import moe.boundless.ui.app.resources.cf_board_empty_title
import moe.boundless.ui.app.resources.cf_days_left
import moe.boundless.ui.app.resources.cf_find_reader
import moe.boundless.ui.app.resources.cf_guild_rank_line
import moe.boundless.ui.app.resources.cf_guilds_none_ranked
import moe.boundless.ui.app.resources.cf_members
import moe.boundless.ui.app.resources.cf_menu
import moe.boundless.ui.app.resources.cf_menu_discover
import moe.boundless.ui.app.resources.cf_menu_my_guild
import moe.boundless.ui.app.resources.cf_menu_privacy
import moe.boundless.ui.app.resources.cf_menu_requests
import moe.boundless.ui.app.resources.cf_menu_requests_count
import moe.boundless.ui.app.resources.cf_menu_shares_new
import moe.boundless.ui.app.resources.cf_not_ranked_yet
import moe.boundless.ui.app.resources.cf_scope_friends
import moe.boundless.ui.app.resources.cf_scope_global
import moe.boundless.ui.app.resources.cf_scope_guild
import moe.boundless.ui.app.resources.cf_scope_guilds
import moe.boundless.ui.app.resources.cf_season_label
import moe.boundless.ui.app.resources.cf_seg_boards
import moe.boundless.ui.app.resources.cf_seg_friends
import moe.boundless.ui.app.resources.cf_seg_guilds
import moe.boundless.ui.app.resources.cf_shares_row
import moe.boundless.ui.app.resources.cf_show_more
import moe.boundless.ui.app.resources.cf_sidebar
import moe.boundless.ui.app.resources.cf_sidebar_note
import moe.boundless.ui.app.resources.cf_signed_out_body
import moe.boundless.ui.app.resources.cf_signed_out_title
import moe.boundless.ui.app.resources.cf_title
import moe.boundless.ui.app.resources.cf_you
import moe.boundless.ui.app.resources.cm_lb_cat_chapters
import moe.boundless.ui.app.resources.cm_lb_cat_discord
import moe.boundless.ui.app.resources.cm_lb_cat_streak
import moe.boundless.ui.app.resources.cm_lb_cat_time
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** Where the Community pages lead. A page never touches the back stack itself; the host does. */
public class CommunityHomeActions(
    public val onBack: (() -> Unit)? = null,
    public val openRequests: () -> Unit = {},
    public val openPrivacy: () -> Unit = {},
    public val openDiscover: () -> Unit = {},
    public val openShares: () -> Unit = {},
    /** A guild by slug, or the reader's own when null. */
    public val openGuild: (String?) -> Unit = {},
    public val openReader: (ReaderProfileTarget) -> Unit = {},
)

/** Test tags of the Community home. */
public object CommunityHomeTags {
    public const val SCREEN: String = "community_home"
    public const val SEGMENTS: String = "community_segments"
    public const val MENU: String = "community_menu"
    public const val SIDEBAR: String = "community_sidebar"
    public const val ADD_FRIEND: String = "community_add_friend"
    public const val ADD_OPEN: String = "community_add_open"
    public const val BOARD_ROW: String = "community_board_row"
    public const val ME_ROW: String = "community_me_row"
    public const val GUILD_HEADER: String = "community_guild_header"
    public const val GUILD_DISCOVER: String = "community_guild_discover"
    public const val GUILD_BOARD: String = "community_guild_board"
    public const val UNRANKED: String = "community_unranked"
    public const val SCOPES: String = "community_scope_picker"
    public const val WINDOWS: String = "community_window_menu"
    public const val SEASON_CLOSE: String = "community_season_close"
    public const val SEASON_ENDED: String = "community_season_ended"
}

/**
 * The Community home in Mint: the segments, then the boards, the friends or the guilds under them, with the season ended screen
 * over it once per season. Stateless: every holder's state comes in and its events go out.
 */
@Composable
public fun CommunityHomeScreen(
    state: CommunityHomeUiState,
    onEvent: (CommunityHomeEvent) -> Unit,
    friends: FriendsListUiState,
    onFriendsEvent: (FriendsListEvent) -> Unit,
    requests: FriendRequestsUiState,
    onRequestsEvent: (FriendRequestsEvent) -> Unit,
    unopenedShares: Int,
    season: SeasonEndedUiState,
    onSeasonEvent: (SeasonEndedEvent) -> Unit,
    viewer: ViewerCommunity,
    actions: CommunityHomeActions,
    options: CommunityOptions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    sidebar: CommunitySidebar? = null,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var menu by rememberSaveable { mutableStateOf(false) }
    val friendsNotice = friendsNotice(friends)
    val result = season.result
    Box(modifier.fillMaxSize().testTag(CommunityHomeTags.SCREEN)) {
        CommunityPage(
            title = stringResource(Res.string.cf_title),
            onBack = actions.onBack,
            contentPadding = contentPadding,
            animate = animate,
            notice = if (state.segment == CommunitySegment.Friends) friendsNotice else null,
            noticeIsError = friends.error != null,
            onNoticeShown = {
                onFriendsEvent(FriendsListEvent.DismissNotice)
                onFriendsEvent(FriendsListEvent.DismissError)
            },
            actions = {
                if (state.segment == CommunitySegment.Friends) {
                    MintTextAction(
                        stringResource(Res.string.cf_find_reader),
                        { adding = true },
                        Modifier.testTag(CommunityHomeTags.ADD_FRIEND),
                        tone = MintTone.Accent,
                    )
                }
                MintTextAction(stringResource(Res.string.cf_menu), { menu = true }, Modifier.testTag(CommunityHomeTags.MENU))
            },
        ) {
            val segments = CommunitySegment.entries
            val labels = segments.associateWith { segmentLabel(it) }
            MonoTabs(
                segments,
                state.segment,
                { labels.getValue(it) },
                { segment ->
                    onEvent(CommunityHomeEvent.SelectSegment(segment))
                    CommunityHomeRules.scopeFor(segment, state.scope)?.let { onEvent(CommunityHomeEvent.SelectScope(it)) }
                },
                Modifier.padding(top = 8.dp).testTag(CommunityHomeTags.SEGMENTS),
            )
            if (state.segment == CommunitySegment.Friends) {
                FriendsPane(
                    friends,
                    onFriendsEvent,
                    requests,
                    onRequestsEvent,
                    unopenedShares,
                    actions,
                    options,
                    onAdd = { adding = true },
                )
            } else {
                BoardsBody(state, onEvent, viewer, actions, options)
            }
        }
        if (season.phase == SeasonPhase.Show && result != null) {
            SeasonEndedScreen(
                result = result,
                options = options,
                onDismiss = { onSeasonEvent(SeasonEndedEvent.Dismiss) },
                onOpenGuild = {
                    onSeasonEvent(SeasonEndedEvent.Dismiss)
                    actions.openGuild(it)
                },
                contentPadding = contentPadding,
                animate = animate,
            )
        }
    }
    if (menu) {
        HomeMenuSheet(
            onDismiss = { menu = false },
            actions = actions,
            member = viewer.member,
            requestCount = requests.incoming.size,
            unopenedShares = unopenedShares,
            onFind = { adding = true },
            sidebar = sidebar,
            animate = animate,
        )
    }
    if (adding) {
        AddFriendSheet(
            onDismiss = { adding = false },
            onOpen = { actions.openReader(ReaderProfileTarget(it, it, null, null, false, null)) },
            animate = animate,
        )
    }
}

@Composable
private fun segmentLabel(segment: CommunitySegment): String =
    stringResource(
        when (segment) {
            CommunitySegment.Boards -> Res.string.cf_seg_boards
            CommunitySegment.Friends -> Res.string.cf_seg_friends
            CommunitySegment.Guilds -> Res.string.cf_seg_guilds
        },
    )

// One menu, the same on every segment: where the rest of Community lives.
@Composable
private fun HomeMenuSheet(
    onDismiss: () -> Unit,
    actions: CommunityHomeActions,
    member: Boolean,
    requestCount: Int,
    unopenedShares: Int,
    onFind: () -> Unit,
    sidebar: CommunitySidebar?,
    animate: Boolean,
) {
    fun go(block: () -> Unit): () -> Unit =
        {
            onDismiss()
            block()
        }
    MintSheet(onDismiss, title = stringResource(Res.string.cf_menu), animate = animate) {
        MintActionRow(stringResource(Res.string.cf_find_reader), go(onFind))
        MintActionRow(
            if (requestCount >
                0
            ) {
                stringResource(Res.string.cf_menu_requests_count, requestCount)
            } else {
                stringResource(Res.string.cf_menu_requests)
            },
            go(actions.openRequests),
        )
        MintActionRow(
            if (unopenedShares >
                0
            ) {
                stringResource(Res.string.cf_menu_shares_new, unopenedShares)
            } else {
                stringResource(Res.string.cf_shares_row)
            },
            go(actions.openShares),
        )
        MintActionRow(stringResource(Res.string.cf_menu_privacy), go(actions.openPrivacy))
        if (member) {
            MintActionRow(stringResource(Res.string.cf_menu_my_guild), go { actions.openGuild(null) })
        } else {
            MintActionRow(stringResource(Res.string.cf_menu_discover), go(actions.openDiscover))
        }
        if (sidebar != null) {
            MintToggleRow(
                stringResource(Res.string.cf_sidebar),
                sidebar.shown,
                sidebar.onChange,
                Modifier.testTag(CommunityHomeTags.SIDEBAR),
                note = stringResource(Res.string.cf_sidebar_note),
            )
        }
    }
}

/** A host with a sidebar lets the reader pin Community there: [shown] says whether it is, [onChange] pins or unpins it. */
public class CommunitySidebar(
    public val shown: Boolean,
    public val onChange: (Boolean) -> Unit,
)

/** Asks for a username and opens that reader's page, where the friend request is sent. */
@Composable
internal fun AddFriendSheet(
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    animate: Boolean = true,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val username = CommunityHomeRules.username(text)
    val go = {
        if (username.isNotEmpty()) {
            onDismiss()
            onOpen(username)
        }
    }
    MintSheet(onDismiss, title = stringResource(Res.string.cf_add_title), animate = animate) {
        MintBody(stringResource(Res.string.cf_add_body))
        MintTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.padding(top = 10.dp),
            placeholder = stringResource(Res.string.cf_add_hint),
            keyboardActions =
                androidx.compose.foundation.text
                    .KeyboardActions(onGo = { go() }),
            keyboardOptions =
                androidx.compose.foundation.text
                    .KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Go),
        )
        MintButton(stringResource(Res.string.cf_add_open), {
            go()
        }, Modifier.padding(top = 14.dp, bottom = 14.dp).fillMaxWidth().testTag(CommunityHomeTags.ADD_OPEN))
    }
}

@Composable
private fun BoardsBody(
    state: CommunityHomeUiState,
    onEvent: (CommunityHomeEvent) -> Unit,
    viewer: ViewerCommunity,
    actions: CommunityHomeActions,
    options: CommunityOptions,
) {
    val guildsSegment = state.segment == CommunitySegment.Guilds
    val guildBoard = state.scope == BoardScope.Guilds
    if (state.segment == CommunitySegment.Boards && state.periods.size > 1) {
        val byKey = state.periods.associate { it.key to it.label }
        MonoTabs(
            state.periods.map { it.key },
            state.windowKey ?: state.periods.first().key,
            { byKey[it].orEmpty() },
            { onEvent(CommunityHomeEvent.SelectWindow(it)) },
            Modifier.padding(top = 4.dp).testTag(CommunityHomeTags.WINDOWS),
            scrollable = true,
        )
    }
    if (guildsSegment) {
        Column(Modifier.padding(top = 8.dp)) {
            if (viewer.member) MyGuildHeader(viewer, state, actions) else DiscoverRow(actions)
        }
        if (guildBoard) SeasonLine(state, options)
    } else {
        val scopeLabels = CommunityHomeRules.ReaderScopes.associateWith { scopeLabel(it) }
        MonoTabs(
            CommunityHomeRules.ReaderScopes,
            state.scope,
            { scopeLabels.getValue(it) },
            { onEvent(CommunityHomeEvent.SelectScope(it)) },
            Modifier.padding(top = 4.dp).testTag(CommunityHomeTags.SCOPES),
        )
        if (state.categories.isNotEmpty()) {
            val labels = state.categories.associateWith { categoryLabel(it) }
            MonoTabs(state.categories, state.category, {
                labels.getValue(it)
            }, { onEvent(CommunityHomeEvent.SelectCategory(it)) }, Modifier.padding(top = 4.dp), scrollable = true)
        }
        state.me?.let { me ->
            MintSection(stringResource(Res.string.cf_you))
            Column(Modifier.testTag(CommunityHomeTags.ME_ROW)) { BoardRow(me, onClick = null) }
        }
    }
    when {
        state.phase == BoardPhase.Loading && state.entries.isEmpty() -> {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
        }

        state.phase == BoardPhase.Failed && state.entries.isEmpty() -> {
            if (state.needsSignIn) {
                QuietNote(stringResource(Res.string.cf_signed_out_title), stringResource(Res.string.cf_signed_out_body))
            } else {
                CommunityFailure(state.error, { onEvent(CommunityHomeEvent.Refresh) })
            }
        }

        state.entries.isEmpty() && guildBoard && state.unranked.isNotEmpty() -> {
            MintBody(stringResource(Res.string.cf_guilds_none_ranked), Modifier.padding(top = 12.dp))
            Unranked(state, actions)
        }

        state.entries.isEmpty() -> {
            QuietNote(stringResource(Res.string.cf_board_empty_title), stringResource(boardEmptyBody(state.scope)))
        }

        else -> {
            Column(Modifier.padding(top = 8.dp).then(if (guildBoard) Modifier.testTag(CommunityHomeTags.GUILD_BOARD) else Modifier)) {
                CommunityRows(state.entries) { _, entry ->
                    val mine = !guildBoard && CommunityHomeRules.isMine(state.me, entry)
                    BoardRow(
                        entry,
                        onClick = if (mine) null else ({ openEntry(entry, actions, friend = state.scope == BoardScope.Friends) }),
                    )
                }
            }
            if (state.canLoadMore && state.phase == BoardPhase.Ready) {
                MintTextAction(
                    stringResource(Res.string.cf_show_more),
                    { onEvent(CommunityHomeEvent.LoadMore) },
                    Modifier.padding(top = 8.dp),
                    tone = MintTone.Accent,
                    enabled = !state.loadingMore,
                )
            }
            if (guildBoard) Unranked(state, actions)
        }
    }
    if (guildsSegment && viewer.member) Column(Modifier.padding(top = 8.dp)) { DiscoverRow(actions) }
}

private fun boardEmptyBody(scope: BoardScope) =
    when (scope) {
        BoardScope.Friends -> Res.string.cf_board_empty_friends
        BoardScope.Guild -> Res.string.cf_board_empty_guild
        BoardScope.Guilds -> Res.string.cf_board_empty_guilds
        BoardScope.Global -> Res.string.cf_board_empty_body
    }

@Composable
private fun scopeLabel(scope: BoardScope): String =
    stringResource(
        when (scope) {
            BoardScope.Global -> Res.string.cf_scope_global
            BoardScope.Friends -> Res.string.cf_scope_friends
            BoardScope.Guild -> Res.string.cf_scope_guild
            BoardScope.Guilds -> Res.string.cf_scope_guilds
        },
    )

@Composable
private fun categoryLabel(category: LeaderboardCategory): String =
    stringResource(
        when (category) {
            LeaderboardCategory.Discord -> Res.string.cm_lb_cat_discord
            LeaderboardCategory.Chapters -> Res.string.cm_lb_cat_chapters
            LeaderboardCategory.Time -> Res.string.cm_lb_cat_time
            LeaderboardCategory.Streak -> Res.string.cm_lb_cat_streak
        },
    )

private fun openEntry(
    entry: BoardEntry,
    actions: CommunityHomeActions,
    friend: Boolean,
) {
    val slug = entry.slug
    val username = entry.username
    when {
        slug != null -> actions.openGuild(slug)
        username != null -> actions.openReader(ReaderProfileTarget(username, entry.name, entry.avatar, entry.accent, friend, null))
    }
}

// Place, picture, name over one quiet line, the value at the end. The metal numeral of the top three is the only podium.
@Composable
private fun BoardRow(
    entry: BoardEntry,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val medal = medalOfPlace(entry.position)
    CommunityRow(
        title = entry.name,
        note = entry.secondary,
        onClick = onClick,
        modifier = modifier.testTag(CommunityHomeTags.BOARD_ROW),
        leading = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText(
                    entry.position.toString(),
                    Modifier.width(30.dp),
                    style =
                        MintType
                            .title(
                                fonts,
                            ).copy(color = medal?.let { CommunityPalette.metalLight(it) } ?: MintColors.Dim, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    softWrap = false,
                )
                AvatarMark(entry.name, entry.avatar, entry.accent)
            }
        },
        trailing = {
            BasicText(
                entry.valueLabel,
                style = MintType.title(fonts).copy(color = MintColors.Bone, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

// Your guild, as one row: its mark, name and tag, where it stands this season and how many it holds.
@Composable
private fun MyGuildHeader(
    viewer: ViewerCommunity,
    state: CommunityHomeUiState,
    actions: CommunityHomeActions,
) {
    val card = viewer.guild
    Column(Modifier.testTag(CommunityHomeTags.GUILD_HEADER)) {
        Hairline()
        if (card == null) {
            MintActionRow(stringResource(Res.string.cf_menu_my_guild), { actions.openGuild(null) })
        } else {
            val rank = (if (state.scope == BoardScope.Guilds) state.me?.position else null) ?: card.seasonRank
            val members = pluralStringResource(Res.plurals.cf_members, card.members, card.members)
            CommunityRow(
                title = card.name,
                note = if (rank != null) stringResource(Res.string.cf_guild_rank_line, rank, members) else members,
                onClick = { actions.openGuild(null) },
                leading = { BannerSwatch(card.look, Modifier.size(42.dp)) },
                titleContent = { TaggedTitle(card) },
            )
        }
        Hairline()
    }
}

@Composable
private fun TaggedTitle(card: GuildCard) {
    BasicText(
        taggedName(card.name, card.tag),
        style = MintType.title(LocalMintFonts.current).copy(color = MintColors.Bone),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun DiscoverRow(actions: CommunityHomeActions) {
    Column(Modifier.testTag(CommunityHomeTags.GUILD_DISCOVER)) {
        Hairline()
        MintActionRow(stringResource(Res.string.cf_menu_discover), actions.openDiscover)
        Hairline()
    }
}

// The season as a quiet line: the month in caps, the days left as small meta.
@Composable
private fun SeasonLine(
    state: CommunityHomeUiState,
    options: CommunityOptions,
) {
    val now = remember(state.endsAtMillis) { Clock.System.now().toEpochMilliseconds() }
    val month = options.monthName(state.season)
    val left = daysLeft(state.endsAtMillis, now)
    if (month == null && left == null) return
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        MonoLabel(if (month != null) stringResource(Res.string.cf_season_label, month) else "", Modifier.weight(1f))
        if (left != null) MonoLabel(pluralStringResource(Res.plurals.cf_days_left, left, left))
    }
}

// Listed guilds with no points this season: under the ranked rows, or alone while nobody has scored.
@Composable
private fun Unranked(
    state: CommunityHomeUiState,
    actions: CommunityHomeActions,
) {
    if (state.unranked.isEmpty()) return
    MintSection(stringResource(Res.string.cf_not_ranked_yet))
    Column(Modifier.testTag(CommunityHomeTags.UNRANKED)) {
        CommunityRows(state.unranked) { _, card ->
            val members = pluralStringResource(Res.plurals.cf_members, card.members, card.members)
            CommunityRow(
                title = card.name,
                note = members,
                onClick = { actions.openGuild(card.slug) },
                leading = { BannerSwatch(card.look, Modifier.size(42.dp)) },
                titleContent = { TaggedTitle(card) },
            )
        }
    }
}

/** A line for the sign in a board or list needs. */
@Composable
internal fun SignedOutNote(error: CommunityError?) {
    if (error is CommunityError.Unauthorized) {
        QuietNote(stringResource(Res.string.cf_signed_out_title), stringResource(Res.string.cf_signed_out_body))
    }
}
