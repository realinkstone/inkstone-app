package moe.boundless.data.sources

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceListing
import moe.boundless.core.network.HttpFetcher
import moe.boundless.data.sources.manifest.RepoManifestParser

private const val HTTP_OK = 200

internal class DefaultSourceCatalogRepository(
    private val fetcher: HttpFetcher,
) : SourceCatalogRepository {
    override suspend fun fetchSources(repoUrl: String): Outcome<List<SourceListing>> {
        val base = normalizeRepoUrl(repoUrl)
        if (base.isEmpty()) return failure(AppError.InvalidInput("Enter a repo URL first."))
        if (!isValidRepoUrl(base)) return failure(AppError.InvalidInput("That doesn't look like a valid URL."))

        val response =
            when (val result = fetcher.getText("$base/versioning.json", SourceLimits.MAX_MANIFEST_BYTES)) {
                is Outcome.Success -> {
                    result.value
                }

                is Outcome.Failure -> {
                    return failure(AppError.Network("Could not reach that repo. Check the URL and your connection."))
                }
            }
        if (response.status != HTTP_OK) {
            return failure(AppError.Http(response.status, "Repo manifest returned HTTP ${response.status}."))
        }
        return RepoManifestParser.parse(response.body)
    }

    private fun failure(error: AppError): Outcome<List<SourceListing>> = Outcome.Failure(error)
}
