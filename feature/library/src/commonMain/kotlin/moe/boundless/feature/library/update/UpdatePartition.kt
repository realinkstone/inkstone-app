package moe.boundless.feature.library.update

import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.UpdateCandidate
import moe.boundless.core.model.library.UpdateSkipReason

/** The titles a check will ask, one lane per source, and the counts of those it will not. */
internal class UpdatePlan(
    /** In the order a source first appears, the one checked longest ago first. */
    val lanes: List<UpdateLane>,
    val total: Int,
    val skippedMissing: Int,
    val skippedDisabled: Int,
    /** Titles the settings leave out of a background check. */
    val skippedByRules: Int,
) {
    /** Every title left out before the first one was asked. */
    val skippedUpFront: Int get() = skippedMissing + skippedDisabled + skippedByRules
}

/** The skip rules of a background check, with what they read: the settings, the shelves' flags and the time. */
internal class BackgroundRules(
    val settings: LibraryUpdateSettings,
    val shelfTracked: Map<String, Boolean>,
    val nowEpochMillis: Long,
)

/**
 * Sorts the library once: a title to ask goes into its source's lane, the rest are counted by why they are left out. A title
 * whose source is not installed is missing, one whose source is switched off or closed by the restricted lock is disabled, and
 * for a background check the skip rules of the settings come last ([rules] is null for the other triggers).
 */
internal class UpdatePartition(
    private val sources: Map<String, InstalledSource>,
    private val content: ContentRules,
    private val rules: BackgroundRules?,
) {
    private enum class Standing { Missing, Disabled, Open }

    private val standings = HashMap<String, Standing>()

    fun plan(candidates: List<UpdateCandidate>): UpdatePlan {
        val queues = LinkedHashMap<String, ArrayList<UpdateCandidate>>()
        var total = 0
        var missing = 0
        var disabled = 0
        var byRules = 0
        for (candidate in candidates) {
            when (standingOf(candidate.series.sourceId)) {
                Standing.Missing -> {
                    missing++
                }

                Standing.Disabled -> {
                    disabled++
                }

                Standing.Open -> {
                    if (rules != null && isSkipped(candidate, rules)) {
                        byRules++
                    } else {
                        queues.getOrPut(candidate.series.sourceId) { ArrayList() } += candidate
                        total++
                    }
                }
            }
        }
        return UpdatePlan(queues.map { (id, titles) -> UpdateLane(id, titles) }, total, missing, disabled, byRules)
    }

    private fun standingOf(sourceId: String): Standing =
        standings.getOrPut(sourceId) {
            val source = sources[sourceId]
            when {
                source == null -> Standing.Missing
                !source.enabled || content.isSourceLocked(source) -> Standing.Disabled
                else -> Standing.Open
            }
        }

    // A saved title the device keeps no chapter list of is asked once whatever the rules say, a shelf the reader switched off apart:
    // the list is what opens the title with no connection, and once it is kept the rules apply as they always did.
    private fun isSkipped(
        candidate: UpdateCandidate,
        rules: BackgroundRules,
    ): Boolean {
        val reason =
            UpdateSkipRules.decideSkipReason(
                sourceInstalled = true,
                status = candidate.status,
                skipCompletedTitles = rules.settings.skipCompletedTitles,
                hasBeenOpened = candidate.hasBeenOpened,
                skipUnreadTitles = rules.settings.skipUnreadTitles,
                smartSkip = rules.settings.smartSkip,
                nextExpectedAtEpochMillis = candidate.nextExpectedAtEpochMillis,
                nowEpochMillis = rules.nowEpochMillis,
                categoryIds = candidate.categoryIds,
                categoryTrackFlags = rules.shelfTracked,
                excludeUncategorized = rules.settings.excludeUncategorized,
            )
        return when {
            reason == UpdateSkipReason.None -> false
            !candidate.hasChapterList && reason != UpdateSkipReason.CategoryExcluded -> false
            else -> true
        }
    }
}
