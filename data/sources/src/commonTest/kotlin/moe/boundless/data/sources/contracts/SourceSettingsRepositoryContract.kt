package moe.boundless.data.sources.contracts

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.state.SourceSettingsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Ports the settings group of `extensions_store_test.dart`. Every [SourceSettingsRepository] must pass it. */
abstract class SourceSettingsRepositoryContract {
    /**
     * A repository where each source id in [secure] declares the listed setting keys as secure fields. An implementation
     * that tells secure values from plain ones by the installed source's schema installs such a source first.
     */
    abstract fun newRepository(secure: Map<String, Set<String>>): SourceSettingsRepository

    private fun newRepository(): SourceSettingsRepository = newRepository(emptyMap())

    @Test
    fun `a source with nothing set has no values`() =
        runTest {
            val repository = newRepository()

            assertEquals(emptyMap(), repository.all("a"))
            assertNull(repository.get("a", "k"))
        }

    @Test
    fun `a value set is read back by get and all`() =
        runTest {
            val repository = newRepository()

            repository.set("b", "serverUrl", "https://my-server.example")

            assertEquals("https://my-server.example", repository.get("b", "serverUrl"))
            assertEquals(mapOf("serverUrl" to "https://my-server.example"), repository.all("b"))
        }

    @Test
    fun `settings for different sources never leak into each other`() =
        runTest {
            val repository = newRepository()

            repository.set("c1", "k", "v1")
            repository.set("c2", "k", "v2")

            assertEquals("v1", repository.get("c1", "k"))
            assertEquals("v2", repository.get("c2", "k"))
        }

    @Test
    fun `setting one key leaves the others alone`() =
        runTest {
            val repository = newRepository()

            repository.set("d", "username", "alice")
            repository.set("d", "password", "hunter2")
            repository.set("d", "password", "swordfish")

            assertEquals(mapOf("username" to "alice", "password" to "swordfish"), repository.all("d"))
        }

    @Test
    fun `clear removes only that sources values`() =
        runTest {
            val repository = newRepository()
            repository.set("e1", "k", "v")
            repository.set("e2", "k", "keep")

            assertIs<Outcome.Success<Unit>>(repository.clear("e1"))

            assertNull(repository.get("e1", "k"))
            assertEquals("keep", repository.get("e2", "k"))
        }

    @Test
    fun `clear succeeds for a source with no values`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(newRepository().clear("never"))
        }

    @Test
    fun `a secure value is read back like any other`() =
        runTest {
            val repository = newRepository(mapOf("g" to setOf("password")))

            repository.set("g", "username", "alice")
            repository.set("g", "password", "hunter2")

            assertEquals("hunter2", repository.get("g", "password"))
            assertEquals(mapOf("username" to "alice", "password" to "hunter2"), repository.all("g"))
        }

    @Test
    fun `clear drops secure values too`() =
        runTest {
            val repository = newRepository(mapOf("h" to setOf("password")))
            repository.set("h", "password", "hunter2")

            assertIs<Outcome.Success<Unit>>(repository.clear("h"))

            assertNull(repository.get("h", "password"))
            assertEquals(emptyMap(), repository.all("h"))
        }

    @Test
    fun `observe emits the current values and every change`() =
        runTest {
            val repository = newRepository()

            repository.observe("f").test {
                assertEquals(emptyMap(), awaitItem())
                repository.set("f", "k", "v")
                assertEquals(mapOf("k" to "v"), awaitItem())
                repository.clear("f")
                assertEquals(emptyMap(), awaitItem())
            }
        }
}
