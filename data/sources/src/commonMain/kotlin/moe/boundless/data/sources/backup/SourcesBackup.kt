package moe.boundless.data.sources.backup

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.backup.SectionPreview

/**
 * The Extensions and Repos section of a backup: the repositories the reader saved and the ids of the installed sources
 * (backup design 6.3 and 12). A restore is a merge and never a replace or a delete:
 *
 * - A repository is kept by its normalized URL. One whose URL is not a valid address is skipped. A repository already saved is
 *   left as it is, name included.
 * - A source id already installed is skipped. Any other id is looked up in the saved repositories, the file's own first, and
 *   installed through `SourceInstaller`, so the host allowlist, the restricted content gate and the checksum apply. Nothing is
 *   ever installed outside the installer, and no code in the file is run.
 *
 * Nothing here throws. A failure comes back as `AppError.Storage`, one source that cannot be installed is counted and does not
 * stop the others, and cancellation is always rethrown.
 */
public interface SourcesBackup {
    /** The saved repositories and the installed source ids now, as an export writes them. */
    public suspend fun snapshot(): Outcome<SourcesSnapshot>

    /**
     * What [restoreRepos] and [install] would do with the same arguments right now, without writing or fetching. The records
     * of the file are counted once each: [SectionPreview.secondaryToAdd] repositories to save, [SectionPreview.toAdd] sources to
     * install, [SectionPreview.unchanged] already here (or repeated in the file) and [SectionPreview.unreadable] skipped.
     */
    public suspend fun preview(
        repos: List<SavedRepo>,
        ids: List<String>,
    ): Outcome<SectionPreview>

    /**
     * Saves the repositories of the file that are valid and not saved yet, and leaves the others alone. Success carries how many
     * were saved, which a preview of the same state reports as [SectionPreview.secondaryToAdd].
     */
    public suspend fun restoreRepos(repos: List<SavedRepo>): Outcome<Int>

    /**
     * Installs the sources in [ids] that are not installed, one at a time, and counts how each ended. The network is the slow
     * part, so this runs last and is best effort: a source that is missing, refused or broken does not stop the next.
     *
     * Each repository's listing is fetched at most once, when an id first needs it. [fileRepos] are the repositories the file
     * listed: the ones of them that are saved are searched before the others. [onProgress] gets the number of ids tried so far,
     * of the [SectionPreview.toAdd] a preview counted. [isActive] is asked before each install, and a false answer ends the run
     * cleanly with the counts so far.
     */
    public suspend fun install(
        ids: List<String>,
        onProgress: (done: Int) -> Unit = {},
        isActive: () -> Boolean = { true },
        fileRepos: List<SavedRepo> = emptyList(),
    ): InstallCounts
}

/** The sources side of an export. */
public data class SourcesSnapshot(
    /** Every saved repository, oldest first. */
    val repos: List<SavedRepo>,
    /** The ids of the installed sources, in the order the reader keeps them. */
    val installedIds: List<String>,
)
