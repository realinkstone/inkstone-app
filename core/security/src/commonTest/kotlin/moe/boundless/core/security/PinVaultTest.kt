package moe.boundless.core.security

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeSecretStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PinVaultTest {
    private class CountingRandom : SecureRandomBytes {
        private var next = 0

        override fun bytes(count: Int): ByteArray = ByteArray(count) { (next++ % 251).toByte() }
    }

    private fun vault(
        secrets: SecretStore = FakeSecretStore(),
        namespace: String = "app_lock",
    ) = PinVault(secrets, CountingRandom(), namespace)

    private suspend fun SecretStore.read(key: String): String? = assertIs<Outcome.Success<String?>>(get(key)).value

    @Test
    fun `a new vault has no record and matches nothing`() =
        runTest {
            val vault = vault()
            assertFalse(vault.hasRecord())
            assertFalse(vault.matches("1234"))
        }

    @Test
    fun `a stored PIN matches itself and nothing else`() =
        runTest {
            val vault = vault()
            assertIs<Outcome.Success<Unit>>(vault.set("1234"))
            assertTrue(vault.hasRecord())
            assertTrue(vault.matches("1234"))
            assertFalse(vault.matches("1235"))
            assertFalse(vault.matches(""))
        }

    @Test
    fun `the PIN is never stored as written`() =
        runTest {
            val secrets = FakeSecretStore()
            val vault = vault(secrets)
            vault.set("4821")
            val hash = secrets.read("app_lock_pin_hash_v1")
            val salt = secrets.read("app_lock_pin_salt_v1")
            assertEquals(64, hash?.length)
            assertFalse(hash!!.contains("4821"))
            assertFalse(salt!!.contains("4821"))
        }

    @Test
    fun `setting a PIN again uses a new salt`() =
        runTest {
            val secrets = FakeSecretStore()
            val vault = vault(secrets)
            vault.set("1234")
            val first = secrets.read("app_lock_pin_salt_v1")
            vault.set("1234")
            assertNotEquals(first, secrets.read("app_lock_pin_salt_v1"))
            assertTrue(vault.matches("1234"))
        }

    @Test
    fun `clearing forgets the PIN`() =
        runTest {
            val secrets = FakeSecretStore()
            val vault = vault(secrets)
            vault.set("1234")
            assertIs<Outcome.Success<Unit>>(vault.clear())
            assertFalse(vault.hasRecord())
            assertFalse(vault.matches("1234"))
            assertNull(secrets.read("app_lock_pin_hash_v1"))
            assertNull(secrets.read("app_lock_pin_salt_v1"))
        }

    @Test
    fun `clearing a vault with no PIN succeeds`() = runTest { assertIs<Outcome.Success<Unit>>(vault().clear()) }

    @Test
    fun `the two locks keep separate PINs`() =
        runTest {
            val secrets = FakeSecretStore()
            val appLock = vault(secrets, "app_lock")
            val parental = vault(secrets, "parental_controls")
            appLock.set("1111")
            assertFalse(parental.hasRecord())
            parental.set("2222")
            assertTrue(appLock.matches("1111"))
            assertFalse(appLock.matches("2222"))
            assertTrue(parental.matches("2222"))
        }

    @Test
    fun `a half written record is no record`() =
        runTest {
            val secrets = FakeSecretStore()
            secrets.put("app_lock_pin_salt_v1", "salt")
            val vault = vault(secrets)
            assertFalse(vault.hasRecord())
            assertFalse(vault.matches("1234"))
        }
}
