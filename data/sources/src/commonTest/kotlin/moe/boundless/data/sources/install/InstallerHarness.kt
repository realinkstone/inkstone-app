package moe.boundless.data.sources.install

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.sourceListing
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceStore
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.sources.state.SourceStateStore
import okio.ByteString.Companion.toByteString

internal const val REPO = "https://example.com/repo"

/** The code a fake repository serves for [id]. */
internal fun codeOf(
    id: String,
    version: String = "1.0.0",
): String = "module.exports = { id: '$id', version: '$version' };"

/** Lowercase hex SHA-256 of [text] as UTF-8 bytes, the digest a repository publishes. */
internal fun digestOf(text: String): String =
    text
        .encodeToByteArray()
        .toByteString()
        .sha256()
        .hex()

/** A catalog that serves what a test sets per repository, records what was asked, and can hold a fetch until released. */
internal class FakeCatalog : SourceCatalogRepository {
    val listings = mutableMapOf<String, Outcome<List<SourceListing>>>()
    val requested = mutableListOf<String>()
    val holds = mutableMapOf<String, CompletableDeferred<Unit>>()
    val finished = mutableListOf<String>()

    override suspend fun fetchSources(repoUrl: String): Outcome<List<SourceListing>> {
        requested += repoUrl
        holds[repoUrl]?.await()
        finished += repoUrl
        return listings[repoUrl] ?: Outcome.Failure(AppError.Network("Could not reach that repo."))
    }
}

/**
 * An installer over fakes. The transport serves [codes] by the id in the request path, so every listing downloads the
 * code a test registered for it; an id with no code answers 404.
 */
internal class InstallerHarness(
    val store: InstalledSourceStore = FakeInstalledSourceStore(),
    val settings: SourceSettingsRepository = FakeSourceSettingsRepository(),
    val state: SourceStateStore = FakeSourceStateStore(),
    val runtime: SourceRuntime = FakeSourceRuntime(),
) {
    val codes = mutableMapOf<String, ByteArray>()
    val transport =
        FakeHttpTransport { request ->
            val id = request.url.substringBefore("/index.js").substringAfterLast("/")
            codes[id]?.let { FakeHttpTransport.bytes(it) } ?: FakeHttpTransport.ok("missing", status = 404)
        }
    val catalog = FakeCatalog()
    val errorLog = InMemoryErrorLog()
    var unlocked = false

    val installer =
        DefaultSourceInstaller(
            store = store,
            settings = settings,
            state = state,
            downloader = SourceDownloader(transport),
            catalog = catalog,
            runtime = runtime,
            gate = RestrictedContentGate { unlocked },
            errorLog = errorLog,
        )

    /** Serves [code] for [id], and returns a listing of it carrying the matching digest unless [withDigest] is false. */
    fun publish(
        id: String,
        version: String = "1.0.0",
        hosts: List<String> = emptyList(),
        withDigest: Boolean = true,
        code: String = codeOf(id, version),
        rating: SourceContentRating = SourceContentRating.Safe,
    ): SourceListing {
        codes[id] = code.encodeToByteArray()
        return sourceListing(
            id = id,
            version = version,
            sha256 = if (withDigest) digestOf(code) else null,
            hosts = hosts,
            contentRating = rating,
        )
    }

    /** Lists [listings] as what [repoUrl] publishes. */
    fun list(
        repoUrl: String,
        vararg listings: SourceListing,
    ) {
        catalog.listings[repoUrl] = Outcome.Success(listings.toList())
    }

    suspend fun installed(id: String): InstalledSource? = store.get(id)

    val requests: List<TransportRequest> get() = transport.requests
}

/** A source installed from [repo] by hand, for a test that needs a repository the installer never downloaded from. */
internal fun installedFrom(
    repo: String,
    id: String,
): InstalledSource =
    InstalledSource(
        id = id,
        name = id,
        version = "1.0.0",
        repoUrl = repo,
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
