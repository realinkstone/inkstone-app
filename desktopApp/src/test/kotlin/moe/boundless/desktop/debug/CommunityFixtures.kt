package moe.boundless.desktop.debug

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.community.BarCheck
import moe.boundless.core.model.community.BarKind
import moe.boundless.core.model.community.Bars
import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.BoardPage
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.FriendCounts
import moe.boundless.core.model.community.FriendPage
import moe.boundless.core.model.community.FriendReading
import moe.boundless.core.model.community.FriendRow
import moe.boundless.core.model.community.FriendSettings
import moe.boundless.core.model.community.FriendsState
import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.GuildInviteOffer
import moe.boundless.core.model.community.GuildLeader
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
import moe.boundless.core.model.community.Medal
import moe.boundless.core.model.community.NudgesFrom
import moe.boundless.core.model.community.OtherFriends
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.PersonAt
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.RankDraft
import moe.boundless.core.model.community.ReadingNow
import moe.boundless.core.model.community.RequestState
import moe.boundless.core.model.community.SeasonMine
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.SharePage
import moe.boundless.core.model.community.ShareSendResult
import moe.boundless.core.model.community.ShareSkip
import moe.boundless.core.model.community.ShareSkipReason
import moe.boundless.core.model.community.TagStyle
import moe.boundless.core.model.community.TitleReaders
import moe.boundless.core.model.community.TitleShare
import moe.boundless.core.model.community.ViewerRank
import moe.boundless.core.model.community.ViewerState
import moe.boundless.core.model.community.WeeklyGoal
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardPeriod
import moe.boundless.data.social.CommunityBoardsRepository
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository
import moe.boundless.data.social.GuildsRepository
import moe.boundless.data.social.MemberPage
import moe.boundless.data.social.RequestStatus
import moe.boundless.data.social.SharesRepository
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The Community repositories in memory, with a handful of guilds in every state the pages draw. Lives in the test sources so it is
 * never in the shipped jar: the app loads it by name only when the system property `boundless.community.fixtures` is set and the
 * test classpath is on (the `runCommunityFixtures` task), and the page tests bind it themselves.
 */
object CommunityFixtures {
    private const val DAY = 86_400_000L

    /** The repositories, to bind after `socialFeatureModule` so they replace the network ones. */
    @JvmStatic
    fun module(): Module =
        module {
            single<FriendsRepository> { FixtureFriends() }
            single<GuildsRepository> { FixtureGuilds() }
            single<CommunityBoardsRepository> { FixtureBoards() }
            single<SharesRepository> { FixtureShares() }
            // The share screens read the content rules and the installed sources.
            single<moe.boundless.data.content.ContentAccess> {
                moe.boundless.data.testing
                    .FakeContentAccess()
            }
            single<moe.boundless.data.sources.state.InstalledSourceRepository> {
                moe.boundless.data.testing
                    .FakeInstalledSourceRepository()
            }
        }

    fun look(
        frame: LookFrame,
        c0: String,
        c1: String,
        pattern: LookPattern = LookPattern.Lines,
        tag: TagStyle = TagStyle.Plain,
    ) = Look(pattern, c0, c1, frame, tag)

    val ember = look(LookFrame.Gold, "#E8732A", "#7A2E0B", LookPattern.Lines, TagStyle.Solid)
    val kaze = look(LookFrame.Silver, "#3D6FE0", "#17AACB", LookPattern.Dots, TagStyle.Outline)
    val mint = look(LookFrame.Bronze, "#12A37E", "#0B4F5E", LookPattern.Waves, TagStyle.Plain)
    val night = look(LookFrame.Aurora, "#4B3AED", "#8A3FE8", LookPattern.Lines, TagStyle.Plain)
    val pines = look(LookFrame.Sheen, "#0B7A5C", "#4DDBAB", LookPattern.Dots, TagStyle.Plain)
    val iron = look(LookFrame.Duo, "#5A5F73", "#2B2E3D", LookPattern.Lines, TagStyle.Plain)
    val sprout = look(LookFrame.Edge, "#E0447B", "#F2B34D", LookPattern.Waves, TagStyle.Plain)
    val lantern = look(LookFrame.Plain, "#F2B34D", "#E8732A", LookPattern.Lines, TagStyle.Plain)

    fun person(
        username: String,
        name: String = username.replaceFirstChar { it.uppercase() },
        frame: Look? = null,
    ) = Person(username, name, null, null, frame)

    val mika = person("mika", "Mika", look(LookFrame.Gold, "#E8732A", "#7A2E0B"))
    val ren = person("ren", "Ren", look(LookFrame.Aurora, "#3D6FE0", "#17AACB"))
    val sora = person("sora", "Sora", look(LookFrame.Sheen, "#12A37E", "#4DDBAB"))
    val aiko = person("aiko", "Aiko", look(LookFrame.Duo, "#E0447B", "#F2B34D"))
    val kenji = person("kenji", "Kenji", look(LookFrame.Edge, "#4B3AED", "#17AACB"))
    val you = person("you", "You")

    fun card(
        slug: String,
        name: String,
        tag: String,
        look: Look,
        mode: JoinMode,
        members: Int = 42,
        active: Int = 30,
        roleplay: Boolean = false,
        full: Boolean = false,
        rank: Int? = null,
        medal: Medal? = null,
        language: String? = "en",
        listed: Boolean = true,
    ) = GuildCard(slug, name, tag, look, mode, listed, roleplay, language, members, active, full, rank, medal)

    val cards: List<GuildCard> =
        listOf(
            card("ember-court", "Ember Court", "EMBR", ember, JoinMode.Request, 48, 41, roleplay = true, rank = 1, medal = Medal.Gold),
            card("kaze-readers", "Kaze Readers", "KAZE", kaze, JoinMode.Open, 120, 77, rank = 2, medal = Medal.Silver),
            card("mint-grove", "Mint Grove", "MINT", mint, JoinMode.Open, 50, 22, full = true, rank = 3, medal = Medal.Bronze),
            card("night-library", "Night Library", "NITE", night, JoinMode.Invite, 33, 20, listed = false),
            card("old-pines", "Old Pines", "PINE", pines, JoinMode.Request, 64, 40, rank = 5),
            card("iron-vow", "Iron Vow", "IRON", iron, JoinMode.Request, 28, 12, roleplay = true, rank = 7),
            card("sprout", "Sprout Club", "SPRT", sprout, JoinMode.Open, 15, 9, language = "es", rank = 9),
            card("lantern", "Lantern Row", "LNTN", lantern, JoinMode.Request, 71, 44, rank = 4),
        )

    fun cardOf(slug: String): GuildCard = cards.firstOrNull { it.slug == slug } ?: cards.first()

    val leaderRank = ViewerRank("Leader", 0, emptySet())
    val officerRank = ViewerRank("Recruiter", 2, setOf(Perm.Invite, Perm.ManageRequests, Perm.Kick))

    fun viewer(
        member: Boolean = false,
        rank: ViewerRank? = null,
        request: RequestState = RequestState.None,
        cooldown: Long? = null,
        canApply: Boolean = true,
        checks: List<BarCheck> = emptyList(),
        waitlist: Boolean = false,
    ) = ViewerState(member, rank, request, cooldown, canApply, checks, waitlist)

    val metBars = listOf(BarCheck(BarKind.AccountDays, 30, 210, true), BarCheck(BarKind.Chapters, 500, 1206, true))
    val missedBars =
        listOf(
            BarCheck(BarKind.AccountDays, 30, 210, true),
            BarCheck(BarKind.Chapters, 2000, 1206, false),
            BarCheck(BarKind.StreakDays, 30, 12, false),
        )

    fun guild(
        slug: String,
        now: Long = System.currentTimeMillis(),
    ): Guild {
        val base = cardOf(slug)
        val leadership = listOf(GuildLeader(mika, "Leader"), GuildLeader(ren, "Vice Leader"), GuildLeader(aiko, "Recruiter"))
        val goal = WeeklyGoal(600, 412)
        val description = "A calm corner for people who read slowly and talk about it. New readers are welcome."
        return when (slug) {
            "mint-grove" -> {
                Guild(base, description, null, Bars(null, null, null), 0, goal, leadership, viewer(true, leaderRank, canApply = false))
            }

            "kaze-readers" -> {
                Guild(
                    base,
                    description,
                    null,
                    Bars(null, 100, null),
                    1,
                    goal,
                    leadership,
                    viewer(checks = listOf(BarCheck(BarKind.Chapters, 100, 1206, true))),
                )
            }

            "night-library" -> {
                Guild(base, description, null, Bars(null, null, null), 0, null, leadership, viewer(canApply = false))
            }

            "old-pines" -> {
                Guild(
                    base,
                    description,
                    "What are you reading right now?",
                    Bars(null, null, null),
                    1,
                    goal,
                    leadership,
                    viewer(
                        cooldown =
                            now + 3 * DAY,
                        canApply = false,
                    ),
                )
            }

            "iron-vow" -> {
                Guild(
                    base,
                    description,
                    null,
                    Bars(null, null, null),
                    0,
                    goal,
                    leadership,
                    viewer(request = RequestState.Banned, canApply = false),
                )
            }

            "sprout" -> {
                Guild(base, description, null, Bars(30, 2000, 30), 0, goal, leadership, viewer(canApply = false, checks = missedBars))
            }

            "lantern" -> {
                Guild(
                    base,
                    description,
                    "Why this guild?",
                    Bars(null, null, null),
                    1,
                    goal,
                    leadership,
                    viewer(request = RequestState.Pending, canApply = false),
                )
            }

            else -> {
                Guild(
                    base,
                    description,
                    "What are you reading right now, and why?",
                    Bars(30, 500, null),
                    2,
                    goal,
                    leadership,
                    viewer(checks = metBars),
                )
            }
        }
    }

    val ranks: List<Rank> =
        listOf(
            Rank("r0", "Leader", 0, "#E8732A", Perm.entries.toSet(), 1),
            Rank("r1", "Vice Leader", 1, "#8A3FE8", setOf(Perm.Invite, Perm.ManageRequests, Perm.Kick, Perm.Ban, Perm.ManageInfo), 2),
            Rank("r2", "Recruiter", 2, "#17AACB", setOf(Perm.Invite, Perm.ManageRequests), 4),
            Rank("r3", "Scribe", 3, null, setOf(Perm.ManageGoals), 3),
            Rank("r4", "Member", 4, null, emptySet(), 38),
        )

    val members: List<GuildMember> =
        listOf(
            GuildMember(mika, "Leader", 0, "active"),
            GuildMember(ren, "Vice Leader", 1, "active"),
            GuildMember(aiko, "Recruiter", 2, "active"),
            GuildMember(sora, "Scribe", 3, "away"),
            GuildMember(kenji, "Member", 4, "active"),
            GuildMember(person("yuna", "Yuna"), "Member", 4, "away"),
            GuildMember(person("hiro", "Hiro"), "Member", 4, "active"),
        )

    fun requests(now: Long = System.currentTimeMillis()): List<GuildRequest> =
        listOf(
            GuildRequest(
                "q1",
                person("tomo", "Tomo"),
                "I read mostly slice of life and I like long threads about it.",
                12,
                840,
                21,
                300,
                now - 2 * 3_600_000L,
            ),
            GuildRequest("q2", person("nina", "Nina"), null, 4, 190, 3, 45, now - 20 * 3_600_000L),
            GuildRequest("q3", person("bo", "Bo"), "Friend of Ren.", 9, 560, 11, 120, now - 3 * DAY),
        )

    fun entry(
        position: Int,
        name: String,
        username: String?,
        value: Long,
        label: String,
        secondary: String? = null,
        slug: String? = null,
        medal: Medal? = null,
    ) = BoardEntry(position, name, username, slug, null, null, value, label, secondary, medal)

    val periods =
        listOf(
            LeaderboardPeriod("today", "Today"),
            LeaderboardPeriod("7d", "7 days"),
            LeaderboardPeriod("30d", "30 days"),
            LeaderboardPeriod("all", "All time"),
        )

    fun readersBoard(
        scope: BoardScope,
        category: LeaderboardCategory,
    ): BoardPage {
        val names =
            when (scope) {
                BoardScope.Friends -> {
                    listOf(mika, ren, sora, aiko, kenji)
                }

                BoardScope.Guild -> {
                    listOf(mika, ren, aiko, sora, kenji, person("yuna", "Yuna"))
                }

                else -> {
                    listOf(
                        mika,
                        ren,
                        sora,
                        aiko,
                        kenji,
                        person("yuna", "Yuna"),
                        person("hiro", "Hiro"),
                        person("tomo", "Tomo"),
                        person("nina", "Nina"),
                        person("bo", "Bo"),
                    )
                }
            }
        val unit =
            if (category == LeaderboardCategory.Time) {
                "h"
            } else if (category == LeaderboardCategory.Streak) {
                " days"
            } else {
                ""
            }
        val rows =
            names.mapIndexed { i, p ->
                val value = 4_120L - i * 310L
                entry(
                    i + 1,
                    p.displayName,
                    p.username,
                    value,
                    "%,d%s".format(value, unit),
                    if (i % 3 ==
                        0
                    ) {
                        "Ember Court"
                    } else if (i % 3 == 1) {
                        "Kaze Readers"
                    } else {
                        null
                    },
                )
            }
        val me = entry(38, "Ann", "ann", 1_206, "%,d%s".format(1_206, unit), "Mint Grove")
        return BoardPage(scope, category, "all", periods, rows.size + 28, rows, me, null, null, null)
    }

    fun guildBoard(now: Long): BoardPage {
        val rows =
            cards.take(8).mapIndexed { i, c ->
                entry(
                    i + 1,
                    c.name,
                    null,
                    9_800L - i * 700L,
                    "%,d".format(9_800L - i * 700L),
                    "${c.members} members",
                    c.slug,
                    medal = c.medal,
                )
            }
        return BoardPage(
            BoardScope.Guilds,
            null,
            "2026-11",
            emptyList(),
            rows.size,
            rows,
            entry(3, "Mint Grove", null, 8_400, "8,400", "50 members", "mint-grove", Medal.Bronze),
            "2026-11",
            now - 20 * DAY,
            now + 6 * DAY,
        )
    }

    val friendRows: List<FriendRow> =
        listOf(
            FriendRow(ren, ReadingNow("Black Clover", "Chapter 312"), 41, System.currentTimeMillis() - 5 * 60_000L),
            FriendRow(sora, ReadingNow("Solo Leveling", "Chapter 88"), 12, System.currentTimeMillis() - 3_600_000L),
            FriendRow(aiko, null, 7, System.currentTimeMillis() - 26 * 3_600_000L),
            FriendRow(kenji, null, null, null),
            FriendRow(mika, ReadingNow("Tower of God", null), 90, System.currentTimeMillis() - 120_000L),
        )

    val settings = FriendSettings("everyone", true, true, false, true, NudgesFrom.Friends)

    val title =
        TitleReaders(
            listOf(
                FriendReading(ren, "Chapter 312"),
                FriendReading(sora, "Chapter 280"),
                FriendReading(aiko, "Chapter 9"),
                FriendReading(kenji, null),
            ),
            7,
        )

    fun season(now: Long = System.currentTimeMillis()): SeasonResult =
        SeasonResult("2026-10", cards.take(3), SeasonMine(3, Medal.Bronze, 3_120, 24, 0.062))
}

private fun <T> ok(value: T): CommunityResult<T> = CommunityResult.Success(value)

/** The boards over the fixtures. */
class FixtureBoards : CommunityBoardsRepository {
    override suspend fun readers(
        scope: BoardScope,
        category: LeaderboardCategory,
        periodKey: String?,
        offset: Int,
        limit: Int,
    ): CommunityResult<BoardPage> = if (scope == BoardScope.Guilds) guilds(null) else ok(CommunityFixtures.readersBoard(scope, category))

    override suspend fun guilds(season: String?): CommunityResult<BoardPage> = ok(CommunityFixtures.guildBoard(System.currentTimeMillis()))

    override suspend fun lastSeason(): CommunityResult<SeasonResult?> = ok(CommunityFixtures.season())
}

/** The friends over the fixtures. Actions answer yes and change nothing. */
class FixtureFriends : FriendsRepository {
    private val blocked = listOf(CommunityFixtures.person("spam", "Spammer"))

    override suspend fun state() =
        ok(
            FriendsState(
                incoming =
                    listOf(
                        PersonAt(CommunityFixtures.person("tomo", "Tomo"), System.currentTimeMillis() - 3_600_000L),
                        PersonAt(
                            CommunityFixtures.person("nina", "Nina"),
                            System.currentTimeMillis() - 2 * 86_400_000L,
                        ),
                    ),
                outgoing = listOf(PersonAt(CommunityFixtures.person("hiro", "Hiro"), System.currentTimeMillis() - 86_400_000L)),
                counts = FriendCounts(41, CommunityFixtures.friendRows.size, 120),
                nudges = listOf(PersonAt(CommunityFixtures.ren, System.currentTimeMillis() - 1_800_000L)),
            ),
        )

    override suspend fun friends(offset: Int) = ok(FriendPage(CommunityFixtures.friendRows, CommunityFixtures.friendRows.size, false))

    override suspend fun friendsOf(
        username: String,
        offset: Int,
    ) = ok(OtherFriends(emptyList(), 0, false, true))

    override suspend fun sendRequest(username: String) = ok(Unit)

    override suspend fun cancelRequest(username: String) = ok(Unit)

    override suspend fun respond(
        username: String,
        accept: Boolean,
    ) = ok(Unit)

    override suspend fun declineAll() = ok(Unit)

    override suspend fun removeFriend(username: String) = ok(Unit)

    override suspend fun blocks() = ok(blocked)

    override suspend fun block(username: String) = ok(Unit)

    override suspend fun unblock(username: String) = ok(Unit)

    override suspend fun settings() = ok(CommunityFixtures.settings)

    override suspend fun saveSettings(settings: FriendSettings) = ok(settings)

    override suspend fun nudge(username: String) = ok(Unit)

    override suspend fun reading(titleKey: String) = ok(CommunityFixtures.title)

    override suspend fun report(
        username: String,
        reason: String,
    ) = ok(Unit)
}

/** The guilds over the fixtures. The reader's own guild is Mint Grove, which they lead. */
class FixtureGuilds : GuildsRepository {
    override suspend fun discover(
        query: String?,
        mode: JoinMode?,
        roleplayOnly: Boolean,
        language: String?,
        offset: Int,
    ): CommunityResult<GuildPage> {
        val rows =
            CommunityFixtures.cards
                .filter { it.listed }
                .filter { query.isNullOrBlank() || it.name.contains(query, ignoreCase = true) }
                .filter { mode == null || it.mode == mode }
                .filter { !roleplayOnly || it.roleplay }
        return ok(GuildPage(rows, rows.size, false))
    }

    override suspend fun mine() = ok<Guild?>(CommunityFixtures.guild("mint-grove"))

    override suspend fun guild(slug: String) = ok(CommunityFixtures.guild(slug))

    override suspend fun join(slug: String) = ok(Unit)

    override suspend fun apply(
        slug: String,
        answer: String?,
    ) = ok(Unit)

    override suspend fun withdraw(slug: String) = ok(Unit)

    override suspend fun leave(slug: String) = ok(Unit)

    override suspend fun invites() = ok(emptyList<GuildInviteOffer>())

    override suspend fun acceptInvite(token: String) = ok(Unit)

    override suspend fun createInvite(
        slug: String,
        expires: InviteExpiry,
        uses: Int,
    ) = ok(InviteLink("tok123", "https://boundless.moe/guild/$slug?invite=tok123"))

    override suspend fun revokeInvites(slug: String) = ok(Unit)

    override suspend fun requests(
        slug: String,
        status: RequestStatus,
    ) = ok(if (status == RequestStatus.Pending) CommunityFixtures.requests() else CommunityFixtures.requests().drop(1))

    override suspend fun approve(
        slug: String,
        requestId: String,
    ) = ok(Unit)

    override suspend fun decline(
        slug: String,
        requestId: String,
        reason: String?,
    ) = ok(Unit)

    override suspend fun banRequester(
        slug: String,
        requestId: String,
    ) = ok(Unit)

    override suspend fun members(
        slug: String,
        query: String?,
        offset: Int,
    ) = ok(
        MemberPage(
            CommunityFixtures.members.filter {
                query.isNullOrBlank() || it.person.username.contains(query, ignoreCase = true)
            },
            false,
        ),
    )

    override suspend fun setMemberRank(
        slug: String,
        username: String,
        rankId: String,
    ) = ok(Unit)

    override suspend fun removeMember(
        slug: String,
        username: String,
    ) = ok(Unit)

    override suspend fun banMember(
        slug: String,
        username: String,
    ) = ok(Unit)

    override suspend fun ranks(slug: String) = ok(CommunityFixtures.ranks)

    override suspend fun saveRanks(
        slug: String,
        ranks: List<RankDraft>,
    ): CommunityResult<List<Rank>> = ok(ranks.mapIndexed { i, d -> Rank(d.id ?: "n$i", d.name, d.position, d.color, d.perms, 0) })

    override suspend fun saveSettings(
        slug: String,
        settings: GuildSettingsDraft,
    ) = ok(Unit)

    override suspend fun saveLook(
        slug: String,
        look: Look,
    ) = ok(Unit)

    override suspend fun setGoal(
        slug: String,
        target: Int,
    ) = ok(Unit)

    override suspend fun transfer(
        slug: String,
        username: String,
    ) = ok(Unit)
}

/** A failing repository for the error states: every read answers [error]. */
class FailingBoards(
    private val error: CommunityError,
) : CommunityBoardsRepository {
    override suspend fun readers(
        scope: BoardScope,
        category: LeaderboardCategory,
        periodKey: String?,
        offset: Int,
        limit: Int,
    ): CommunityResult<BoardPage> = CommunityResult.Failure(error)

    override suspend fun guilds(season: String?): CommunityResult<BoardPage> = CommunityResult.Failure(error)

    override suspend fun lastSeason(): CommunityResult<SeasonResult?> = CommunityResult.Failure(error)
}

/** Title shares in memory: a few cards in each box, and a send that skips one friend. */
class FixtureShares : SharesRepository {
    val sentDrafts = mutableListOf<Pair<ShareLine, List<String>>>()
    val removed = mutableListOf<String>()
    val opened = mutableListOf<String>()

    private val now = System.currentTimeMillis()

    private fun share(
        id: String,
        from: Person,
        to: Person,
        title: String,
        line: ShareLine,
        daysLeft: Int,
        opened: Boolean,
    ) = TitleShare(
        id,
        from,
        to,
        SeriesRef("ext", id),
        "Ext Source",
        title,
        null,
        "A long synopsis for $title.",
        false,
        null,
        120,
        line,
        now,
        now + daysLeft * 86_400_000L - 1_000L,
        if (opened) now else null,
    )

    val inbox =
        listOf(
            share("a", CommunityFixtures.mika, CommunityFixtures.you, "Tower of God", ShareLine.Peak, 6, false),
            share("b", CommunityFixtures.ren, CommunityFixtures.you, "Solo Leveling", ShareLine.Tissues, 1, true),
        )
    val outbox = listOf(share("c", CommunityFixtures.you, CommunityFixtures.sora, "Black Clover", ShareLine.Hype, 3, false))

    override suspend fun send(
        draft: ShareDraft,
        line: ShareLine,
        to: List<String>,
    ): CommunityResult<ShareSendResult> {
        sentDrafts += line to to
        val skipped = to.filter { it == "kenji" }
        return CommunityResult.Success(ShareSendResult(to - skipped.toSet(), skipped.map { ShareSkip(it, ShareSkipReason.NotAccepting) }))
    }

    override suspend fun list(
        box: ShareBox,
        offset: Int,
    ): CommunityResult<SharePage> {
        val items = if (box == ShareBox.In) inbox else outbox
        return CommunityResult.Success(SharePage(items, items.size, false, inbox.count { !it.isOpened }))
    }

    override suspend fun open(id: String): CommunityResult<Unit> {
        opened += id
        return CommunityResult.Success(Unit)
    }

    override suspend fun remove(id: String): CommunityResult<Unit> {
        removed += id
        return CommunityResult.Success(Unit)
    }
}
