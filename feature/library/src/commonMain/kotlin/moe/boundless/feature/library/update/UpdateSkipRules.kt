package moe.boundless.feature.library.update

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.UpdateSkipReason

/**
 * The skip rules of a background check (the Flutter `decideLibraryUpdateSkipReason` and `isExcludedByCategory`). Every input is
 * a plain value, so the rules are tested without a library or a source runtime.
 */
internal object UpdateSkipRules {
    /**
     * Why a title should be left alone this time, or [UpdateSkipReason.None]. The order is the one the settings page lists
     * them in: source missing, shelf excluded, completed title, never opened, smart skip.
     */
    fun decideSkipReason(
        sourceInstalled: Boolean,
        status: MangaStatus,
        skipCompletedTitles: Boolean,
        hasBeenOpened: Boolean,
        skipUnreadTitles: Boolean,
        smartSkip: Boolean,
        nextExpectedAtEpochMillis: Long?,
        nowEpochMillis: Long,
        categoryIds: Collection<String> = emptyList(),
        categoryTrackFlags: Map<String, Boolean> = emptyMap(),
        excludeUncategorized: Boolean = false,
    ): UpdateSkipReason =
        when {
            !sourceInstalled -> {
                UpdateSkipReason.SourceMissing
            }

            isExcludedByCategory(categoryIds, categoryTrackFlags, excludeUncategorized) -> {
                UpdateSkipReason.CategoryExcluded
            }

            skipCompletedTitles && status == MangaStatus.Completed -> {
                UpdateSkipReason.CompletedTitle
            }

            skipUnreadTitles && !hasBeenOpened -> {
                UpdateSkipReason.NeverOpened
            }

            smartSkip && nextExpectedAtEpochMillis != null && nowEpochMillis < nextExpectedAtEpochMillis -> {
                UpdateSkipReason.NotExpectedYet
            }

            else -> {
                UpdateSkipReason.None
            }
        }

    /**
     * Whether the shelves leave a title out of an automatic check. [categoryTrackFlags] maps every live shelf to its
     * `trackUpdates`; an id in [categoryIds] that it lacks is a deleted shelf and counts for nothing. A title on at least one
     * live shelf is left out only when every live shelf is off; one on none only when [excludeUncategorized] is on.
     */
    fun isExcludedByCategory(
        categoryIds: Collection<String>,
        categoryTrackFlags: Map<String, Boolean>,
        excludeUncategorized: Boolean,
    ): Boolean {
        var live = false
        for (id in categoryIds) {
            val tracked = categoryTrackFlags[id] ?: continue
            if (tracked) return false
            live = true
        }
        return if (live) true else excludeUncategorized
    }
}
