package moe.boundless.core.security

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Runs the shared contract against the real login keychain on the Mac. It lives in `macosTest` because a test binary on
 * the iOS simulator is unsigned and the Keychain refuses it (-34018); the iOS Keychain is exercised by the app itself.
 * Every store gets a service of its own and the service is emptied afterwards, so a run leaves nothing behind and never
 * touches the app's own `moe.boundless.secrets` items.
 */
class KeychainSecretStoreTest : SecretStoreContract() {
    private val created = mutableListOf<KeychainSecretStore>()

    override fun newStore(): SecretStore = storeFor(uniqueService("contract"))

    private fun uniqueService(name: String): String = "moe.boundless.secrets.test.$name.${Random.nextLong().toULong().toString(16)}"

    private fun storeFor(service: String): KeychainSecretStore = KeychainSecretStore(service = service).also { created.add(it) }

    @AfterTest
    fun emptyTheTestServices() =
        runTest {
            created.forEach { it.removeAllWithPrefix("") }
            created.clear()
        }

    @Test
    fun `a new store on the same service reads what an earlier one wrote`() =
        runTest {
            val service = uniqueService("shared")
            assertIs<Outcome.Success<Unit>>(storeFor(service).put("k", "v"))

            assertEquals(Outcome.Success("v"), storeFor(service).get("k"))
        }

    @Test
    fun `a store does not see the keys of another service`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(storeFor(uniqueService("one")).put("k", "v"))

            assertEquals(Outcome.Success(null), storeFor(uniqueService("other")).get("k"))
        }

    @Test
    fun `emptying one service leaves another service alone`() =
        runTest {
            val one = storeFor(uniqueService("one"))
            val other = storeFor(uniqueService("other"))
            assertIs<Outcome.Success<Unit>>(one.put("k", "1"))
            assertIs<Outcome.Success<Unit>>(other.put("k", "2"))

            assertIs<Outcome.Success<Unit>>(one.removeAllWithPrefix(""))

            assertEquals(Outcome.Success(null), one.get("k"))
            assertEquals(Outcome.Success("2"), other.get("k"))
        }
}
