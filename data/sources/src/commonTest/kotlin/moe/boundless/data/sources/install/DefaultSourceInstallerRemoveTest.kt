package moe.boundless.data.sources.install

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceStore
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.sources.state.SourceStateStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Section 15, remove half, and the secrets rows of section 16: the secret goes first and the run stops at the first refusal. */
class DefaultSourceInstallerRemoveTest {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
    private val order = mutableListOf<String>()
    private val innerStore = FakeInstalledSourceStore()
    private val innerSettings = FakeSourceSettingsRepository()
    private val innerState = FakeSourceStateStore()
    private val innerRuntime = FakeSourceRuntime()

    private val harness =
        InstallerHarness(
            store =
                object : InstalledSourceStore by innerStore {
                    override suspend fun delete(id: String) {
                        order += "delete"
                        innerStore.delete(id)
                    }
                },
            settings =
                object : SourceSettingsRepository by innerSettings {
                    override suspend fun clear(sourceId: String): Outcome<Unit> {
                        order += "settings"
                        return innerSettings.clear(sourceId)
                    }
                },
            state =
                object : SourceStateStore by innerState {
                    override suspend fun clearFor(sourceId: String): Outcome<Unit> {
                        order += "state"
                        return innerState.clearFor(sourceId)
                    }
                },
            runtime =
                object : SourceRuntime by innerRuntime {
                    override suspend fun invalidate(sourceId: String) {
                        order += "engine"
                        innerRuntime.invalidate(sourceId)
                    }
                },
        )

    private suspend fun installWithSecrets(id: String = "ext"): InstalledSource {
        val installed = assertIs<Outcome.Success<InstalledSource>>(harness.installer.install(REPO, harness.publish(id))).value
        innerSettings.set(id, "password", "hunter2")
        innerState.store(id, "token", JsonPrimitive("abc"))
        order.clear()
        innerRuntime.invalidated.clear()
        return installed
    }

    @Test
    fun `state is cleared before settings then the row and then the engine`() =
        runTest {
            installWithSecrets()

            assertIs<Outcome.Success<Unit>>(harness.installer.remove("ext"))

            assertEquals(listOf("state", "settings", "delete", "engine"), order)
            assertNull(innerStore.get("ext"))
            assertNull(innerStore.sourceCode("ext"))
            assertEquals(listOf("ext"), innerRuntime.invalidated)
        }

    @Test
    fun `a refused state clear fails with storage and touches nothing else`() =
        runTest {
            installWithSecrets()
            innerState.failure = locked

            val result = harness.installer.remove("ext")

            assertEquals(Outcome.Failure(locked), result)
            assertEquals(listOf("state"), order)
            assertEquals("hunter2", innerSettings.get("ext", "password"))
            assertNotNull(innerStore.get("ext"))
            assertEquals(emptyList(), innerRuntime.invalidated)
        }

    @Test
    fun `a refused settings clear fails with storage and the source stays installed and loaded`() =
        runTest {
            installWithSecrets()
            innerSettings.failure = locked

            val result = harness.installer.remove("ext")

            assertEquals(Outcome.Failure(locked), result)
            assertEquals(listOf("state", "settings"), order)
            assertEquals("hunter2", innerSettings.get("ext", "password"))
            assertNull(innerState.retrieve("ext", "token"))
            assertNotNull(innerStore.get("ext"))
            assertNotNull(innerStore.sourceCode("ext"))
            assertEquals(emptyList(), innerRuntime.invalidated)
        }

    @Test
    fun `a second call after the store recovers finishes the job`() =
        runTest {
            installWithSecrets()
            innerSettings.failure = locked
            harness.installer.remove("ext")
            innerSettings.failure = null
            order.clear()

            val result = harness.installer.remove("ext")

            assertIs<Outcome.Success<Unit>>(result)
            assertEquals(listOf("state", "settings", "delete", "engine"), order)
            assertNull(innerStore.get("ext"))
            assertNull(innerSettings.get("ext", "password"))
            assertEquals(listOf("ext"), innerRuntime.invalidated)
        }

    @Test
    fun `a reinstall under the same id after a remove reads no old state or password`() =
        runTest {
            installWithSecrets()
            harness.installer.remove("ext")

            harness.installer.install(REPO, harness.publish("ext"))

            assertNull(innerState.retrieve("ext", "token"))
            assertNull(innerSettings.get("ext", "password"))
            assertEquals(emptyMap(), innerSettings.all("ext"))
        }

    @Test
    fun `an unknown id clears leftover secrets and succeeds`() =
        runTest {
            innerSettings.set("left-over", "password", "hunter2")
            innerState.store("left-over", "token", JsonPrimitive("abc"))

            val result = harness.installer.remove("left-over")

            assertIs<Outcome.Success<Unit>>(result)
            assertNull(innerState.retrieve("left-over", "token"))
            assertNull(innerSettings.get("left-over", "password"))
        }

    @Test
    fun `removing a source never touches another sources secrets`() =
        runTest {
            installWithSecrets("a")
            installWithSecrets("b")

            harness.installer.remove("a")

            assertEquals("hunter2", innerSettings.get("b", "password"))
            assertEquals(JsonPrimitive("abc"), innerState.retrieve("b", "token"))
            assertNotNull(innerStore.get("b"))
        }

    @Test
    fun `a store that cannot delete the row is a storage failure and the engine is not reloaded`() =
        runTest {
            val throwing =
                object : InstalledSourceStore by innerStore {
                    override suspend fun delete(id: String): Unit = throw IllegalStateException("disk is full")
                }
            val local = InstallerHarness(store = throwing, settings = innerSettings, state = innerState, runtime = innerRuntime)
            local.installer.install(REPO, local.publish("ext"))
            innerRuntime.invalidated.clear()

            val result = local.installer.remove("ext")

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(result).error)
            assertEquals(emptyList(), innerRuntime.invalidated)
        }
}
