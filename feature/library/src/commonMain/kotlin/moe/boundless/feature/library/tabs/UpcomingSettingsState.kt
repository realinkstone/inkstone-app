package moe.boundless.feature.library.tabs

import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.UpcomingSettings

/** A shelf the settings can leave out of the Upcoming tab. */
public data class UpcomingShelfRow(
    val id: String,
    val name: String,
    val titleCount: Int,
    val skipped: Boolean,
)

/** A source the settings can leave out of the Upcoming tab. */
public data class UpcomingSourceRow(
    val id: String,
    val label: String,
    val titleCount: Int,
    val skipped: Boolean,
)

/** A title the reader told the tab to stop predicting. */
public data class HiddenTitleRow(
    val key: String,
    val title: String,
)

/** Everything the Upcoming settings page shows. */
public data class UpcomingSettingsUiState(
    val isLoaded: Boolean = false,
    val settings: UpcomingSettings = UpcomingSettings(),
    val horizonChoices: List<Int> = UpcomingSettings.HORIZONS,
    val backlogChoices: List<Int> = UpcomingSettings.BACKLOGS,
    val shelves: List<UpcomingShelfRow> = emptyList(),
    val sources: List<UpcomingSourceRow> = emptyList(),
    val hiddenTitles: List<HiddenTitleRow> = emptyList(),
    /** The settings differ from the defaults, so Reset has something to do. */
    val isCustom: Boolean = false,
)

/** What the reader can change on the Upcoming settings page. */
public sealed interface UpcomingSettingsEvent {
    /** How far ahead predictions show, in days. */
    public data class SetHorizon(
        val days: Int,
    ) : UpcomingSettingsEvent

    /** The least sure a prediction may be. */
    public data class SetMinimumConfidence(
        val confidence: ReleaseConfidence,
    ) : UpcomingSettingsEvent

    /** Lists titles past their day as Late. */
    public data class SetShowOverdue(
        val enabled: Boolean,
    ) : UpcomingSettingsEvent

    /** Lists titles far past their rhythm, or on hiatus, in their own section. */
    public data class SetShowStalled(
        val enabled: Boolean,
    ) : UpcomingSettingsEvent

    /** Leaves out titles the reader never opened. */
    public data class SetOnlyStarted(
        val enabled: Boolean,
    ) : UpcomingSettingsEvent

    /** Leaves out titles with more than [chapters] unread, 0 for no limit. */
    public data class SetMaxBacklog(
        val chapters: Int,
    ) : UpcomingSettingsEvent

    /** Keeps only the pinned titles. */
    public data class SetPinnedOnly(
        val enabled: Boolean,
    ) : UpcomingSettingsEvent

    /** Leaves a shelf out, or lists it again. */
    public data class SetShelfSkipped(
        val id: String,
        val skipped: Boolean,
    ) : UpcomingSettingsEvent

    /** Lists titles on no shelf, or leaves them out. */
    public data class SetIncludeUncategorized(
        val enabled: Boolean,
    ) : UpcomingSettingsEvent

    /** Leaves a source out, or lists it again. */
    public data class SetSourceSkipped(
        val id: String,
        val skipped: Boolean,
    ) : UpcomingSettingsEvent

    /** Predicts a hidden title again. */
    public data class ShowTitleAgain(
        val key: String,
    ) : UpcomingSettingsEvent

    /** Predicts every hidden title again. */
    public data object ShowAllTitlesAgain : UpcomingSettingsEvent

    /** Puts every setting back to its default, the hidden titles included. */
    public data object Reset : UpcomingSettingsEvent
}
