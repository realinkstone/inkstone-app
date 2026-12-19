package moe.boundless.data.testing

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceListing
import moe.boundless.data.sources.SourceCatalogRepository

/** A [SourceCatalogRepository] that serves the listings a test sets per repository address. */
public class FakeSourceCatalogRepository : SourceCatalogRepository {
    /** What each repository address answers. */
    public val listings: MutableMap<String, Outcome<List<SourceListing>>> = mutableMapOf()

    /** The addresses asked for, in order. */
    public val requested: MutableList<String> = mutableListOf()

    /** When set, every fetch waits for it first, so a test can look at the loading state. */
    public var gate: CompletableDeferred<Unit>? = null

    override suspend fun fetchSources(repoUrl: String): Outcome<List<SourceListing>> {
        requested += repoUrl
        gate?.await()
        return listings[repoUrl] ?: Outcome.Failure(AppError.Network("Could not reach that repo. Check the URL and your connection."))
    }
}
