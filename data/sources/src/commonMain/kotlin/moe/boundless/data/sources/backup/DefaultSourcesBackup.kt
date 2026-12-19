package moe.boundless.data.sources.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * [SourcesBackup] over the saved repositories, the installed sources, the catalog and the installer. It adds no storage of its
 * own, and a source is only ever installed by `SourceInstaller.install`, which applies the host allowlist, the restricted
 * content gate and the checksum.
 */
internal class DefaultSourcesBackup(
    private val savedRepos: SavedRepoRepository,
    private val installedSources: InstalledSourceRepository,
    private val catalog: SourceCatalogRepository,
    private val installer: SourceInstaller,
    private val errorLog: ErrorLog,
) : SourcesBackup {
    override suspend fun snapshot(): Outcome<SourcesSnapshot> =
        guarded("reading the sources", READ_FAILURE) {
            SourcesSnapshot(
                repos = savedRepos.repos.first(),
                installedIds =
                    installedSources.installed
                        .first()
                        .filterNot { it.builtIn }
                        .map { it.id },
            )
        }

    override suspend fun preview(
        repos: List<SavedRepo>,
        ids: List<String>,
    ): Outcome<SectionPreview> =
        guarded("previewing a sources restore", READ_FAILURE) {
            val repoPlan = SourcesPlan.repos(repos, savedRepos.repos.first())
            val idPlan = SourcesPlan.ids(ids, installedIds())
            SectionPreview(
                toAdd = idPlan.toInstall.size,
                unchanged = repoPlan.present + idPlan.present,
                unreadable = repoPlan.unreadable + idPlan.unreadable,
                secondaryToAdd = repoPlan.toAdd.size,
            )
        }

    // Each save is its own upsert (the repository has no batch write). The saves are idempotent, so a failure partway leaves a
    // valid state and a second restore finishes the job.
    override suspend fun restoreRepos(repos: List<SavedRepo>): Outcome<Int> =
        guarded("saving the repositories", WRITE_FAILURE) {
            val plan = SourcesPlan.repos(repos, savedRepos.repos.first())
            for (repo in plan.toAdd) savedRepos.save(repo)
            plan.toAdd.size
        }

    override suspend fun install(
        ids: List<String>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
        fileRepos: List<SavedRepo>,
    ): InstallCounts {
        val state =
            guarded("reading the sources to install", READ_FAILURE) {
                val plan = SourcesPlan.ids(ids, installedIds())
                plan.toInstall to SourcesPlan.searchOrder(fileRepos, savedRepos.repos.first())
            }
        val (toInstall, order) =
            when (state) {
                is Outcome.Success -> state.value

                // Nothing could be looked up, so the ids that were wanted failed rather than being missing.
                is Outcome.Failure -> return InstallCounts(failed = SourcesPlan.ids(ids, emptySet()).toInstall.size)
            }
        val listings = HashMap<String, Outcome<Map<String, SourceListing>>>()
        var tally = InstallCounts()
        for ((index, id) in toInstall.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (!isActive()) break
            tally = tally.counting(installOne(id, order, listings))
            onProgress(index + 1)
        }
        return tally
    }

    // The first repository that lists the id decides: its install result is final, so a refusal never falls through to a repository
    // that lists the same id under a milder rating.
    private suspend fun installOne(
        id: String,
        order: List<String>,
        listings: MutableMap<String, Outcome<Map<String, SourceListing>>>,
    ): Ended {
        var unreadable = false
        for (url in order) {
            val listing =
                when (val read = listings.getOrPut(url) { listingOf(url) }) {
                    is Outcome.Success -> {
                        read.value[id]
                    }

                    is Outcome.Failure -> {
                        unreadable = true
                        null
                    }
                } ?: continue
            return installFrom(url, listing)
        }
        // A repository that could not be read may have listed it, so only a full read can say it is missing.
        return if (unreadable) Ended.Failed else Ended.NotFound
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun installFrom(
        url: String,
        listing: SourceListing,
    ): Ended =
        try {
            when (val result = installer.install(url, listing)) {
                is Outcome.Success -> {
                    Ended.Installed
                }

                is Outcome.Failure -> {
                    errorLog.record("Could not restore \"${listing.name}\": ${result.error.message}", LogLevel.Warning)
                    if (result.error is AppError.Blocked) Ended.Refused else Ended.Failed
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("Could not restore \"${listing.name}\": ${failure.message.orEmpty()}".trim(), LogLevel.Warning)
            Ended.Failed
        }

    /** The listing of [url] by source id, the first listing winning when an id is repeated. Read once per run. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun listingOf(url: String): Outcome<Map<String, SourceListing>> =
        try {
            when (val fetched = catalog.fetchSources(url)) {
                is Outcome.Success -> {
                    Outcome.Success(
                        buildMap {
                            for (listing in fetched.value) if (listing.id !in this) put(listing.id, listing)
                        },
                    )
                }

                is Outcome.Failure -> {
                    errorLog.record("Could not read $url to restore sources: ${fetched.error.message}", LogLevel.Warning)
                    fetched
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("Could not read $url to restore sources: ${failure.message.orEmpty()}".trim(), LogLevel.Warning)
            Outcome.Failure(AppError.Network("Could not read that repository."))
        }

    private suspend fun installedIds(): Set<String> = installedSources.installed.first().mapTo(HashSet()) { it.id }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> guarded(
        what: String,
        sentence: String,
        block: suspend () -> T,
    ): Outcome<T> =
        try {
            Outcome.Success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("The sources backup could not do this: $what. ${failure.message.orEmpty()}".trim(), LogLevel.Error)
            Outcome.Failure(AppError.Storage(sentence))
        }

    private enum class Ended { Installed, NotFound, Refused, Failed }

    private fun InstallCounts.counting(ended: Ended): InstallCounts =
        when (ended) {
            Ended.Installed -> copy(installed = installed + 1)
            Ended.NotFound -> copy(notFound = notFound + 1)
            Ended.Refused -> copy(refused = refused + 1)
            Ended.Failed -> copy(failed = failed + 1)
        }

    private companion object {
        /** The sentence for a read the stores refused. */
        const val READ_FAILURE: String = "Your sources could not be read for the backup. Try again."

        /** The sentence for a write the stores refused. */
        const val WRITE_FAILURE: String = "Your repositories could not be restored from the backup. Try again."
    }
}
