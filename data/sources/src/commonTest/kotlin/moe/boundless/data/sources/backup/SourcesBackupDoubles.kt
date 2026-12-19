package moe.boundless.data.sources.backup

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.install.UpdateCheckOutcome
import moe.boundless.data.sources.install.UpdateSweepResult
import moe.boundless.data.sources.state.InstalledSourceRepository

// This module cannot see the shared fakes of data/testing (it is below them), so the few the backup tests need are here.

internal fun listing(
    id: String,
    rating: SourceContentRating = SourceContentRating.Safe,
): SourceListing =
    SourceListing(
        id = id,
        name = "Source $id",
        version = "1.0.0",
        medium = SourceMedium.Comics,
        description = null,
        capabilities = emptyList(),
        website = null,
        iconUrl = null,
        contentRating = rating,
        language = null,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = emptyList(),
    )

internal fun installedSource(id: String): InstalledSource =
    InstalledSource(
        id = id,
        name = "Source $id",
        version = "1.0.0",
        repoUrl = "https://example.org/old",
        medium = SourceMedium.Comics,
        description = null,
        website = null,
        iconUrl = null,
        rating = SourceContentRating.Safe,
        language = null,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = emptyList(),
    )

internal class MemoryRepos(
    initial: List<SavedRepo> = emptyList(),
) : SavedRepoRepository {
    private val stored = MutableStateFlow(initial)

    /** Makes a read throw, as a refused query does. */
    var failRead: Boolean = false

    /** Makes a save throw once this many have succeeded. */
    var failSaveAfter: Int? = null

    /** Every repository saved through [save], in order. */
    val saves: MutableList<SavedRepo> = mutableListOf()

    override val repos: Flow<List<SavedRepo>> =
        flow {
            check(!failRead) { "read refused" }
            emitAll(stored)
        }

    override suspend fun save(repo: SavedRepo) {
        check(failSaveAfter?.let { saves.size < it } != false) { "disk full" }
        saves += repo
        stored.value = stored.value.filterNot { it.url == repo.url } + repo
    }

    override suspend fun remove(url: String) {
        stored.value = stored.value.filterNot { it.url == url }
    }

    fun current(): List<SavedRepo> = stored.value
}

internal class MemoryInstalled(
    initial: List<InstalledSource> = emptyList(),
) : InstalledSourceRepository {
    private val rows = MutableStateFlow(initial)

    var failRead: Boolean = false

    override val installed: Flow<List<InstalledSource>> =
        flow {
            check(!failRead) { "read refused" }
            emitAll(rows)
        }

    fun add(source: InstalledSource) {
        rows.value = rows.value.filterNot { it.id == source.id } + source
    }

    fun ids(): List<String> = rows.value.map { it.id }

    override suspend fun get(id: String): InstalledSource? = rows.value.firstOrNull { it.id == id }

    override suspend fun sourceCode(id: String): String? = null

    override suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = Unit

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ) = Unit

    override suspend fun setAlwaysIncognito(
        id: String,
        value: Boolean,
    ) = Unit

    override suspend fun setAllowAllHosts(
        id: String,
        value: Boolean,
    ) = Unit

    override suspend fun setRatingOverride(
        id: String,
        value: SourceContentRating?,
    ) = Unit

    override suspend fun toggleFeedPinned(
        id: String,
        feedId: String,
    ) = Unit

    override suspend fun setOrder(orderedIds: List<String>) = Unit
}

internal class ScriptedCatalog : SourceCatalogRepository {
    /** What each repository answers. An address with no entry cannot be reached. */
    val listings: MutableMap<String, Outcome<List<SourceListing>>> = mutableMapOf()
    val requested: MutableList<String> = mutableListOf()

    fun serve(
        repoUrl: String,
        vararg ids: String,
    ) {
        listings[repoUrl] = Outcome.Success(ids.map { listing(it) })
    }

    override suspend fun fetchSources(repoUrl: String): Outcome<List<SourceListing>> {
        requested += repoUrl
        return listings[repoUrl] ?: Outcome.Failure(AppError.Network("Could not reach that repo."))
    }
}

internal class RecordingInstaller(
    private val installed: MemoryInstalled,
) : SourceInstaller {
    var restrictedUnlocked: Boolean = false

    /** Ids whose install fails with a network error. */
    val failing: MutableSet<String> = mutableSetOf()

    /** Ids whose install throws, as a bug in a store would. */
    val throwing: MutableSet<String> = mutableSetOf()

    /** Runs after an install has been recorded, to cancel or inspect from inside the run. */
    var afterInstall: (SourceListing) -> Unit = {}

    val installs: MutableList<Pair<String, SourceListing>> = mutableListOf()

    override suspend fun install(
        repoUrl: String,
        listing: SourceListing,
    ): Outcome<InstalledSource> {
        installs += repoUrl to listing
        afterInstall(listing)
        check(listing.id !in throwing) { "store broke" }
        if (listing.contentRating == SourceContentRating.Restricted && !restrictedUnlocked) {
            return Outcome.Failure(AppError.Blocked("\"${listing.name}\" is a restricted-content source."))
        }
        if (listing.id in failing) return Outcome.Failure(AppError.Network("Download failed."))
        val source = installedSource(listing.id).copy(repoUrl = repoUrl)
        installed.add(source)
        return Outcome.Success(source)
    }

    override suspend fun remove(sourceId: String): Outcome<Unit> = error("not used by the backup")

    override suspend fun checkForUpdate(source: InstalledSource): Outcome<UpdateCheckOutcome> = error("not used by the backup")

    override suspend fun checkForUpdates(): UpdateSweepResult = error("not used by the backup")

    override suspend fun setSetting(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit> = error("not used by the backup")
}
