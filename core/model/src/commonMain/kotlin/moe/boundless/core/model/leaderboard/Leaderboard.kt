package moe.boundless.core.model.leaderboard

/** The four boards of boundless.moe, in the order the page shows them. [key] is the word the site's API takes. */
public enum class LeaderboardCategory(
    public val key: String,
    /** True when the board has windows (today, last 7 days). Streak counts from today and has none. */
    public val hasPeriods: Boolean,
) {
    Discord("discord", true),
    Chapters("chapters", true),
    Time("time", true),
    Streak("streak", false),
}

/** A window of a board, such as all time or the last 7 days. [key] goes to the API, [label] is the site's own word for it. */
public data class LeaderboardPeriod(
    val key: String,
    val label: String,
)

/**
 * One row of a board. [value] is the number it is ranked by and [valueLabel] the site's own words for it, so the app never
 * formats a total a second way. [username] is null on the boards that stay anonymous.
 */
public data class LeaderboardEntry(
    val position: Int,
    val name: String,
    val username: String?,
    val avatarUrl: String?,
    val accentHex: String?,
    val value: Long,
    val valueLabel: String,
    val secondary: String?,
    val badgeName: String?,
    val badgeColorHex: String?,
)

/** One page of a board as the server sent it. [me] is the signed in reader's own row, null when unranked or signed out. */
public data class LeaderboardPage(
    val category: LeaderboardCategory,
    val periodKey: String,
    val periods: List<LeaderboardPeriod>,
    val total: Int,
    val entries: List<LeaderboardEntry>,
    val me: LeaderboardEntry?,
)
