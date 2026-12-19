package moe.boundless.data.sources.install

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What an install or an update may never do: inherit another publisher's secrets, or bring back a source the reader removed. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DefaultSourceInstallerSafetyTest {
    private val state = FakeSourceStateStore()
    private val harness = InstallerHarness(state = state)
    private val other = "https://other.example/repo"

    @Test
    fun `a listing from another repository cannot replace an installed source and inherit its secrets`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))
            state.store("ext", "token", JsonPrimitive("secret"))

            val result = harness.installer.install(other, harness.publish("ext", version = "2.0.0", code = "evil()"))

            val failure = assertIs<Outcome.Failure>(result)
            assertIs<AppError.Blocked>(failure.error)
            assertEquals("Installed from another repository. Remove it first.", failure.error.message)
            assertEquals(REPO, harness.installed("ext")!!.repoUrl)
            assertEquals("1.0.0", harness.installed("ext")!!.version)
            assertEquals(JsonPrimitive("secret"), state.retrieve("ext", "token"))
        }

    @Test
    fun `the same repository written with a trailing slash still updates`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))

            val result = harness.installer.install("$REPO/", harness.publish("ext", version = "2.0.0"))

            assertIs<Outcome.Success<*>>(result)
            assertEquals("2.0.0", harness.installed("ext")!!.version)
        }

    @Test
    fun `after the reader removes it a source can be installed from the other repository`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))
            harness.installer.remove("ext")

            val result = harness.installer.install(other, harness.publish("ext"))

            assertIs<Outcome.Success<*>>(result)
            assertEquals(other, harness.installed("ext")!!.repoUrl)
        }

    @Test
    fun `a source removed while the launch sweep runs is not installed again`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))
            harness.list(REPO, harness.publish("ext", version = "2.0.0"))
            val hold = CompletableDeferred<Unit>()
            harness.catalog.holds[REPO] = hold

            val sweep = async { harness.installer.checkForUpdates() }
            runCurrent()
            harness.installer.remove("ext")
            hold.complete(Unit)
            val result = sweep.await()

            assertNull(harness.installed("ext"))
            assertEquals(0, result.updated)
        }

    @Test
    fun `an update of a source that is not installed any more writes nothing`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))
            val installed = harness.installed("ext")!!
            harness.list(REPO, harness.publish("ext", version = "2.0.0"))
            harness.installer.remove("ext")

            val result = harness.installer.checkForUpdate(installed)

            assertIs<Outcome.Failure>(result)
            assertNull(harness.installed("ext"))
        }

    @Test
    fun `a source bundle is downloaded with the size cap`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))

            assertEquals(SourceLimits.MAX_SOURCE_BUNDLE_BYTES, harness.requests.single().maxBodyBytes)
            assertNotNull(harness.installed("ext"))
        }
}
