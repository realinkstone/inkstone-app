package moe.boundless.core.security

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The behaviour every [SecretStore] must have: the Keystore and Keychain stores, the JVM store and the fake all run it. */
abstract class SecretStoreContract {
    abstract fun newStore(): SecretStore

    private suspend fun SecretStore.read(key: String): String? = assertIs<Outcome.Success<String?>>(get(key)).value

    private suspend fun SecretStore.write(
        key: String,
        value: String,
    ) = assertIs<Outcome.Success<Unit>>(put(key, value))

    @Test
    fun `a key never stored reads as absent`() =
        runTest {
            assertNull(newStore().read("missing"))
        }

    @Test
    fun `a stored value is read back`() =
        runTest {
            val store = newStore()

            store.write("source-setting/a/password", "hunter2")

            assertEquals("hunter2", store.read("source-setting/a/password"))
        }

    @Test
    fun `storing again replaces the value`() =
        runTest {
            val store = newStore()

            store.write("k", "one")
            store.write("k", "two")

            assertEquals("two", store.read("k"))
        }

    @Test
    fun `an empty value is a value and not a removal`() =
        runTest {
            val store = newStore()

            store.write("k", "")

            assertEquals("", store.read("k"))
        }

    @Test
    fun `text outside ascii survives`() =
        runTest {
            val store = newStore()
            val value = "passé中文🔒 \"quoted\" \\ line\nbreak"

            store.write("k", value)

            assertEquals(value, store.read("k"))
        }

    @Test
    fun `a long value survives`() =
        runTest {
            val store = newStore()
            val value = "x".repeat(40_000)

            store.write("k", value)

            assertEquals(value, store.read("k"))
        }

    @Test
    fun `removing a key leaves the others`() =
        runTest {
            val store = newStore()
            store.write("a", "1")
            store.write("b", "2")

            assertIs<Outcome.Success<Unit>>(store.remove("a"))

            assertNull(store.read("a"))
            assertEquals("2", store.read("b"))
        }

    @Test
    fun `removing a key that is not there succeeds`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(newStore().remove("never"))
        }

    @Test
    fun `removing by prefix takes only the keys that start with it`() =
        runTest {
            val store = newStore()
            store.write("source-state/a/token", "1")
            store.write("source-state/a/other", "2")
            store.write("source-state/ab/token", "3")
            store.write("source-setting/a/token", "4")

            assertIs<Outcome.Success<Unit>>(store.removeAllWithPrefix("source-state/a/"))

            assertNull(store.read("source-state/a/token"))
            assertNull(store.read("source-state/a/other"))
            assertEquals("3", store.read("source-state/ab/token"))
            assertEquals("4", store.read("source-setting/a/token"))
        }

    @Test
    fun `removing by a prefix nothing matches succeeds`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(newStore().removeAllWithPrefix("nothing/"))
        }
}
