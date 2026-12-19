package moe.boundless.data.servers

import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.FakeSecretStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ServerAuthTest {
    private val store = FakeSecretStore()
    private val secrets = ServerSecrets(store)
    private val auth = DefaultServerAuth(FakeServerRepository(), secrets, ServerTransports { error("no network") })

    @Test
    fun `the login is given only for the servers own origin`() =
        runTest {
            secrets.put("abc123", "key-1")
            assertEquals(
                mapOf("X-API-Key" to "key-1"),
                auth.headersFor("server:abc123", "http://192.168.1.20:25600/api/v1/series/1/thumbnail"),
            )
            assertNull(auth.headersFor("server:abc123", "https://192.168.1.20:25600/api/v1/series/1/thumbnail"))
            assertNull(auth.headersFor("server:abc123", "http://192.168.1.21:25600/x"))
            assertNull(auth.headersFor("server:abc123", "http://192.168.1.20/x"))
        }

    @Test
    fun `a source that is not a server gets nothing and an unknown server gets nothing`() =
        runTest {
            secrets.put("abc123", "key-1")
            assertNull(auth.headersFor("some-js-source", "http://192.168.1.20:25600/x"))
            assertNull(auth.headersFor("server:other", "http://192.168.1.20:25600/x"))
            assertNull(auth.transportFor("some-js-source"))
            assertNotNull(auth.transportFor("server:abc123"))
        }

    @Test
    fun `basic login is a base 64 token and the password is never kept in a config`() =
        runTest {
            val basic = komga.copy(authKind = ServerAuthKind.Basic, username = "ann")
            val login = ServerLogin(basic.authKind, basic.username, "pw")
            assertEquals("Basic YW5uOnB3", login.headers()["Authorization"])
            assertEquals(false, basic.toString().contains("pw"))
        }

    @Test
    fun `removing a server clears its login`() =
        runTest {
            secrets.put("abc123", "key-1")
            assertEquals("key-1", store.values[komga.secretKey])
            secrets.remove("abc123")
            assertNull(secrets.get("abc123"))
            assertEquals(0, store.values.size)
        }
}
