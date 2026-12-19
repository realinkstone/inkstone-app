package moe.boundless.feature.library

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus

/** A shelf and whether automatic checks include its titles (the Flutter `Category.trackUpdates`). */
public data class TrackedCategoryRow(
    val id: String,
    val name: String,
    val tracked: Boolean,
)

/**
 * Everything the Library Updates settings page shows (the Flutter `library_updates_screen.dart`, without its Recent Updates
 * row): the switches, the last check, the live progress of a check, and the shelves a check includes.
 */
public data class LibraryUpdatesUiState(
    val isLoaded: Boolean = false,
    val settings: LibraryUpdateSettings = LibraryUpdateSettings(),
    /** The hours the interval row offers. */
    val intervalChoices: List<Int> = DEFAULT_INTERVAL_CHOICES,
    /** The last check, or null before the first one. */
    val lastCheck: LibraryUpdateStatus? = null,
    val progress: LibraryUpdateProgress = LibraryUpdateProgress.Idle,
    /** Every shelf, in the order of the rail, with whether it is included. */
    val categories: List<TrackedCategoryRow> = emptyList(),
    val message: UserMessage? = null,
) {
    /** Shelves included, counting Uncategorized as one more row unless [LibraryUpdateSettings.excludeUncategorized]. */
    val includedCount: Int
        get() = categories.count { it.tracked } + if (settings.excludeUncategorized) 0 else 1

    /** All the rows the summary counts: every shelf and Uncategorized. */
    val totalCount: Int get() = categories.size + 1

    /** The interval choices of the page. */
    public companion object {
        /** The Flutter choices: 1, 3, 6, 12 and 24 hours. */
        public val DEFAULT_INTERVAL_CHOICES: List<Int> = listOf(1, 3, 6, 12, 24)
    }
}

/** What the reader can do on the Library Updates page. */
public sealed interface LibraryUpdatesEvent {
    /** Turns the periodic check on or off. */
    public data class SetAutoCheck(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Chooses the hours between checks. */
    public data class SetInterval(
        val hours: Int,
    ) : LibraryUpdatesEvent

    /** Turns the new chapter notification on or off. */
    public data class SetNotify(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Chooses one notification per title over one summary. */
    public data class SetPerTitleNotifications(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Hides the titles in a notification. */
    public data class SetHideNotificationContent(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Leaves completed titles out of background checks. */
    public data class SetSkipCompleted(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Leaves titles never opened out of background checks. */
    public data class SetSkipUnread(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Runs background checks on Wi-Fi only. */
    public data class SetWifiOnly(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Runs background checks on an unmetered network only. */
    public data class SetUnmeteredOnly(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Leaves out titles that are not due by their release cadence. */
    public data class SetSmartSkip(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Leaves titles on no shelf out of the checks. */
    public data class SetExcludeUncategorized(
        val enabled: Boolean,
    ) : LibraryUpdatesEvent

    /** Includes or leaves out one shelf. */
    public data class SetCategoryTracked(
        val id: String,
        val tracked: Boolean,
    ) : LibraryUpdatesEvent

    /** Update All: runs a manual check now and reports the result in a message. */
    public data object UpdateNow : LibraryUpdatesEvent

    /** The view showed message [id] once. */
    public data class MessageShown(
        val id: Long,
    ) : LibraryUpdatesEvent
}
