package moe.boundless.data.sources

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceListing

/** Reads the catalog of sources that a repository publishes. */
public interface SourceCatalogRepository {
    /** Every source [repoUrl] lists that this app can open. Failures carry a message safe to show as written. */
    public suspend fun fetchSources(repoUrl: String): Outcome<List<SourceListing>>
}
