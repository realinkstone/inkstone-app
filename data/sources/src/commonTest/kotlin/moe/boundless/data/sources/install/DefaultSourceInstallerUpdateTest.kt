package moe.boundless.data.sources.install

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceListing
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Section 15, update half, for one source: the check that reinstalls it when its repository lists something newer. */
class DefaultSourceInstallerUpdateTest {
    private val runtime = FakeSourceRuntime()
    private val harness = InstallerHarness(runtime = runtime)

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
    fun `a source whose repository lists a newer version is updated`() =
        runTest {
            val source = installed("ext")
            fetchedAt(REPO, harness.publish("ext", version = "2.0.0"))

            val result = harness.installer.checkForUpdate(source)

            assertEquals(Outcome.Success(UpdateCheckOutcome.Updated), result)
            assertEquals("2.0.0", harness.installed("ext")!!.version)
            assertEquals(listOf("ext"), runtime.invalidated)
        }

    @Test
    fun `a source that is current is left alone`() =
        runTest {
            val source = installed("ext")
            fetchedAt(REPO, harness.publish("ext"))

            val result = harness.installer.checkForUpdate(source)

            assertEquals(Outcome.Success(UpdateCheckOutcome.UpToDate), result)
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `a source the repository no longer lists is up to date`() =
        runTest {
            val source = installed("ext")
            fetchedAt(REPO, harness.publish("somebody-else"))

            assertEquals(Outcome.Success(UpdateCheckOutcome.UpToDate), harness.installer.checkForUpdate(source))
        }

    @Test
    fun `an unreachable repository is the failure the caller sees`() =
        runTest {
            val source = installed("ext")

            val result = harness.installer.checkForUpdate(source)

            assertIs<AppError.Network>(assertIs<Outcome.Failure>(result).error)
            assertEquals("1.0.0", harness.installed("ext")!!.version)
        }

    @Test
    fun `an update that fails to install is the failure the caller sees`() =
        runTest {
            val source = installed("ext")
            val newer = harness.publish("ext", version = "2.0.0").copy(sha256 = digestOf("not what is served"))
            fetchedAt(REPO, newer)

            val result = harness.installer.checkForUpdate(source)

            assertIs<AppError.Parse>(assertIs<Outcome.Failure>(result).error)
            assertEquals("1.0.0", harness.installed("ext")!!.version)
        }

    @Test
    fun `a stale copy of a source that was already updated is up to date`() =
        runTest {
            val stale = installed("ext")
            fetchedAt(REPO, harness.publish("ext", version = "2.0.0"))
            harness.installer.checkForUpdate(stale)

            val again = harness.installer.checkForUpdate(stale)

            assertEquals(Outcome.Success(UpdateCheckOutcome.UpToDate), again)
        }

    @Test
    fun `a source that was removed meanwhile is not installed again by a check`() =
        runTest {
            val source = installed("ext")
            harness.installer.remove("ext")
            fetchedAt(REPO, harness.publish("ext", version = "2.0.0"))

            val result = harness.installer.checkForUpdate(source)

            assertIs<AppError.NotFound>(assertIs<Outcome.Failure>(result).error)
            assertEquals(null, harness.installed("ext"))
        }
}
