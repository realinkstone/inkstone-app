package moe.boundless.data.sources.install

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.isFromRepo
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.normalizeRepoUrl
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceStore
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.sources.state.SourceStateStore

/**
 * [SourceInstaller] over the stores. Every path that changes a source's code or settings ends by dropping its loaded
 * engine, and every removal takes the secrets first (state, then settings) and stops at the first refusal, so a source
 * is never left installed without its secrets nor uninstalled with one still in the keychain.
 */
internal class DefaultSourceInstaller(
    private val store: InstalledSourceStore,
    private val settings: SourceSettingsRepository,
    private val state: SourceStateStore,
    private val downloader: SourceDownloader,
    private val catalog: SourceCatalogRepository,
    private val runtime: SourceRuntime,
    private val gate: RestrictedContentGate,
    private val errorLog: ErrorLog,
) : SourceInstaller {
    // Held for the write after a download and for a removal, so a source removed meanwhile is not put back by an update.
    private val writes = Mutex()

    override suspend fun install(
        repoUrl: String,
        listing: SourceListing,
    ): Outcome<InstalledSource> = install(repoUrl, listing, updateOnly = false)

    /** [updateOnly] refuses an id that is not installed (any more): an update never brings back what the reader removed. */
    private suspend fun install(
        repoUrl: String,
        listing: SourceListing,
        updateOnly: Boolean,
    ): Outcome<InstalledSource> {
        // The real gate: the listing filter only hides restricted sources, this refuses to install one.
        if (listing.contentRating == SourceContentRating.Restricted && !gate.isUnlocked()) {
            return Outcome.Failure(AppError.Blocked(restrictedMessage(listing.name)))
        }
        // Another repository's code under an installed id would inherit its logins and settings: it must be removed first.
        blockedInstall(listing, repoUrl, updateOnly)?.let { return it }
        val code =
            when (val downloaded = downloader.download(repoUrl, listing)) {
                is Outcome.Success -> downloaded.value
                is Outcome.Failure -> return downloaded
            }
        val source = listing.toInstalled(normalizeRepoUrl(repoUrl))
        val saved =
            writes.withLock {
                // Asked again after the download: the reader may have removed the source, or replaced it, while it ran.
                blockedInstall(listing, repoUrl, updateOnly)?.let { return it }
                guardedWrite("Could not save \"${listing.name}\".") { store.upsert(source, code) }
            }
        if (saved is Outcome.Failure) return saved
        // The next call must run the new code, not whatever is still evaluated in memory.
        runtime.invalidate(listing.id)
        return Outcome.Success(store.get(listing.id) ?: source)
    }

    private suspend fun blockedInstall(
        listing: SourceListing,
        repoUrl: String,
        updateOnly: Boolean,
    ): Outcome.Failure? {
        val existing = store.get(listing.id)
        return when {
            existing == null && updateOnly -> Outcome.Failure(AppError.NotFound("${listing.name} is not installed."))
            existing != null && !existing.isFromRepo(repoUrl) -> Outcome.Failure(AppError.Blocked(OTHER_REPOSITORY))
            else -> null
        }
    }

    override suspend fun remove(sourceId: String): Outcome<Unit> = writes.withLock { removeLocked(sourceId) }

    private suspend fun removeLocked(sourceId: String): Outcome<Unit> {
        // A token the source can fetch again goes first, what the reader typed after it, and the source itself last.
        val stateCleared = state.clearFor(sourceId)
        if (stateCleared is Outcome.Failure) return stateCleared
        val settingsCleared = settings.clear(sourceId)
        if (settingsCleared is Outcome.Failure) return settingsCleared
        val deleted = guardedWrite("Could not remove the source.") { store.delete(sourceId) }
        if (deleted is Outcome.Failure) return deleted
        runtime.invalidate(sourceId)
        return Outcome.Success(Unit)
    }

    override suspend fun checkForUpdate(source: InstalledSource): Outcome<UpdateCheckOutcome> {
        // Compared with what is stored now, not the caller's copy: a second tap right after an update is up to date.
        val current = store.get(source.id) ?: return Outcome.Failure(AppError.NotFound("${source.name} is not installed."))
        val listings =
            when (val fetched = catalog.fetchSources(current.repoUrl)) {
                is Outcome.Success -> fetched.value
                is Outcome.Failure -> return fetched
            }
        val listing = listings.firstOrNull { it.id == current.id }
        if (listing == null || !hasUpdate(current, listing)) return Outcome.Success(UpdateCheckOutcome.UpToDate)
        return when (val installed = install(current.repoUrl, listing, updateOnly = true)) {
            is Outcome.Success -> Outcome.Success(UpdateCheckOutcome.Updated)
            is Outcome.Failure -> installed
        }
    }

    override suspend fun checkForUpdates(): UpdateSweepResult {
        // Snapshotted up front so an update partway through cannot change what a later source is compared against.
        val toCheck = store.installed.first()
        val listingsByRepo = fetchEachRepoOnce(toCheck.map { it.repoUrl }.distinct())

        var updated = 0
        var failed = 0
        val widened = mutableMapOf<String, WidenedHosts>()
        // The installs stay one at a time: each downloads and verifies real code and drops a live engine.
        for (installed in toCheck) {
            val listings = listingsByRepo[installed.repoUrl]
            if (listings == null) {
                failed++
                continue
            }
            // The reader may have removed it since the snapshot, or an earlier step replaced it: what the store holds now counts.
            val now = store.get(installed.id) ?: continue
            val listing = listings.firstOrNull { it.id == now.id }
            if (listing == null || !hasUpdate(now, listing)) continue
            when (val result = install(now.repoUrl, listing, updateOnly = true)) {
                is Outcome.Success -> {
                    updated++
                    val gained = newlyAllowedHosts(installed.hosts, listing.hosts)
                    if (gained.isNotEmpty()) widened[installed.id] = WidenedHosts(listing.name, gained)
                }

                is Outcome.Failure -> {
                    failed++
                    errorLog.record("Could not update \"${listing.name}\": ${result.error.message}", LogLevel.Warning)
                }
            }
        }
        return UpdateSweepResult(checked = toCheck.size, updated = updated, failed = failed, widenedHostsBySource = widened)
    }

    override suspend fun setSetting(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit> {
        val stored = settings.set(sourceId, key, value)
        if (stored is Outcome.Failure) return stored
        // Settings are a snapshot taken when the engine loads, so a changed one needs a fresh engine.
        runtime.invalidate(sourceId)
        return stored
    }

    /** One fetch per distinct repository, all at once. A repository that fails is absent from the result. */
    private suspend fun fetchEachRepoOnce(repoUrls: List<String>): Map<String, List<SourceListing>> =
        coroutineScope {
            repoUrls
                .map { repoUrl -> async { repoUrl to catalog.fetchSources(repoUrl) } }
                .awaitAll()
                .mapNotNull { (repoUrl, fetched) ->
                    when (fetched) {
                        is Outcome.Success -> {
                            repoUrl to fetched.value
                        }

                        is Outcome.Failure -> {
                            errorLog.record("Could not check $repoUrl for updates: ${fetched.error.message}", LogLevel.Warning)
                            null
                        }
                    }
                }.toMap()
        }

    /** The store's writes return nothing and throw when SQLite refuses, so a refusal becomes the failure the caller sees. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun guardedWrite(
        failureMessage: String,
        block: suspend () -> Unit,
    ): Outcome<Unit> =
        try {
            block()
            Outcome.Success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("$failureMessage ${failure.message.orEmpty()}".trim(), LogLevel.Error)
            Outcome.Failure(AppError.Storage(failureMessage))
        }

    private fun SourceListing.toInstalled(repoUrl: String) =
        InstalledSource(
            id = id,
            name = name,
            version = version,
            repoUrl = repoUrl,
            medium = medium,
            description = description,
            website = website,
            iconUrl = iconUrl,
            rating = contentRating,
            language = language,
            sha256 = sha256,
            hosts = hosts,
            settingsSchema = settingsSchema,
        )

    private companion object {
        const val OTHER_REPOSITORY = "Installed from another repository. Remove it first."
    }

    private fun restrictedMessage(name: String): String =
        "\"$name\" is a restricted-content source. Unlock restricted content in Settings first."
}
