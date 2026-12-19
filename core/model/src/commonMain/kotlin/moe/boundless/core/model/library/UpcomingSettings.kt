package moe.boundless.core.model.library

/**
 * What the Upcoming tab predicts and what it leaves out. Every field changes what the tab shows: the defaults are the quiet ones, so
 * a library of hundreds of titles lists only the few whose next chapter is worth waiting for.
 */
public data class UpcomingSettings(
    /** How far ahead a prediction is shown, in days. */
    val horizonDays: Int = DEFAULT_HORIZON_DAYS,
    /** The least sure a prediction may be to show. High keeps only the clockwork titles, Low keeps every estimate. */
    val minimumConfidence: ReleaseConfidence = ReleaseConfidence.Medium,
    /** List the titles whose predicted day has passed, as Late. */
    val showOverdue: Boolean = true,
    /** List the titles that are far past their own rhythm or on hiatus, in a section of their own. */
    val showStalled: Boolean = false,
    /** Leave out a title the reader never opened. */
    val onlyStarted: Boolean = true,
    /** Leave out a title with more than this many unread chapters, since its next one is not what the reader waits for. 0 keeps all. */
    val maxBacklog: Int = NO_LIMIT,
    /** Only the pinned titles. */
    val pinnedOnly: Boolean = false,
    /** Shelves left out. A title is left out when every shelf it is on is here. */
    val skippedCategoryIds: Set<String> = emptySet(),
    /** Whether a title on no shelf is listed. */
    val includeUncategorized: Boolean = true,
    /** Sources left out, for one whose upload times say nothing about the real release. */
    val skippedSourceIds: Set<String> = emptySet(),
    /** The titles the reader told the tab to stop predicting, by library key, with the title as it was then, so the list can name them. */
    val hiddenTitles: Map<String, String> = emptyMap(),
) {
    /** The values to offer for the horizon and the backlog. A stored value outside the list stays selectable. */
    public fun horizonChoices(): List<Int> = if (horizonDays in HORIZONS) HORIZONS else (HORIZONS + horizonDays).sorted()

    /** The values to offer for the backlog, [NO_LIMIT] first. */
    public fun backlogChoices(): List<Int> = if (maxBacklog in BACKLOGS) BACKLOGS else (BACKLOGS + maxBacklog).sorted()

    /** The defaults and the lists a settings page offers. */
    public companion object {
        /** A month ahead. */
        public const val DEFAULT_HORIZON_DAYS: Int = 30

        /** No backlog limit. */
        public const val NO_LIMIT: Int = 0

        /** A week, two, a month, two and three. */
        public val HORIZONS: List<Int> = listOf(7, 14, 30, 60, 90)

        /** No limit, then 3, 10 and 25 unread chapters. */
        public val BACKLOGS: List<Int> = listOf(NO_LIMIT, 3, 10, 25)
    }
}
