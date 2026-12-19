package moe.boundless.data.sources

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceListing
import moe.boundless.core.network.HttpTextResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DefaultSourceCatalogRepositoryTest {
    private val manifestUrl = "https://example.org/repo/versioning.json"

    private fun repository(response: Outcome<HttpTextResponse>): Pair<DefaultSourceCatalogRepository, FakeHttpFetcher> {
        val fetcher = FakeHttpFetcher(mapOf(manifestUrl to response))
        return DefaultSourceCatalogRepository(fetcher) to fetcher
    }

    private fun errorOf(outcome: Outcome<List<SourceListing>>): AppError = assertIs<Outcome.Failure>(outcome).error

    @Test
    fun `fetches versioning json under the normalized repo url`() =
        runTest {
            val body = """{"sources": [{"id": "a", "name": "A", "version": "1.0.0"}]}"""
            val (repository, fetcher) = repository(Outcome.Success(HttpTextResponse(200, body)))

            val result = repository.fetchSources("  https://example.org/repo/  ")

            assertEquals(listOf(manifestUrl), fetcher.requested)
            assertEquals(listOf("a"), assertIs<Outcome.Success<List<SourceListing>>>(result).value.map { it.id })
        }

    @Test
    fun `an empty url is invalid input and makes no request`() =
        runTest {
            val (repository, fetcher) = repository(Outcome.Success(HttpTextResponse(200, "{}")))

            assertEquals(AppError.InvalidInput("Enter a repo URL first."), errorOf(repository.fetchSources("   ")))
            assertTrue(fetcher.requested.isEmpty())
        }

    @Test
    fun `a url with no scheme is invalid input`() =
        runTest {
            val (repository, _) = repository(Outcome.Success(HttpTextResponse(200, "{}")))

            assertEquals(
                AppError.InvalidInput("That doesn't look like a valid URL."),
                errorOf(repository.fetchSources("example.org/repo")),
            )
        }

    @Test
    fun `no response is a network error with the reader facing message`() =
        runTest {
            val (repository, _) = repository(Outcome.Failure(AppError.Network("socket closed")))

            assertEquals(
                AppError.Network("Could not reach that repo. Check the URL and your connection."),
                errorOf(repository.fetchSources("https://example.org/repo")),
            )
        }

    @Test
    fun `a manifest past the size cap is not read`() =
        runTest {
            val body = "x".repeat((SourceLimits.MAX_MANIFEST_BYTES + 1).toInt())
            val (repository, _) = repository(Outcome.Success(HttpTextResponse(200, body)))

            assertIs<AppError.Network>(errorOf(repository.fetchSources("https://example.org/repo")))
        }

    @Test
    fun `a plain http repository that is not on this machine is invalid input`() =
        runTest {
            val (repository, fetcher) = repository(Outcome.Success(HttpTextResponse(200, "{}")))

            assertIs<AppError.InvalidInput>(errorOf(repository.fetchSources("http://example.org/repo")))
            assertTrue(fetcher.requested.isEmpty())
        }

    @Test
    fun `a non 200 status is an http error`() =
        runTest {
            val (repository, _) = repository(Outcome.Success(HttpTextResponse(503, "busy")))

            assertEquals(
                AppError.Http(503, "Repo manifest returned HTTP 503."),
                errorOf(repository.fetchSources("https://example.org/repo")),
            )
        }

    @Test
    fun `a body that is not json is a parse error`() =
        runTest {
            val (repository, _) = repository(Outcome.Success(HttpTextResponse(200, "<html>")))

            assertIs<AppError.Parse>(errorOf(repository.fetchSources("https://example.org/repo")))
        }
}
