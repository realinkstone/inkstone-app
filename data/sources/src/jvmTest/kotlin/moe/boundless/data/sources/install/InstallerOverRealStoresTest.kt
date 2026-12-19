package moe.boundless.data.sources.install

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SettingsField
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import moe.boundless.data.sources.fakes.sourceListing
import moe.boundless.data.sources.state.ImmediateDispatchers
import moe.boundless.data.sources.state.SecretSourceStateStore
import moe.boundless.data.sources.state.SqlInstalledSourceStore
import moe.boundless.data.sources.state.SqlSourceSettingsRepository
import moe.boundless.data.sources.state.SwitchableSecretStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The installer over the real stores and a fake keychain: SQLite for the rows, the secret store for the password and the
 * state. This is where the refusal rows of section 16 are proven end to end, secrets and rows together.
 */
class InstallerOverRealStoresTest {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
    private val database = BoundlessDatabase(createInMemoryDriver())
    private val keychain = FakeSecretStore()
    private val gated = SwitchableSecretStore(keychain)
    private val errorLog = InMemoryErrorLog()
    private val store = SqlInstalledSourceStore(database, ImmediateDispatchers, FakeClock())
    private val settings = SqlSourceSettingsRepository(database, gated, store, ImmediateDispatchers, errorLog)
    private val state = SecretSourceStateStore(gated, errorLog)
    private val runtime = FakeSourceRuntime()
    private val code = "module.exports = { Source: class {} };"
    private val transport = FakeHttpTransport { FakeHttpTransport.ok(code) }

    private val installer =
        DefaultSourceInstaller(
            store = store,
            settings = settings,
            state = state,
            downloader = SourceDownloader(transport),
            catalog = FakeCatalog(),
            runtime = runtime,
            gate = LockedRestrictedContentGate,
            errorLog = errorLog,
        )

    private val listing =
        sourceListing("ext", sha256 = digestOf(code)).copy(
            settingsSchema =
                listOf(
                    SettingsField.Text("username", "Username"),
                    SettingsField.Text("password", "Password", secure = true),
                ),
        )

    private suspend fun installWithSecrets(): InstalledSource {
        val installed = assertIs<Outcome.Success<InstalledSource>>(installer.install(REPO, listing)).value
        installer.setSetting("ext", "username", "alice")
        installer.setSetting("ext", "password", "hunter2")
        state.store("ext", "token", JsonPrimitive("abc"))
        runtime.invalidated.clear()
        return installed
    }

    @Test
    fun `the keychain holds the password and the state and the table holds neither`() =
        runTest {
            installWithSecrets()

            assertEquals("hunter2", keychain.values[SecretKeys.setting("ext", "password")])
            assertNotNull(keychain.values[SecretKeys.state("ext")])
            assertEquals(
                "",
                database.sourceSettingEntityQueries
                    .selectOne("ext", "password")
                    .executeAsOne()
                    .value_,
            )
        }

    @Test
    fun `a remove takes the row the code the settings and every secret`() =
        runTest {
            installWithSecrets()

            assertIs<Outcome.Success<Unit>>(installer.remove("ext"))

            assertNull(store.get("ext"))
            assertNull(store.sourceCode("ext"))
            assertEquals(emptyMap(), settings.all("ext"))
            assertEquals(emptyMap(), keychain.values)
            assertEquals(listOf("ext"), runtime.invalidated)
        }

    @Test
    fun `a refused state clear leaves the source its settings and its engine as they were`() =
        runTest {
            installWithSecrets()
            gated.refuseRemove = locked

            val result = installer.remove("ext")

            assertEquals(Outcome.Failure(locked), result)
            assertNotNull(store.get("ext"))
            assertEquals(mapOf("username" to "alice", "password" to "hunter2"), settings.all("ext"))
            gated.refuseRemove = null
            assertEquals(JsonPrimitive("abc"), state.retrieve("ext", "token"))
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `a refused settings clear leaves the settings and the source and the state is already gone`() =
        runTest {
            installWithSecrets()
            gated.refusePrefixRemoval = locked

            val result = installer.remove("ext")

            assertEquals(Outcome.Failure(locked), result)
            assertNotNull(store.get("ext"))
            assertNotNull(store.sourceCode("ext"))
            assertEquals(mapOf("username" to "alice", "password" to "hunter2"), settings.all("ext"))
            assertNull(state.retrieve("ext", "token"))
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `a repeated remove after the keychain recovers finishes the job`() =
        runTest {
            installWithSecrets()
            gated.refusePrefixRemoval = locked
            installer.remove("ext")
            gated.refusePrefixRemoval = null

            assertIs<Outcome.Success<Unit>>(installer.remove("ext"))

            assertNull(store.get("ext"))
            assertEquals(emptyMap(), keychain.values)
            assertEquals(emptyMap(), settings.all("ext"))
        }

    @Test
    fun `a reinstall under the same id reads no old password or state`() =
        runTest {
            installWithSecrets()
            installer.remove("ext")

            installer.install(REPO, listing)

            assertNull(settings.get("ext", "password"))
            assertEquals(emptyMap(), settings.all("ext"))
            assertNull(state.retrieve("ext", "token"))
        }

    @Test
    fun `an id that is not installed still has its leftover secrets cleared`() =
        runTest {
            keychain.values[SecretKeys.state("left")] = "{\"token\":\"abc\"}"
            keychain.values[SecretKeys.setting("left", "password")] = "hunter2"
            database.sourceSettingEntityQueries.upsert("left", "password", "", 1L)

            assertIs<Outcome.Success<Unit>>(installer.remove("left"))

            assertEquals(emptyMap(), keychain.values)
            assertNull(database.sourceSettingEntityQueries.selectOne("left", "password").executeAsOneOrNull())
        }

    @Test
    fun `removing one source leaves a source whose id starts the same way`() =
        runTest {
            installWithSecrets()
            val sibling = listing.copy(id = "ext2")
            installer.install(REPO, sibling)
            installer.setSetting("ext2", "password", "other")
            state.store("ext2", "token", JsonPrimitive("xyz"))

            installer.remove("ext")

            assertEquals("other", settings.get("ext2", "password"))
            assertEquals(JsonPrimitive("xyz"), state.retrieve("ext2", "token"))
            assertNotNull(store.get("ext2"))
        }

    @Test
    fun `a refused secure setting is a storage failure and the engine is not reloaded`() =
        runTest {
            installer.install(REPO, listing)
            runtime.invalidated.clear()
            gated.refusePut = locked

            val result = installer.setSetting("ext", "password", "hunter2")

            assertEquals(Outcome.Failure(locked), result)
            assertNull(database.sourceSettingEntityQueries.selectOne("ext", "password").executeAsOneOrNull())
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `an update keeps the password the reader typed`() =
        runTest {
            installWithSecrets()

            installer.install(REPO, listing.copy(version = "2.0.0"))

            assertEquals("hunter2", settings.get("ext", "password"))
            assertEquals(JsonPrimitive("abc"), state.retrieve("ext", "token"))
            assertEquals("2.0.0", store.get("ext")!!.version)
        }
}
