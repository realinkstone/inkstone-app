package moe.boundless.data.account.leaderboard

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardPage

/**
 * The public boards of boundless.moe. Signing in is not needed to read one; a signed in reader also gets their own row back.
 * Every number is the server's: nothing here counts, adds or guesses.
 */
public interface LeaderboardRepository {
    /** A page of [category]. [periodKey] is null for the server's default window and ignored by a board with none. */
    public suspend fun page(
        category: LeaderboardCategory,
        periodKey: String?,
        offset: Int,
        limit: Int,
    ): Outcome<LeaderboardPage>
}
