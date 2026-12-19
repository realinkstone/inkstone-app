package moe.boundless.data.sources.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a reader meets when the repository, the site or the source misbehaves, through the same graph as the happy path. */
class SourceLifecycleFailuresTest {
    private val sample = SampleSource.ID
    private val api = SampleSource.API

    private val bareSource = "module.exports.Source = class { };"

    @Test
    fun `a bundle that does not match its digest installs nothing`() =
        integrationTest { env ->
            env.publish(SampleSource.published.copy(served = "module.exports = {};"))

            val error = env.installer.install(REPO_URL, env.listing(sample)).error()

            assertIs<AppError.Parse>(error)
            assertTrue("doesn't match what the repository published" in error.message)
            assertTrue(
                env.sources.installed
                    .first()
                    .isEmpty(),
            )
            assertNull(env.sources.sourceCode(sample))
        }

    @Test
    fun `a restricted source installs, as Inkstone locks nothing`() =
        integrationTest { env ->
            env.publish(SampleSource.published.copy(rating = "adult"))

            assertIs<Outcome.Success<*>>(env.installer.install(REPO_URL, env.listing(sample)))
            assertEquals(1, env.network.requestsTo("$REPO_URL/$sample/index.js").size)
        }

    @Test
    fun `a repository that cannot be reached for the download is a network failure`() =
        integrationTest { env ->
            env.publish(SampleSource.published)
            env.network.route("$REPO_URL/$sample/index.js") { FakeHttpTransport.unreachable() }

            val error = env.installer.install(REPO_URL, env.listing(sample)).error()

            assertEquals(AppError.Network("Could not download \"Sample Source\". Check your connection and try again."), error)
            assertTrue(
                env.sources.installed
                    .first()
                    .isEmpty(),
            )
        }

    @Test
    fun `a download that answers an error status is reported with that status`() =
        integrationTest { env ->
            env.publish(SampleSource.published)
            env.network.serve("$REPO_URL/$sample/index.js", "gone", status = 404)

            val error = env.installer.install(REPO_URL, env.listing(sample)).error()

            assertEquals(AppError.Http(404, "Download of \"Sample Source\" returned HTTP 404."), error)
        }

    @Test
    fun `a manifest that is not JSON is a parse failure of the catalog`() =
        integrationTest { env ->
            env.network.serve("$REPO_URL/versioning.json", "<html>not a manifest</html>")

            val error = env.catalog.fetchSources(REPO_URL).error()

            assertEquals(AppError.Parse("That repo's manifest is not valid JSON."), error)
        }

    @Test
    fun `a site that answers an error makes the source fail with its own words`() =
        integrationTest { env ->
            val client = env.installSample()
            env.network.serve("$api/series", "oops", status = 500)

            val error = client.search(SourceSearchQuery()).error()

            assertEquals(AppError.Source("Sample Source failed: Sample answered HTTP 500"), error)
            assertTrue(
                env.log.messages(LogLevel.Error).any {
                    it.startsWith("Extension \"$sample\".getSearchResults failed: Sample answered HTTP 500")
                },
            )
        }

    @Test
    fun `a site that cannot be reached makes the source fail and names the host`() =
        integrationTest { env ->
            val client = env.installSample()
            env.network.route("$api/series") { FakeHttpTransport.unreachable("offline") }

            val error = client.search(SourceSearchQuery()).error()

            assertEquals(AppError.Source("Sample Source failed: Could not reach api.sample.example: offline"), error)
        }

    @Test
    fun `a source that is not installed is not found`() =
        integrationTest { env ->
            assertEquals(AppError.NotFound("ghost is not installed."), env.runtime.clientFor("ghost").error())
        }

    @Test
    fun `a source without the required methods fails to load and a fixed version loads on the next try`() =
        integrationTest { env ->
            env.install(PublishedSource(id = "broken", code = bareSource, name = "Broken"))

            val error = env.runtime.clientFor("broken").error()

            assertEquals(AppError.Source("Broken does not export a Source class with the required methods."), error)
            assertFalse(env.runtime.isLoaded("broken"))

            env.install(PublishedSource(id = "broken", code = DartSources.probe, name = "Broken", version = "1.0.1"))

            assertEquals("broken", env.client("broken").sourceId)
        }
}
