package moe.boundless.feature.social.home

import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardPeriod
import moe.boundless.data.social.CommunityError

/** The three segments of the Community home. */
public enum class CommunitySegment {
    Boards,
    Friends,
    Guilds,
}

/** How far a board has got. */
public enum class BoardPhase {
    Loading,
    Ready,
    Failed,
}

/**
 * The Community home: a segment and, under Boards, a scope, a category and a window. [windowKey] is a period key for the reader
 * boards and a season (`YYYY-MM`) for the guild board; null means the server's default. Every row and number is the server's.
 */
public data class CommunityHomeUiState(
    val segment: CommunitySegment = CommunitySegment.Boards,
    val scope: BoardScope = BoardScope.Global,
    val category: LeaderboardCategory = LeaderboardCategory.Discord,
    val windowKey: String? = null,
    val periods: List<LeaderboardPeriod> = emptyList(),
    val phase: BoardPhase = BoardPhase.Loading,
    val entries: List<BoardEntry> = emptyList(),
    val total: Int = 0,
    val me: BoardEntry? = null,
    val season: String? = null,
    val startsAtMillis: Long? = null,
    val endsAtMillis: Long? = null,
    val loadingMore: Boolean = false,
    val error: CommunityError? = null,
    /** Listed guilds that have no points this season yet, so the guild board shows a new guild before it ranks. */
    val unranked: List<GuildCard> = emptyList(),
) {
    /** The categories this scope can be ranked by. The friends board has no Discord board and the guild boards are one board. */
    public val categories: List<LeaderboardCategory>
        get() =
            when (scope) {
                BoardScope.Global -> LeaderboardCategory.entries
                BoardScope.Friends -> listOf(LeaderboardCategory.Chapters, LeaderboardCategory.Time, LeaderboardCategory.Streak)
                BoardScope.Guild, BoardScope.Guilds -> emptyList()
            }

    /** Whether the board holds rows that are not loaded yet. */
    public val canLoadMore: Boolean get() = entries.size < total

    /** True when the scope needs an account the reader has not signed in to. */
    public val needsSignIn: Boolean get() = error is CommunityError.Unauthorized
}

/** What the Community home tells the state holder. */
public sealed interface CommunityHomeEvent {
    public data class SelectSegment(
        val segment: CommunitySegment,
    ) : CommunityHomeEvent

    public data class SelectScope(
        val scope: BoardScope,
    ) : CommunityHomeEvent

    public data class SelectCategory(
        val category: LeaderboardCategory,
    ) : CommunityHomeEvent

    /** A period key, or a season for the guild board. */
    public data class SelectWindow(
        val key: String,
    ) : CommunityHomeEvent

    public data object Refresh : CommunityHomeEvent

    public data object LoadMore : CommunityHomeEvent
}
