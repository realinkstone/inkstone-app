package moe.boundless.feature.library.migration

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.MigrationStatus

/** Where the migration page is. */
public enum class MigrationPhase {
    /** The searches are running; a row shows as it is classified. */
    Searching,

    /** Every title was searched. */
    Finished,

    /** The reader stopped the search; the titles not reached stay where they are. */
    Stopped,

    /** The chosen titles are moving. */
    Committing,

    /** The move is over; [MigrationUiState.summary] says what it did. */
    Done,

    /** The target source could not be opened, so nothing was searched; [MigrationUiState.error] says why. */
    Failed,
}

/** One title of the run: the saved title and the best match the target source gave, if any. */
public data class MigrationRow(
    val key: String,
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val status: MigrationStatus,
    val matchTitle: String?,
    val matchCoverUrl: String?,
    val matchCoverHeaders: Map<String, String>?,
    /** 0 to 1. */
    val score: Double,
    val matchChapters: Int?,
    /** The shorter phrase that found the match when the first search missed and Deep Search had to retry. */
    val deepQuery: String?,
    /** Whether the row counts toward Move. A confident match starts included; a guess to review does not. */
    val included: Boolean,
    /** The search itself failed (not just came back empty). */
    val failed: Boolean,
)

/** Everything the migration page shows. */
public data class MigrationUiState(
    val targetName: String,
    val phase: MigrationPhase = MigrationPhase.Searching,
    val rows: List<MigrationRow> = emptyList(),
    val total: Int = 0,
    val options: MigrationOptions = MigrationOptions(),
    /** Titles moved so far, while [phase] is [MigrationPhase.Committing]. */
    val committed: Int = 0,
    val summary: String? = null,
    val error: String? = null,
) {
    /** Rows classified so far. */
    val processed: Int get() = rows.count { it.status != MigrationStatus.Searching }

    val found: List<MigrationRow> get() = rows.filter { it.status == MigrationStatus.Found }
    val review: List<MigrationRow> get() = rows.filter { it.status == MigrationStatus.Review }
    val notFound: List<MigrationRow> get() = rows.filter { it.status == MigrationStatus.NotFound }

    /** Rows Move would move. */
    val includedCount: Int get() = rows.count { it.included && it.matchTitle != null }

    /** Whether leaving now would stop work in progress. */
    val isBusy: Boolean get() = phase == MigrationPhase.Searching || phase == MigrationPhase.Committing
}

/** What the reader can do on the migration page. */
public sealed interface MigrationEvent {
    /** Stops the search after what is in flight finishes. */
    public data object Stop : MigrationEvent

    /** Includes or leaves out one matched row. */
    public data class Toggle(
        val key: String,
    ) : MigrationEvent

    /** Takes one row out of the list entirely. */
    public data class Dismiss(
        val key: String,
    ) : MigrationEvent

    /** Moves every included row. The page has asked the reader to confirm. */
    public data object Move : MigrationEvent
}

/** A source the titles can move to. */
public data class MigrationTarget(
    val id: String,
    val name: String,
    /** Goes by the same name as the source of one of the titles, so a title imported from another app finds it first. */
    val suggested: Boolean,
)

/** What the "Migrate to" sheet shows. */
public data class MigrationSetupUiState(
    val titleCount: Int = 0,
    val targets: List<MigrationTarget> = emptyList(),
    val options: MigrationOptions = MigrationOptions(),
    val isLoaded: Boolean = false,
)

/** What the reader can do on the "Migrate to" sheet. */
public sealed interface MigrationSetupEvent {
    public data class SetDeepSearch(
        val enabled: Boolean,
    ) : MigrationSetupEvent

    public data class SetCarryReadProgress(
        val enabled: Boolean,
    ) : MigrationSetupEvent

    public data class SetCarryHistory(
        val enabled: Boolean,
    ) : MigrationSetupEvent

    public data class SetCarryTrackerLinks(
        val enabled: Boolean,
    ) : MigrationSetupEvent

    public data class SetCarryCustomCover(
        val enabled: Boolean,
    ) : MigrationSetupEvent
}
