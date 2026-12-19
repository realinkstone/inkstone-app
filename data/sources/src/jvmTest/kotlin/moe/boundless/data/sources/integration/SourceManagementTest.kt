package moe.boundless.data.sources.integration

import moe.boundless.core.common.AppError
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.install.UpdateSweepResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * What a reader does to an installed source after it works: configure it, update it, remove it. The secrets a source
 * touches live in the secret store, so each step is checked there as well as in the calls it changes.
 */
class SourceManagementTest {
    private val sample = SampleSource.ID
    private val api = SampleSource.API

    @Test
    fun `the last chapter a source served is kept in the secret store and not in the database`() =
        integrationTest { env ->
            val client = env.installSample()

            client.chapterPages("berserk", "c1").ok()

            assertEquals("""{"lastChapter":"c1"}""", env.secrets.get(SecretKeys.state(sample)).ok())
        }

    @Test
    fun `the lane a screen reads is the one the rate limit of the source configured`() =
        integrationTest { env ->
            val client = env.installSample()
            val statuses = env.koin.get<RateLaneStatuses>()

            client.search(SourceSearchQuery()).ok()

            eventually { statuses.statusOf(sample).isPaced }
            assertEquals(20.milliseconds, statuses.statusOf(sample).declaredInterval)
            assertEquals(0, statuses.statusOf(sample).strikes)
            assertFalse(statuses.statusOf("other").isPaced)
        }

    @Test
    fun `a token the reader typed is sent as a header and kept only in the secret store`() =
        integrationTest { env ->
            env.installSample()

            env.installer.setSetting(sample, "token", "s3cret").ok()
            env.client(sample).search(SourceSearchQuery()).ok()

            assertEquals(
                "Bearer s3cret",
                env.network
                    .requestsTo("$api/series")
                    .single()
                    .header("Authorization"),
            )
            assertEquals("s3cret", env.secrets.get(SecretKeys.setting(sample, "token")).ok())
            val row =
                env.koin
                    .get<BoundlessDatabase>()
                    .sourceSettingEntityQueries
                    .selectOne(sample, "token")
                    .executeAsOne()
            assertEquals("", row.value_)
        }

    @Test
    fun `changing a setting loads a new engine and closes the old one`() =
        integrationTest { env ->
            val client = env.installSample()
            client.search(SourceSearchQuery()).ok()

            env.installer.setSetting(sample, "token", "t").ok()
            env.client(sample)

            assertEquals(2, env.runtimes.runtimes.size)
            assertTrue(
                env.runtimes.runtimes
                    .first()
                    .isClosed,
            )
            assertFalse(
                env.runtimes.runtimes
                    .last()
                    .isClosed,
            )
            // The client from before the change is not left dead: it goes on over the engine that carries the setting.
            client.search(SourceSearchQuery()).ok()
            assertEquals(2, env.runtimes.runtimes.size)
        }

    @Test
    fun `an update to a new version runs the new code on the next call`() =
        integrationTest { env ->
            val client = env.installSample()
            assertEquals(listOf("Recent", "Popular"), client.feeds.map { it.name })
            env.publish(SampleSource.published.copy(version = "1.1.0", code = SampleSource.updatedCode))

            val sweep = env.installer.checkForUpdates()

            assertEquals(UpdateSweepResult(checked = 1, updated = 1, failed = 0, widenedHostsBySource = emptyMap()), sweep)
            assertFalse(env.runtime.isLoaded(sample))
            assertEquals("1.1.0", env.sources.get(sample)?.version)
            assertEquals(listOf("Latest", "Popular"), env.client(sample).feeds.map { it.name })
            // The client from before the update is not left dead: its next call runs on the engine of the new code.
            client.search(SourceSearchQuery()).ok()
            assertEquals(2, env.runtimes.runtimes.size)
            assertTrue(
                env.runtimes.runtimes
                    .first()
                    .isClosed,
            )
        }

    @Test
    fun `a source that is up to date is left alone by the update sweep`() =
        integrationTest { env ->
            env.installSample()

            val sweep = env.installer.checkForUpdates()

            assertEquals(UpdateSweepResult(checked = 1, updated = 0, failed = 0, widenedHostsBySource = emptyMap()), sweep)
            assertEquals(1, env.network.requestsTo("$REPO_URL/$sample/index.js").size)
        }

    @Test
    fun `removing a source takes its code settings and state and its calls fail`() =
        integrationTest { env ->
            env.installSample()
            env.installer.setSetting(sample, "token", "s3cret").ok()
            env.client(sample).chapterPages("berserk", "c1").ok()
            assertNotNull(env.secrets.get(SecretKeys.state(sample)).ok())

            env.installer.remove(sample).ok()

            assertNull(env.sources.get(sample))
            assertNull(env.sources.sourceCode(sample))
            assertEquals(emptyMap(), env.settings.all(sample))
            assertNull(env.secrets.get(SecretKeys.state(sample)).ok())
            assertNull(env.secrets.get(SecretKeys.setting(sample, "token")).ok())
            assertFalse(env.runtime.isLoaded(sample))
            assertEquals(AppError.NotFound("$sample is not installed."), env.runtime.clientFor(sample).error())
        }
}
