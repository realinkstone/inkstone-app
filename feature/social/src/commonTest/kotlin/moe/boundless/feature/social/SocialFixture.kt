package moe.boundless.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.model.community.BarCheck
import moe.boundless.core.model.community.Bars
import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.BoardPage
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.FriendCounts
import moe.boundless.core.model.community.FriendPage
import moe.boundless.core.model.community.FriendRow
import moe.boundless.core.model.community.FriendSettings
import moe.boundless.core.model.community.FriendsState
import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.GuildInviteOffer
import moe.boundless.core.model.community.GuildMember
import moe.boundless.core.model.community.GuildPage
import moe.boundless.core.model.community.GuildRequest
import moe.boundless.core.model.community.GuildSettingsDraft
import moe.boundless.core.model.community.InviteExpiry
import moe.boundless.core.model.community.InviteLink
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.NudgesFrom
import moe.boundless.core.model.community.OtherFriends
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.RankDraft
import moe.boundless.core.model.community.RequestState
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.core.model.community.TagStyle
import moe.boundless.core.model.community.TitleReaders
import moe.boundless.core.model.community.ViewerRank
import moe.boundless.core.model.community.ViewerState
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.data.social.CommunityBoardsRepository
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository
import moe.boundless.data.social.GuildsRepository
import moe.boundless.data.social.MemberPage
import moe.boundless.data.social.RequestStatus

/** Runs [block] with a test dispatcher as the main one, which every state holder's scope uses. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runSocialTest(block: suspend TestScope.(TestDispatcher) -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block(dispatcher) }
    } finally {
        Dispatchers.resetMain()
    }
}

/** Makes a holder inside a [ViewModelStore] as the Apple holder does. */
internal inline fun <reified V : ViewModel> make(
    store: ViewModelStore,
    crossinline build: () -> V,
): V = ViewModelProvider.create(store, viewModelFactory { addInitializer(V::class) { build() } })[V::class]

internal fun person(username: String = "ann") = Person(username, username.replaceFirstChar { it.uppercase() }, "#ff6b1a", null, null)

internal fun look(frame: LookFrame = LookFrame.Edge) = Look(LookPattern.Lines, "#101010", "#202020", frame, TagStyle.Plain)

internal fun card(
    slug: String = "night",
    mode: JoinMode = JoinMode.Request,
) = GuildCard(slug, slug.uppercase(), "TAG", look(), mode, true, false, "en", 10, 5, false, null, null)

internal fun viewer(
    member: Boolean = false,
    rank: ViewerRank? = null,
    request: RequestState = RequestState.None,
    cooldown: Long? = null,
    canApply: Boolean = true,
    checks: List<BarCheck> = emptyList(),
    waitlist: Boolean = false,
) = ViewerState(member, rank, request, cooldown, canApply, checks, waitlist)

internal val LEADER = viewer(member = true, rank = ViewerRank("Leader", 0, emptySet()))
internal val OFFICER =
    viewer(member = true, rank = ViewerRank("Officer", 1, setOf(Perm.Kick, Perm.Ban, Perm.ManageRequests, Perm.ManageRanks)))

internal fun guild(
    viewer: ViewerState = viewer(),
    mode: JoinMode = JoinMode.Request,
    question: String? = null,
    founderLevel: Int = 0,
    look: Look = look(),
) = Guild(card(mode = mode).copy(look = look), "About", question, Bars(null, null, null), founderLevel, null, emptyList(), viewer)

internal fun entry(position: Int) =
    BoardEntry(position, "R$position", "r$position", null, null, null, 100L - position, "${100 - position}", null, null)

internal fun friendRow(username: String) = FriendRow(person(username), null, null, null)

private fun <T> CommunityError?.orOk(ok: T): CommunityResult<T> = this?.let { CommunityResult.Failure(it) } ?: CommunityResult.Success(ok)

/** A boards repository over numbers it makes up. [gate] holds an answer back until the test lets it go. */
internal class FakeBoards : CommunityBoardsRepository {
    var total = 30
    var guildSlugs = false
    var fail: CommunityError? = null
    var season: SeasonResult? = null
    var seasonFail: CommunityError? = null
    var gate: CompletableDeferred<Unit>? = null
    val asked = mutableListOf<List<Any?>>()

    override suspend fun readers(
        scope: BoardScope,
        category: LeaderboardCategory,
        periodKey: String?,
        offset: Int,
        limit: Int,
    ): CommunityResult<BoardPage> {
        asked += listOf(scope, category, periodKey, offset)
        gate?.await()
        fail?.let { return CommunityResult.Failure(it) }
        val rows = (offset + 1..minOf(total, offset + limit)).map { if (guildSlugs) entry(it).copy(slug = "g${31 - it}") else entry(it) }
        val isGuilds = scope == BoardScope.Guilds
        return CommunityResult.Success(
            BoardPage(
                scope,
                category,
                periodKey ?: if (isGuilds) "2026-11" else "all",
                emptyList(),
                total,
                rows,
                null,
                if (isGuilds) "2026-11" else null,
                null,
                null,
            ),
        )
    }

    override suspend fun guilds(season: String?): CommunityResult<BoardPage> =
        readers(BoardScope.Guilds, LeaderboardCategory.Chapters, season, 0, 100)

    override suspend fun lastSeason(): CommunityResult<SeasonResult?> = seasonFail.orOk(season)
}

internal class FakeFriends : FriendsRepository {
    var fail: CommunityError? = null
    var stateFail: CommunityError? = null
    var friendsTotal = 30
    var friendsFail: CommunityError? = null
    var incoming = emptyList<moe.boundless.core.model.community.PersonAt>()
    var outgoing = emptyList<moe.boundless.core.model.community.PersonAt>()
    var blocked = emptyList<Person>()
    var settings = FriendSettings("everyone", true, true, true, true, NudgesFrom.Friends)
    var readers = TitleReaders(emptyList(), 0)
    val calls = mutableListOf<String>()

    override suspend fun state() = stateFail.orOk(FriendsState(incoming, outgoing, FriendCounts(0, 2, 0), emptyList()))

    override suspend fun friends(offset: Int): CommunityResult<FriendPage> {
        calls += "friends:$offset"
        val rows = (offset + 1..minOf(friendsTotal, offset + 12)).map { friendRow("f$it") }
        return (friendsFail ?: fail).orOk(FriendPage(rows, friendsTotal, offset + rows.size < friendsTotal))
    }

    override suspend fun friendsOf(
        username: String,
        offset: Int,
    ) = fail.orOk(OtherFriends(emptyList(), 0, false, true))

    private fun <T> act(
        name: String,
        ok: T,
    ): CommunityResult<T> {
        calls += name
        return fail.orOk(ok)
    }

    override suspend fun sendRequest(username: String) = act("send:$username", Unit)

    override suspend fun cancelRequest(username: String) = act("cancel:$username", Unit)

    override suspend fun respond(
        username: String,
        accept: Boolean,
    ) = act("respond:$username:$accept", Unit)

    override suspend fun declineAll() = act("declineAll", Unit)

    override suspend fun removeFriend(username: String) = act("remove:$username", Unit)

    override suspend fun blocks() = fail.orOk(blocked)

    override suspend fun block(username: String) = act("block:$username", Unit)

    override suspend fun unblock(username: String) = act("unblock:$username", Unit)

    override suspend fun settings() = stateFail.orOk(settings)

    override suspend fun saveSettings(settings: FriendSettings): CommunityResult<FriendSettings> {
        calls += "save"
        return fail.orOk(settings)
    }

    override suspend fun nudge(username: String) = act("nudge:$username", Unit)

    override suspend fun reading(titleKey: String) = stateFail.orOk(readers)

    override suspend fun report(
        username: String,
        reason: String,
    ) = act("report:$username:$reason", Unit)
}

internal class FakeGuilds : GuildsRepository {
    var guild: Guild = guild()
    var mineGuild: Guild? = null
    var guildFail: CommunityError? = null
    var fail: CommunityError? = null
    var ranks = emptyList<Rank>()
    var members = emptyList<GuildMember>()
    var requests = emptyList<GuildRequest>()
    var discoverTotal = 45
    val calls = mutableListOf<String>()

    private fun <T> act(
        name: String,
        ok: T,
    ): CommunityResult<T> {
        calls += name
        return fail.orOk(ok)
    }

    override suspend fun discover(
        query: String?,
        mode: JoinMode?,
        roleplayOnly: Boolean,
        language: String?,
        offset: Int,
    ): CommunityResult<GuildPage> {
        calls += "discover:$query:$mode:$roleplayOnly:$language:$offset"
        val rows = (offset + 1..minOf(discoverTotal, offset + 20)).map { card("g$it") }
        return fail.orOk(GuildPage(rows, discoverTotal, offset + rows.size < discoverTotal))
    }

    override suspend fun mine() = guildFail.orOk(mineGuild)

    override suspend fun guild(slug: String): CommunityResult<Guild> {
        calls += "guild:$slug"
        return guildFail.orOk(guild)
    }

    override suspend fun join(slug: String) = act("join:$slug", Unit)

    override suspend fun apply(
        slug: String,
        answer: String?,
    ) = act("apply:$slug:$answer", Unit)

    override suspend fun withdraw(slug: String) = act("withdraw:$slug", Unit)

    override suspend fun leave(slug: String) = act("leave:$slug", Unit)

    override suspend fun invites() = fail.orOk(emptyList<GuildInviteOffer>())

    override suspend fun acceptInvite(token: String) = act("accept:$token", Unit)

    override suspend fun createInvite(
        slug: String,
        expires: InviteExpiry,
        uses: Int,
    ) = act("invite:$slug:${expires.key}:$uses", InviteLink("tok", null))

    override suspend fun revokeInvites(slug: String) = act("revoke:$slug", Unit)

    override suspend fun requests(
        slug: String,
        status: RequestStatus,
    ): CommunityResult<List<GuildRequest>> {
        calls += "requests:${status.key}"
        return fail.orOk(requests)
    }

    override suspend fun approve(
        slug: String,
        requestId: String,
    ) = act("approve:$requestId", Unit)

    override suspend fun decline(
        slug: String,
        requestId: String,
        reason: String?,
    ) = act("decline:$requestId:$reason", Unit)

    override suspend fun banRequester(
        slug: String,
        requestId: String,
    ) = act("banreq:$requestId", Unit)

    override suspend fun members(
        slug: String,
        query: String?,
        offset: Int,
    ): CommunityResult<MemberPage> {
        calls += "members:$query:$offset"
        return fail.orOk(MemberPage(members.filter { query.isNullOrBlank() || query in it.person.username }.drop(offset), false))
    }

    override suspend fun setMemberRank(
        slug: String,
        username: String,
        rankId: String,
    ) = act("rank:$username:$rankId", Unit)

    override suspend fun removeMember(
        slug: String,
        username: String,
    ) = act("kick:$username", Unit)

    override suspend fun banMember(
        slug: String,
        username: String,
    ) = act("ban:$username", Unit)

    override suspend fun ranks(slug: String) = fail.orOk(ranks)

    override suspend fun saveRanks(
        slug: String,
        ranks: List<RankDraft>,
    ): CommunityResult<List<Rank>> {
        calls += "saveRanks:${ranks.size}"
        return fail.orOk(ranks.mapIndexed { i, d -> Rank(d.id ?: "n$i", d.name, d.position, d.color, d.perms, 0) })
    }

    override suspend fun saveSettings(
        slug: String,
        settings: GuildSettingsDraft,
    ) = act("settings:${settings.mode.key}:${settings.listed}", Unit)

    override suspend fun saveLook(
        slug: String,
        look: Look,
    ) = act("look:${look.frame.key}:${look.c0}", Unit)

    override suspend fun setGoal(
        slug: String,
        target: Int,
    ) = act("goal:$target", Unit)

    override suspend fun transfer(
        slug: String,
        username: String,
    ) = act("transfer:$username", Unit)
}
