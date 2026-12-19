package moe.boundless.data.sources.state

import app.cash.sqldelight.db.SqlDriver
import app.cash.turbine.test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SettingsField
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.contracts.SourceSettingsRepositoryContract
import moe.boundless.data.sources.fakes.installedSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The SQLite and secret store repository passes the same contract as the fake, then proves what only it decides: a secure
 * value never reaches a table, and a refusal changes nothing.
 */
class SqlSourceSettingsRepositoryTest : SourceSettingsRepositoryContract() {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
    private val driver: SqlDriver = createInMemoryDriver()
    private val database = BoundlessDatabase(driver)
    private val secrets = FakeSecretStore()
    private val gated = SwitchableSecretStore(secrets)
    private val errorLog = InMemoryErrorLog()
    private val installed = SqlInstalledSourceStore(database, ImmediateDispatchers, FakeClock())
    private val repository = SqlSourceSettingsRepository(database, gated, installed, ImmediateDispatchers, errorLog)

    /** Installs each source with the listed keys declared as secure password fields, then hands back the repository. */
    override fun newRepository(secure: Map<String, Set<String>>): SourceSettingsRepository {
        runBlocking { secure.forEach { (sourceId, keys) -> declareSecure(sourceId, keys) } }
        return repository
    }

    private suspend fun declareSecure(
        sourceId: String,
        keys: Set<String>,
    ) {
        val schema = keys.map { SettingsField.Text(key = it, label = it, secure = true) }
        installed.upsert(installedSource(sourceId).copy(settingsSchema = schema), "")
    }

    private val rows get() = database.sourceSettingEntityQueries

    @Test
    fun `a secure value is in the secret store and the table keeps only a marker`() =
        runTest {
            declareSecure("g", setOf("password"))

            repository.set("g", "username", "alice")
            repository.set("g", "password", "hunter2")

            val marker = rows.selectOne("g", "password").executeAsOne()
            assertEquals(1L, marker.secret)
            assertEquals("", marker.value_)
            assertEquals("hunter2", secrets.values[SecretKeys.setting("g", "password")])
            assertEquals(0L, rows.selectOne("g", "username").executeAsOne().secret)
            assertEquals("alice", rows.selectOne("g", "username").executeAsOne().value_)
        }

    @Test
    fun `no secure value is in any table row`() =
        runTest {
            declareSecure("g", setOf("password"))

            repository.set("g", "password", "hunter2")

            val everything = rows.selectForSource("g").executeAsList().joinToString { "${it.key}|${it.value_}|${it.secret}" }
            assertTrue("hunter2" !in everything, everything)
        }

    @Test
    fun `a refused secure write stores nothing at all`() =
        runTest {
            declareSecure("g", setOf("password"))
            gated.refusePut = locked

            val result = repository.set("g", "password", "hunter2")

            assertEquals(Outcome.Failure(locked), result)
            assertEquals(emptyMap(), secrets.values)
            assertNull(rows.selectOne("g", "password").executeAsOneOrNull())
            assertEquals(emptyMap(), repository.all("g"))
        }

    @Test
    fun `a refused secure write keeps the value that was there`() =
        runTest {
            declareSecure("g", setOf("password"))
            repository.set("g", "password", "old")
            gated.refusePut = locked

            assertEquals(Outcome.Failure(locked), repository.set("g", "password", "new"))

            gated.refusePut = null
            assertEquals("old", repository.get("g", "password"))
        }

    @Test
    fun `a refused clear fails and keeps the rows and the values`() =
        runTest {
            declareSecure("g", setOf("password"))
            repository.set("g", "username", "alice")
            repository.set("g", "password", "hunter2")
            gated.refusePrefixRemoval = locked

            assertEquals(Outcome.Failure(locked), repository.clear("g"))

            gated.refusePrefixRemoval = null
            assertEquals(mapOf("username" to "alice", "password" to "hunter2"), repository.all("g"))
        }

    @Test
    fun `clearing again after the store recovers finishes the job`() =
        runTest {
            declareSecure("g", setOf("password"))
            repository.set("g", "password", "hunter2")
            gated.refusePrefixRemoval = locked
            repository.clear("g")
            gated.refusePrefixRemoval = null

            assertIs<Outcome.Success<Unit>>(repository.clear("g"))

            assertEquals(emptyMap(), repository.all("g"))
            assertEquals(emptyMap(), secrets.values)
        }

    @Test
    fun `clear removes only that sources secrets even when ids share a prefix`() =
        runTest {
            declareSecure("a", setOf("password"))
            declareSecure("ab", setOf("password"))
            repository.set("a", "password", "one")
            repository.set("ab", "password", "two")

            repository.clear("a")

            assertEquals("two", repository.get("ab", "password"))
        }

    @Test
    fun `a secret that is gone reads as a setting never set`() =
        runTest {
            declareSecure("g", setOf("password"))
            repository.set("g", "username", "alice")
            repository.set("g", "password", "hunter2")
            secrets.values.clear()

            assertEquals(mapOf("username" to "alice"), repository.all("g"))
            assertNull(repository.get("g", "password"))
        }

    @Test
    fun `a secret the store refuses to read is left out and logged`() =
        runTest {
            declareSecure("g", setOf("password"))
            repository.set("g", "username", "alice")
            repository.set("g", "password", "hunter2")
            gated.refuseGet = locked

            assertEquals(mapOf("username" to "alice"), repository.all("g"))
            assertNull(repository.get("g", "password"))

            assertTrue(errorLog.entries.isNotEmpty())
            assertTrue(errorLog.entries.all { it.level == LogLevel.Warning })
            assertTrue(errorLog.entries.none { "hunter2" in it.message })
        }

    @Test
    fun `a key that becomes secure keeps working and moves on its next write`() =
        runTest {
            installed.upsert(installedSource("g"), "")
            repository.set("g", "token", "plain")
            declareSecure("g", setOf("token"))

            assertEquals("plain", repository.get("g", "token"))

            repository.set("g", "token", "secret")

            assertEquals("secret", repository.get("g", "token"))
            assertEquals("", rows.selectOne("g", "token").executeAsOne().value_)
            assertEquals("secret", secrets.values[SecretKeys.setting("g", "token")])
        }

    @Test
    fun `a key that stops being secure drops its old secret on its next write`() =
        runTest {
            declareSecure("g", setOf("token"))
            repository.set("g", "token", "secret")
            installed.upsert(installedSource("g"), "")

            repository.set("g", "token", "plain")

            assertEquals("plain", repository.get("g", "token"))
            assertEquals(0L, rows.selectOne("g", "token").executeAsOne().secret)
            assertEquals(emptyMap(), secrets.values)
        }

    @Test
    fun `a refused removal of the old secret writes nothing`() =
        runTest {
            declareSecure("g", setOf("token"))
            repository.set("g", "token", "secret")
            installed.upsert(installedSource("g"), "")
            gated.refuseRemove = locked

            assertEquals(Outcome.Failure(locked), repository.set("g", "token", "plain"))

            gated.refuseRemove = null
            assertEquals("secret", repository.get("g", "token"))
        }

    @Test
    fun `a source that is not installed stores plain values`() =
        runTest {
            repository.set("ghost", "k", "v")

            assertEquals("v", rows.selectOne("ghost", "k").executeAsOne().value_)
            assertEquals(emptyMap(), secrets.values)
        }

    @Test
    fun `observe shows a secure value once it is written and drops it on clear`() =
        runTest {
            declareSecure("g", setOf("password"))

            repository.observe("g").test {
                assertEquals(emptyMap(), awaitItem())
                repository.set("g", "password", "hunter2")
                assertEquals(mapOf("password" to "hunter2"), awaitItem())
                repository.clear("g")
                assertEquals(emptyMap(), awaitItem())
            }
        }

    @Test
    fun `observe does not repeat itself when another sources setting changes`() =
        runTest {
            repository.observe("a").test {
                assertEquals(emptyMap(), awaitItem())
                repository.set("b", "k", "v")
                repository.set("a", "k", "v")
                assertEquals(mapOf("k" to "v"), awaitItem())
            }
        }

    @Test
    fun `a database that refuses the write is a storage failure and not an exception`() =
        runTest {
            driver.close()

            val result = repository.set("g", "k", "v")

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(result).error)
            assertTrue(errorLog.entries.isNotEmpty())
        }
}
