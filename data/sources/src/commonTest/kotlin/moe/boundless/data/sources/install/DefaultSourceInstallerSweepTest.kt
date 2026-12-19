package moe.boundless.data.sources.install

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Section 15, update half, for every source: the sweep that fetches each repository once and installs one at a time. */
class DefaultSourceInstallerSweepTest {
    private val runtime = FakeSourceRuntime()
    private val harness = InstallerHarness(runtime = runtime)
    private val other = "https://other.example/repo"

    private suspend fun installed(
        id: String,
        repo: String = REPO,
        hosts: List<String> = emptyList(),
        version: String = "1.0.0",
    ): InstalledSource {
        val outcome = harness.installer.install(repo, harness.publish(id, version = version, hosts = hosts))
        return assertIs<Outcome.Success<InstalledSource>>(outcome).value.also { runtime.invalidated.clear() }
    }

    private fun fetchedAt(
        repo: String,
        vararg listings: SourceListing,
    ) = harness.list(repo, *listings)

    @Test
    fun `a sweep counts what it checked updated and failed`() =
        runTest {
            installed("current")
            installed("old")
            installed("broken")
            fetchedAt(
                REPO,
                harness.publish("current"),
                harness.publish("old", version = "2.0.0"),
                harness.publish("broken", version = "2.0.0").copy(sha256 = digestOf("tampered")),
            )

            val result = harness.installer.checkForUpdates()

            assertEquals(3, result.checked)
            assertEquals(1, result.updated)
            assertEquals(1, result.failed)
            assertEquals("2.0.0", harness.installed("old")!!.version)
            assertEquals("1.0.0", harness.installed("broken")!!.version)
        }

    @Test
    fun `a failed install does not stop the sources after it`() =
        runTest {
            installed("a")
            installed("broken")
            installed("c")
            fetchedAt(
                REPO,
                harness.publish("a", version = "2.0.0"),
                harness.publish("broken", version = "2.0.0").copy(sha256 = digestOf("tampered")),
                harness.publish("c", version = "2.0.0"),
            )

            val result = harness.installer.checkForUpdates()

            assertEquals(2, result.updated)
            assertEquals(1, result.failed)
            assertEquals("2.0.0", harness.installed("c")!!.version)
            assertTrue(
                harness.errorLog.entries
                    .single { "broken" in it.message }
                    .level == LogLevel.Warning,
            )
        }

    @Test
    fun `each repository is fetched once however many sources it holds`() =
        runTest {
            installed("a")
            installed("b")
            fetchedAt(REPO, harness.publish("a"), harness.publish("b"))

            harness.installer.checkForUpdates()

            assertEquals(listOf(REPO), harness.catalog.requested)
        }

    @Test
    fun `repositories are fetched at the same time`() =
        runTest {
            installed("a")
            harness.store.upsert(installedFrom(other, "c"), codeOf("c"))
            harness.catalog.holds[REPO] = CompletableDeferred()
            harness.catalog.holds[other] = CompletableDeferred()
            fetchedAt(REPO, harness.publish("a"))
            fetchedAt(other, harness.publish("c"))

            val sweep = launch { harness.installer.checkForUpdates() }
            testScheduler.advanceUntilIdle()

            assertEquals(setOf(REPO, other), harness.catalog.requested.toSet())
            assertEquals(emptyList(), harness.catalog.finished)
            harness.catalog.holds.values
                .forEach { it.complete(Unit) }
            sweep.join()
            assertEquals(2, harness.catalog.finished.size)
        }

    @Test
    fun `an unreachable repository fails each of its sources and the others carry on`() =
        runTest {
            installed("a")
            installed("b")
            harness.store.upsert(installedFrom(other, "c"), codeOf("c"))
            fetchedAt(REPO, harness.publish("a", version = "2.0.0"), harness.publish("b"))

            val result = harness.installer.checkForUpdates()

            assertEquals(3, result.checked)
            assertEquals(1, result.updated)
            assertEquals(1, result.failed)
            assertTrue(harness.errorLog.entries.any { other in it.message && it.level == LogLevel.Warning })
        }

    @Test
    fun `a source its repository stopped listing is neither updated nor failed`() =
        runTest {
            installed("gone")
            fetchedAt(REPO)

            val result = harness.installer.checkForUpdates()

            assertEquals(1, result.checked)
            assertEquals(0, result.updated)
            assertEquals(0, result.failed)
        }

    @Test
    fun `a republish under the same version with a new digest is updated`() =
        runTest {
            installed("ext")
            val changed = "module.exports = { changed: true };"
            fetchedAt(REPO, harness.publish("ext", code = changed))

            val result = harness.installer.checkForUpdates()

            assertEquals(1, result.updated)
            assertEquals(changed, harness.store.sourceCode("ext"))
        }

    @Test
    fun `an empty store sweeps nothing and asks no repository`() =
        runTest {
            val result = harness.installer.checkForUpdates()

            assertEquals(UpdateSweepResult(checked = 0, updated = 0, failed = 0, widenedHostsBySource = emptyMap()), result)
            assertEquals(emptyList(), harness.catalog.requested)
        }

    @Test
    fun `an update that widens the hosts is reported under the source id with its name`() =
        runTest {
            installed("ext", hosts = listOf("a.example"))
            fetchedAt(
                REPO,
                harness.publish("ext", version = "2.0.0", hosts = listOf("a.example", "b.example", "*.cdn.example")).copy(name = "Ext"),
            )

            val result = harness.installer.checkForUpdates()

            assertEquals(
                mapOf("ext" to WidenedHosts("Ext", listOf("b.example", "*.cdn.example"))),
                result.widenedHostsBySource,
            )
        }

    @Test
    fun `two sources with one name are reported apart`() =
        runTest {
            installed("first", hosts = listOf("a.example"))
            installed("second", hosts = listOf("a.example"))
            fetchedAt(
                REPO,
                harness.publish("first", version = "2.0.0", hosts = listOf("a.example", "one.example")).copy(name = "Same"),
                harness.publish("second", version = "2.0.0", hosts = listOf("a.example", "two.example")).copy(name = "Same"),
            )

            val result = harness.installer.checkForUpdates()

            assertEquals(
                mapOf(
                    "first" to WidenedHosts("Same", listOf("one.example")),
                    "second" to WidenedHosts("Same", listOf("two.example")),
                ),
                result.widenedHostsBySource,
            )
        }

    @Test
    fun `an update that drops the allowlist is reported as any host`() =
        runTest {
            installed("ext", hosts = listOf("a.example"))
            fetchedAt(REPO, harness.publish("ext", version = "2.0.0", hosts = emptyList()))

            val result = harness.installer.checkForUpdates()

            assertEquals(mapOf("ext" to WidenedHosts("ext", listOf("any host"))), result.widenedHostsBySource)
        }

    @Test
    fun `an update from an open allowlist or to a narrower one reports nothing`() =
        runTest {
            installed("open")
            installed("narrow", hosts = listOf("a.example", "b.example"))
            fetchedAt(
                REPO,
                harness.publish("open", version = "2.0.0", hosts = listOf("a.example")),
                harness.publish("narrow", version = "2.0.0", hosts = listOf("a.example")),
            )

            val result = harness.installer.checkForUpdates()

            assertEquals(2, result.updated)
            assertEquals(emptyMap(), result.widenedHostsBySource)
        }

    @Test
    fun `a restricted source that is locked now counts as failed`() =
        runTest {
            harness.unlocked = true
            val listing = harness.publish("adult", rating = SourceContentRating.Restricted)
            harness.installer.install(REPO, listing)
            harness.unlocked = false
            fetchedAt(REPO, harness.publish("adult", version = "2.0.0", rating = SourceContentRating.Restricted))

            val result = harness.installer.checkForUpdates()

            assertEquals(1, result.failed)
            assertEquals("1.0.0", harness.installed("adult")!!.version)
        }
}
