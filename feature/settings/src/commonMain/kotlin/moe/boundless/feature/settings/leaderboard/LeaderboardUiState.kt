package moe.boundless.feature.settings.leaderboard

import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardEntry
import moe.boundless.core.model.leaderboard.LeaderboardPeriod

/** How far the Leaderboards page has got for the board it shows. */
public enum class LeaderboardPhase {
    Loading,
    Ready,
    Failed,
}

/**
 * Everything the Leaderboards page shows. [entries] are the rows loaded so far in the server's order, [total] how many the board
 * holds, [me] the signed in reader's own row when the server ranks them. [failure] holds the server's words when [phase] is
 * [LeaderboardPhase.Failed], or when only the next page failed.
 */
public data class LeaderboardUiState(
    val category: LeaderboardCategory = LeaderboardCategory.Discord,
    val periodKey: String = "all",
    val periods: List<LeaderboardPeriod> = emptyList(),
    val phase: LeaderboardPhase = LeaderboardPhase.Loading,
    val entries: List<LeaderboardEntry> = emptyList(),
    val total: Int = 0,
    val me: LeaderboardEntry? = null,
    val loadingMore: Boolean = false,
    val failure: String? = null,
) {
    /** Whether the board holds rows that are not loaded yet. */
    val canLoadMore: Boolean get() = entries.size < total
}

/** What the Leaderboards page tells the state holder. */
public sealed interface LeaderboardEvent {
    public data class SelectCategory(
        val category: LeaderboardCategory,
    ) : LeaderboardEvent

    public data class SelectPeriod(
        val key: String,
    ) : LeaderboardEvent

    public data object Refresh : LeaderboardEvent

    public data object LoadMore : LeaderboardEvent
}
