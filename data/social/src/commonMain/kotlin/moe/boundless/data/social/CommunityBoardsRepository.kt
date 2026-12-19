package moe.boundless.data.social

import moe.boundless.core.model.community.BoardPage
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.core.model.leaderboard.LeaderboardCategory

/**
 * The boards with a scope: global, friends, my guild, and guild against guild. Every number is the server's. A scope that needs
 * the account fails as [CommunityError.Unauthorized] when signed out; the global board reads without one.
 */
public interface CommunityBoardsRepository {
    /**
     * A page of the reader boards. [scope] must not be [BoardScope.Guilds], which has its own call. [periodKey] is null for the
     * server's default window.
     */
    public suspend fun readers(
        scope: BoardScope,
        category: LeaderboardCategory,
        periodKey: String?,
        offset: Int,
        limit: Int,
    ): CommunityResult<BoardPage>

    /** The guild against guild board of [season] (`YYYY-MM`), or the current season when null. */
    public suspend fun guilds(season: String?): CommunityResult<BoardPage>

    /** The season that last ended, shown once per season. */
    public suspend fun lastSeason(): CommunityResult<SeasonResult?>
}
