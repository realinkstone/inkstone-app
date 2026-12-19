package moe.boundless.core.model.community

import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardPeriod

/** Whose rows a board ranks. [Guilds] ranks guilds against each other and is read from its own route. */
public enum class BoardScope(
    public val key: String,
) {
    Global("global"),
    Friends("friends"),
    Guild("guild"),
    Guilds("guilds"),
    ;

    /** Whether the board needs a signed in reader. */
    public val needsAccount: Boolean get() = this == Friends || this == Guild
}

/** One row of a board, a reader or a guild. [username] or [slug] says which. */
public data class BoardEntry(
    val position: Int,
    val name: String,
    val username: String?,
    val slug: String?,
    val avatar: String?,
    val accent: String?,
    val value: Long,
    val valueLabel: String,
    val secondary: String?,
    val medal: Medal?,
)

/**
 * A page of any board. [season] and the two times are set only for the guild board. [category] is null when the board has none.
 */
public data class BoardPage(
    val scope: BoardScope,
    val category: LeaderboardCategory?,
    val periodKey: String?,
    val periods: List<LeaderboardPeriod>,
    val total: Int,
    val entries: List<BoardEntry>,
    val me: BoardEntry?,
    val season: String?,
    val startsAtMillis: Long?,
    val endsAtMillis: Long?,
)

/** How the reader's own guild did in a season. [shareOfPoints] is the server's fraction. */
public data class SeasonMine(
    val rank: Int,
    val medal: Medal?,
    val chapters: Int,
    val activeDays: Int,
    val shareOfPoints: Double,
)

/** The season that just ended: the top guilds and, for a member, their own part in it. */
public data class SeasonResult(
    val season: String,
    val winners: List<GuildCard>,
    val mine: SeasonMine?,
)
