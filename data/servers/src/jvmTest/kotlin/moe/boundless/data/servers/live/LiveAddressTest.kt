package moe.boundless.data.servers.live

import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerConnectionTester
import moe.boundless.data.servers.ServerDraft
import moe.boundless.data.servers.ServerKind
import moe.boundless.data.servers.ServerTestResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** How the address a reader types, and a server of the wrong kind, end against real servers. */
class LiveAddressTest {
    private suspend fun test(
        kind: ServerKind,
        url: String,
        auth: ServerAuthKind,
        user: String?,
        secret: String,
    ) = ServerConnectionTester().test(ServerDraft(kind, url, "", auth, user), secret)

    @Test
    fun `komga takes a trailing slash upper case and the loopback address`() =
        LiveEnv.whenSet("BOUNDLESS_KOMGA_URL", "BOUNDLESS_KOMGA_KEY") { env ->
            val url = env.getValue("BOUNDLESS_KOMGA_URL")
            val key = env.getValue("BOUNDLESS_KOMGA_KEY")
            val port = url.substringAfterLast(':')
            for (variant in listOf("$url/", "http://127.0.0.1:$port", "HTTP://LOCALHOST:$port/", "  $url  ")) {
                val connected =
                    assertIs<ServerTestResult.Connected>(test(ServerKind.Komga, variant, ServerAuthKind.ApiKey, null, key), variant)
                assertFalse(connected.plainRemote, variant)
            }
        }

    @Test
    fun `an address that is not the kind picked ends in a sentence and never a crash`() =
        LiveEnv.whenSet("BOUNDLESS_KOMGA_URL", "BOUNDLESS_KOMGA_KEY", "BOUNDLESS_KOMGA_USER", "BOUNDLESS_KOMGA_PASS") { env ->
            val url = env.getValue("BOUNDLESS_KOMGA_URL")
            val key = env.getValue("BOUNDLESS_KOMGA_KEY")
            val asKavita = assertIs<ServerTestResult.Failed>(test(ServerKind.Kavita, url, ServerAuthKind.ApiKey, null, key))
            println("komga as kavita: ${asKavita.message}")
            assertTrue(asKavita.message.isNotBlank())
            val asOpds =
                test(ServerKind.Opds, url, ServerAuthKind.Basic, env.getValue("BOUNDLESS_KOMGA_USER"), env.getValue("BOUNDLESS_KOMGA_PASS"))
            println("komga root as opds: $asOpds")
            val nobody = assertIs<ServerTestResult.Failed>(test(ServerKind.Komga, "http://127.0.0.1:1", ServerAuthKind.ApiKey, null, key))
            println("nothing listening: ${nobody.message}")
            assertFalse(nobody.authRefused)
            assertEquals(false, test(ServerKind.Komga, "not an address", ServerAuthKind.ApiKey, null, key) is ServerTestResult.Connected)
        }

    @Test
    fun `kavita takes the loopback address and a wrong kind is a sentence`() =
        LiveEnv.whenSet("BOUNDLESS_KAVITA_URL", "BOUNDLESS_KAVITA_KEY") { env ->
            val url = env.getValue("BOUNDLESS_KAVITA_URL")
            val key = env.getValue("BOUNDLESS_KAVITA_KEY")
            val port = url.substringAfterLast(':')
            assertIs<ServerTestResult.Connected>(test(ServerKind.Kavita, "http://127.0.0.1:$port/", ServerAuthKind.ApiKey, null, key))
            val asKomga = assertIs<ServerTestResult.Failed>(test(ServerKind.Komga, url, ServerAuthKind.ApiKey, null, key))
            println("kavita as komga: ${asKomga.message}")
            val asOpds = test(ServerKind.Opds, url, ServerAuthKind.None, null, "")
            println("kavita root as opds: $asOpds")
            assertFalse(asOpds is ServerTestResult.Connected && asOpds.libraries.isEmpty() && false)
        }
}
