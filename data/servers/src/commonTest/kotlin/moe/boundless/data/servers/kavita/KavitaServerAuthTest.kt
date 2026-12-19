package moe.boundless.data.servers.kavita

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.content.TextContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.data.servers.DefaultServerAuth
import moe.boundless.data.servers.FakeServerRepository
import moe.boundless.data.servers.ServerSecrets
import moe.boundless.data.servers.ServerTransports
import moe.boundless.data.servers.configureServerClient
import moe.boundless.data.servers.kavitaServer
import moe.boundless.data.servers.komga
import moe.boundless.data.servers.sync.PendingProgress
import moe.boundless.data.servers.sync.PushResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KavitaServerAuthTest {
    private val seen = mutableListOf<HttpRequestData>()
    private val bodies = mutableListOf<String>()
    private var chapterInfoStatus = HttpStatusCode.OK
    private var progressStatus = HttpStatusCode.OK

    private val engine =
        MockEngine { call ->
            seen += call
            bodies += (call.body as? TextContent)?.text.orEmpty()
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                call.url.encodedPath.endsWith("/Plugin/authenticate") || call.url.encodedPath.endsWith("/Account/login") -> {
                    respond(userJson(apiKey = "LEGACY"), HttpStatusCode.OK, json)
                }

                call.url.encodedPath.endsWith("/Reader/chapter-info") -> {
                    respond("""{"seriesId":7,"volumeId":11,"libraryId":3,"pages":20,"seriesFormat":1}""", chapterInfoStatus, json)
                }

                call.url.encodedPath.contains("/Reader/") -> {
                    respond("", progressStatus, json)
                }

                else -> {
                    respond("[]", HttpStatusCode.OK, json)
                }
            }
        }

    private val secrets = ServerSecrets(FakeSecretStore())
    private val transports = ServerTransports { HttpClient(engine) { configureServerClient() } }
    private val sessions = KavitaSessions()
    private val auth = DefaultServerAuth(FakeServerRepository(), secrets, transports, sessions)

    @Test
    fun `the token and the key are added for the servers own origin only`() =
        runBlocking {
            secrets.put(kavitaServer.id, "KEY")
            val cover = "${kavitaServer.baseUrl}/api/Image/series-cover?seriesId=7"
            assertEquals(mapOf("Authorization" to "Bearer ${jwt(FAR)}"), auth.headersFor("server:kav001", cover))
            // The key in the query is the one the reader saved, and only for the picture and file endpoints.
            assertEquals("$cover&apiKey=KEY", auth.urlFor("server:kav001", cover))
            val page = "${kavitaServer.baseUrl}/api/Reader/image?chapterId=1&page=0"
            assertEquals("$page&apiKey=KEY", auth.urlFor("server:kav001", page))
            val json = "${kavitaServer.baseUrl}/api/Series/7"
            assertEquals(json, auth.urlFor("server:kav001", json))

            for (elsewhere in listOf(
                "https://192.168.1.20:5000/api/Image/series-cover?seriesId=7",
                "http://192.168.1.21:5000/api/Image/series-cover?seriesId=7",
                "http://192.168.1.20/api/Image/series-cover?seriesId=7",
            )) {
                assertNull(auth.headersFor("server:kav001", elsewhere))
                assertEquals(elsewhere, auth.urlFor("server:kav001", elsewhere))
            }
            assertNull(auth.headersFor("some-js-source", cover))
            assertEquals(cover, auth.urlFor("some-js-source", cover))
            assertNull(auth.headersFor("server:other", cover))
            // Komga keeps its header login and never gets a query key.
            secrets.put(komga.id, "k")
            assertEquals(mapOf("X-API-Key" to "k"), auth.headersFor("server:abc123", "${komga.baseUrl}/api/v1/series/1/thumbnail"))
            assertEquals("${komga.baseUrl}/x", auth.urlFor("server:abc123", "${komga.baseUrl}/x"))
        }

    @Test
    fun `a password login uses the key the server gave and a missing login gives nothing`() =
        runBlocking {
            val basic = kavitaServer.copy(authKind = moe.boundless.data.servers.ServerAuthKind.Basic, username = "ann")
            val own = DefaultServerAuth(FakeServerRepository(listOf(basic)), secrets, transports, KavitaSessions())
            assertNull(own.headersFor("server:kav001", "${basic.baseUrl}/api/Image/series-cover?seriesId=1"))
            secrets.put(kavitaServer.id, "pw")
            val cover = "${basic.baseUrl}/api/Image/series-cover?seriesId=1"
            assertTrue(own.headersFor("server:kav001", cover)!!.getValue("Authorization").startsWith("Bearer "))
            assertEquals("$cover&apiKey=LEGACY", own.urlFor("server:kav001", cover))
        }

    private fun entry(
        kind: PendingProgress.Kind,
        page: Int? = null,
    ) = PendingProgress("kav001", "111", kind, page, 1L)

    @Test
    fun `progress goes as the chapter ids Kavita wants and the lookup is made once`() =
        runBlocking {
            secrets.put(kavitaServer.id, "KEY")
            val pusher = KavitaProgressPusher(secrets, transports, sessions)
            assertEquals(PushResult.Done, pusher.push(kavitaServer, entry(PendingProgress.Kind.Page, page = 4)))
            assertEquals(PushResult.Done, pusher.push(kavitaServer, entry(PendingProgress.Kind.Complete)))
            assertEquals(PushResult.Done, pusher.push(kavitaServer, entry(PendingProgress.Kind.Unread)))
            val progress = seen.indexOfFirst { it.url.encodedPath.endsWith("/Reader/progress") }
            assertEquals("""{"volumeId":11,"chapterId":111,"pageNum":3,"seriesId":7,"libraryId":3}""", bodies[progress])
            val read = seen.indexOfFirst { it.url.encodedPath.endsWith("/Reader/mark-chapter-read") }
            assertEquals("""{"seriesId":7,"chapterId":111}""", bodies[read])
            val unread = seen.indexOfFirst { it.url.encodedPath.endsWith("/Reader/mark-multiple-unread") }
            assertEquals("""{"seriesId":7,"volumeIds":[],"chapterIds":[111]}""", bodies[unread])
            assertEquals(1, seen.count { it.url.encodedPath.endsWith("/Reader/chapter-info") })
            assertTrue(seen.filter { "/Reader/" in it.url.encodedPath }.all { "KEY" !in it.url.toString() })
        }

    @Test
    fun `a missing chapter is dropped and a refused login waits`() =
        runBlocking {
            secrets.put(kavitaServer.id, "KEY")
            chapterInfoStatus = HttpStatusCode.NotFound
            assertEquals(
                PushResult.Gone,
                KavitaProgressPusher(secrets, transports, KavitaSessions()).push(kavitaServer, entry(PendingProgress.Kind.Complete)),
            )
            chapterInfoStatus = HttpStatusCode.OK
            progressStatus = HttpStatusCode.Unauthorized
            assertEquals(
                PushResult.Refused,
                KavitaProgressPusher(secrets, transports, KavitaSessions()).push(kavitaServer, entry(PendingProgress.Kind.Complete)),
            )
            progressStatus = HttpStatusCode.InternalServerError
            assertEquals(
                PushResult.Retry,
                KavitaProgressPusher(secrets, transports, KavitaSessions()).push(kavitaServer, entry(PendingProgress.Kind.Complete)),
            )
        }
}
