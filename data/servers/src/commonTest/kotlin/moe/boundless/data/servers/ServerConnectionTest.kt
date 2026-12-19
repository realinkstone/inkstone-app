package moe.boundless.data.servers

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import moe.boundless.data.servers.kavita.FAR
import moe.boundless.data.servers.kavita.jwt
import moe.boundless.data.servers.kavita.userJson
import moe.boundless.data.servers.opds.atomRoot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerConnectionTest {
    private val seen = mutableListOf<HttpRequestData>()
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun tester(handler: (HttpRequestData) -> Pair<String, HttpStatusCode>): ServerConnectionTester {
        val engine =
            MockEngine { call ->
                seen += call
                val (body, status) = handler(call)
                respond(body, status, json)
            }
        return ServerConnectionTester(make = { HttpClient(engine) { configureServerClient() } })
    }

    private fun draft(
        kind: ServerKind,
        auth: ServerAuthKind,
        address: String,
        user: String? = null,
    ) = ServerDraft(kind, address, "", auth, user)

    @Test
    fun `kavita shows its libraries after the key is exchanged`() =
        runBlocking {
            val tester =
                tester {
                    if (it.url.encodedPath.endsWith("/Plugin/authenticate")) {
                        userJson(jwt(FAR)) to HttpStatusCode.OK
                    } else {
                        """[{"id":3,"name":"Manga"},{"id":4,"name":"Books"}]""" to HttpStatusCode.OK
                    }
                }
            val result = tester.test(draft(ServerKind.Kavita, ServerAuthKind.ApiKey, "http://192.168.1.20:5000"), "KEY")
            val connected = assertIs<ServerTestResult.Connected>(result)
            assertEquals(listOf(ServerLibrary("3", "Manga"), ServerLibrary("4", "Books")), connected.libraries)
            assertNull(connected.catalogTitle)
            assertEquals(false, connected.plainRemote)
        }

    @Test
    fun `a refused kavita key points at the login and plain http outside the network is flagged`() =
        runBlocking {
            val refused = tester { "" to HttpStatusCode.Unauthorized }
            val failed =
                assertIs<ServerTestResult.Failed>(
                    refused.test(draft(ServerKind.Kavita, ServerAuthKind.ApiKey, "http://192.168.1.20:5000"), "BAD"),
                )
            assertTrue(failed.authRefused)
            val remote =
                tester { if ("authenticate" in it.url.encodedPath) userJson() to HttpStatusCode.OK else "[]" to HttpStatusCode.OK }
            val connected =
                assertIs<ServerTestResult.Connected>(
                    remote.test(draft(ServerKind.Kavita, ServerAuthKind.ApiKey, "http://kavita.example.com"), "KEY"),
                )
            assertTrue(connected.plainRemote)
        }

    @Test
    fun `an open opds catalog needs no login and shows its name and sections`() =
        runBlocking {
            val tester = tester { atomRoot to HttpStatusCode.OK }
            val result = tester.test(draft(ServerKind.Opds, ServerAuthKind.None, "http://192.168.1.20:8083/opds"), "")
            val connected = assertIs<ServerTestResult.Connected>(result)
            assertEquals("Calibre Library", connected.catalogTitle)
            assertEquals(
                listOf(
                    ServerLibrary("http://192.168.1.20:8083/opds/new", "Recently added"),
                    ServerLibrary("http://192.168.1.20:8083/opds/authors", "Authors"),
                ),
                connected.libraries,
            )
            assertNull(seen.single().headers[HttpHeaders.Authorization])
        }

    @Test
    fun `a catalog with a basic login sends it and a refusal points at the login`() =
        runBlocking {
            val ok = tester { atomRoot to HttpStatusCode.OK }
            assertIs<ServerTestResult.Connected>(
                ok.test(draft(ServerKind.Opds, ServerAuthKind.Basic, "http://192.168.1.20:8083/opds", "ann"), "pw"),
            )
            assertEquals("Basic YW5uOnB3", seen.single().headers[HttpHeaders.Authorization])
            val refused = tester { "" to HttpStatusCode.Unauthorized }
            val failed =
                assertIs<ServerTestResult.Failed>(
                    refused.test(draft(ServerKind.Opds, ServerAuthKind.Basic, "http://192.168.1.20:8083/opds", "ann"), "no"),
                )
            assertTrue(failed.authRefused)
        }

    @Test
    fun `an address that is not a catalog is a failure with a sentence`() =
        runBlocking {
            val tester = tester { "<html>nginx</html>" to HttpStatusCode.OK }
            val failed =
                assertIs<ServerTestResult.Failed>(tester.test(draft(ServerKind.Opds, ServerAuthKind.None, "http://192.168.1.20:8083"), ""))
            assertTrue("OPDS" in failed.message)
            assertEquals(false, failed.authRefused)
        }

    @Test
    fun `a login is required for the kinds that sign in`() =
        runBlocking {
            val failed =
                assertIs<ServerTestResult.Failed>(
                    tester {
                        "" to HttpStatusCode.OK
                    }.test(draft(ServerKind.Kavita, ServerAuthKind.ApiKey, "http://192.168.1.20:5000"), " "),
                )
            assertTrue(failed.authRefused)
            assertTrue(seen.isEmpty())
        }
}
