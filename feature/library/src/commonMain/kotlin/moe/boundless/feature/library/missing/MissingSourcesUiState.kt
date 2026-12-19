package moe.boundless.feature.library.missing

import moe.boundless.core.model.library.missing.MatchKind
import moe.boundless.core.model.library.missing.MissingSourceMatch

/** Where the Missing Sources page is. */
public enum class MissingSourcesPhase {
    /** The saved repositories are being searched. */
    Scanning,

    /** The search is over; [MissingSourcesUiState.rows] may be empty, which reads as nothing missing. */
    Ready,

    /** The Library could not be read; [MissingSourcesUiState.error] says why. */
    Failed,
}

/** What happened to a row's install. */
public enum class MissingRowStatus {
    Idle,
    Installing,

    /** The install was refused; [MissingSourceRow.error] says why. */
    Failed,
}

/** A source the Library has titles of and this device lacks, with what the repositories offer for it. */
public data class MissingSourceRow(
    val sourceId: String,
    val label: String,
    val titleCount: Int,
    val match: MissingSourceMatch?,
    val status: MissingRowStatus = MissingRowStatus.Idle,
    val error: String? = null,
    /** A replacement that is installed already: the titles only have to be migrated to it. */
    val replacementInstalled: Boolean = false,
) {
    /** Installing the source makes the titles work again, with nothing to migrate. */
    public val fixesInPlace: Boolean get() = match?.kind == MatchKind.SameSource

    /** The row can be installed now. */
    public val canInstall: Boolean get() = match != null && !replacementInstalled && status != MissingRowStatus.Installing

    /** The titles can be moved to the replacement now. */
    public val canMigrate: Boolean get() = match?.kind == MatchKind.Replacement && replacementInstalled
}

/** A request to open the migration page, which the screen performs and then acknowledges. */
public data class MissingMigrateRequest(
    val id: Long,
    val titleKeys: List<String>,
    val targetId: String,
)

/** Everything the Missing Sources page shows. */
public data class MissingSourcesUiState(
    val phase: MissingSourcesPhase = MissingSourcesPhase.Scanning,
    val rows: List<MissingSourceRow> = emptyList(),
    /** How many repositories the reader has saved. Zero means there is nothing to search yet. */
    val repoCount: Int = 0,
    /** How many of them did not answer. */
    val unreachable: Int = 0,
    val error: String? = null,
    val migrate: MissingMigrateRequest? = null,
) {
    public val titleCount: Int get() = rows.sumOf { it.titleCount }

    /** Rows an Install All would install: the ones that fix the titles in place. */
    public val installableInPlace: Int get() = rows.count { it.fixesInPlace && it.canInstall }

    public val isBusy: Boolean get() = phase == MissingSourcesPhase.Scanning || rows.any { it.status == MissingRowStatus.Installing }
}

/** What the reader can do on the Missing Sources page. */
public sealed interface MissingSourcesEvent {
    /** Searches the saved repositories again. */
    public data object Rescan : MissingSourcesEvent

    /** Installs what the repositories offer for one missing source. */
    public data class Install(
        val sourceId: String,
    ) : MissingSourcesEvent

    /** Installs every source that fixes its titles in place. */
    public data object InstallAll : MissingSourcesEvent

    /** Opens the migration of the titles of one missing source to the replacement that is installed for it. */
    public data class Migrate(
        val sourceId: String,
    ) : MissingSourcesEvent

    /** The screen opened the migration page asked for by [MissingMigrateRequest.id]. */
    public data class MigrateHandled(
        val id: Long,
    ) : MissingSourcesEvent
}
