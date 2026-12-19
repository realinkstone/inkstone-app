package moe.boundless.data.sources.install

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceListing

/** What checking one source for an update found. */
public enum class UpdateCheckOutcome {
    Updated,
    UpToDate,
}

/** The host patterns one update newly allowed for a source, with the name the reader knows it by. */
public data class WidenedHosts(
    /** The source's name, for the line that tells the reader. Two sources may share a name; the map key is the id. */
    val sourceName: String,
    /** The patterns the update added. `any host` when it dropped the allowlist. */
    val hosts: List<String>,
)

/** What one sweep over every installed source found and did. */
public data class UpdateSweepResult(
    /** Installed sources compared against their repository. */
    val checked: Int,
    /** Sources that had a newer version and were reinstalled. */
    val updated: Int,
    /** Sources that could not be checked or reinstalled: an unreachable repository, a failed digest, a locked rating. */
    val failed: Int,
    /** Source id to the host patterns an update newly allowed. Keyed by id because two sources can share a name. */
    val widenedHostsBySource: Map<String, WidenedHosts>,
)

/**
 * Installs, updates and removes sources. Every path that changes a source's code or settings also drops its loaded
 * engine, so the next call runs the new code. Nothing is installed until the reader asks: the app ships with no
 * sources and no repositories.
 */
public interface SourceInstaller {
    /**
     * Downloads `<repoUrl>/<id>/index.js` (with `?v=<sha256>` when the listing has a digest), checks the digest over the
     * raw bytes, and stores it. On an id that is already installed this is the update path and keeps the reader's
     * switches. Refuses a restricted source while the reader has not unlocked them.
     */
    public suspend fun install(
        repoUrl: String,
        listing: SourceListing,
    ): Outcome<InstalledSource>

    /**
     * Removes the source with its code, settings and state, and drops its engine. Secrets go first and the source last,
     * in the order that risks the least: the source's state (a token the source can fetch again), then its settings
     * (what the reader typed), then the row and the code. It stops at the first refusal and fails with `Storage`, so a
     * refused state clear touches nothing else, the source stays installed and the reader's settings are intact. An
     * uninstall never reports success while a password or token is still in the keychain, and a reinstall never finds an
     * old one. Calling again finishes the job. Succeeds for an id that is not installed, after clearing any secrets left
     * under that id.
     */
    public suspend fun remove(sourceId: String): Outcome<Unit>

    /** Updates [source] if its repository lists a different version, or the same version with a different digest. */
    public suspend fun checkForUpdate(source: InstalledSource): Outcome<UpdateCheckOutcome>

    /** Checks every installed source, fetching each repository once, and installs what is newer one at a time. */
    public suspend fun checkForUpdates(): UpdateSweepResult

    /** Stores one setting value and reloads the source so its next call sees it. Fails with `Storage` for a secure value that could not be kept. */
    public suspend fun setSetting(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit>
}
