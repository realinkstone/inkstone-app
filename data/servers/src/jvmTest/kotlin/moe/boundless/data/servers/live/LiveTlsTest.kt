package moe.boundless.data.servers.live

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerConnectionTester
import moe.boundless.data.servers.ServerDraft
import moe.boundless.data.servers.ServerKind
import moe.boundless.data.servers.ServerTestResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val V = arrayOf("BOUNDLESS_KOMGA_TLS_URL", "BOUNDLESS_KOMGA_KEY", "BOUNDLESS_TLS_SHA256")

/**
 * A self signed certificate in front of a real Komga (a TLS proxy in the fixture dir, see docs/design/servers.md). BOUNDLESS_TLS_SHA256 is
 * the leaf's fingerprint as openssl prints it, lower case and without colons.
 */
class LiveTlsTest {
    private fun draft(
        env: Map<String, String>,
        pin: String? = null,
    ) = ServerDraft(ServerKind.Komga, env.getValue(V[0]), "TLS", ServerAuthKind.ApiKey, null, pin)

    @Test
    fun `an untrusted certificate is shown with its fingerprint and no login is sent`() =
        LiveEnv.whenSet(*V) { env ->
            val result = ServerConnectionTester().test(draft(env), env.getValue(V[1]))
            val untrusted = assertIs<ServerTestResult.UntrustedCertificate>(result, "$result")
            assertEquals(env.getValue(V[2]), untrusted.certificate.sha256)
            assertTrue("localhost" in untrusted.certificate.subject, untrusted.certificate.subject)
        }

    @Test
    fun `the pinned certificate connects and a wrong pin does not`() =
        LiveEnv.whenSet(*V) { env ->
            val key = env.getValue(V[1])
            val good = ServerConnectionTester().test(draft(env, env.getValue(V[2])), key)
            val connected = assertIs<ServerTestResult.Connected>(good, "$good")
            assertTrue(connected.libraries.isNotEmpty())
            val wrong = ServerConnectionTester().test(draft(env, "0".repeat(64)), key)
            assertTrue("not the one you trusted" in assertIs<ServerTestResult.Failed>(wrong).message, "$wrong")
        }

    @Test
    fun `a saved pinned server browses reads and opens books over tls`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = LiveRig(ServerKind.Komga, env.getValue(V[0]), ServerAuthKind.ApiKey, null, env.getValue(V[1]), env.getValue(V[2]))
            rig.connect()
            val client = rig.client()
            val page = (client.search(SourceSearchQuery(title = "Test Series", feed = "all")) as Outcome.Success).value
            val series = page.results.first { it.title == "Test Series" }
            val chapters = (client.chapters(series.mangaId) as Outcome.Success).value
            val content = (client.chapterPages(series.mangaId, chapters.first().id, false) as Outcome.Success).value
            val transport = assertNotNull(rig.auth.transportFor(rig.config.sourceId))
            val headers = assertNotNull(rig.auth.headersFor(rig.config.sourceId, content.pages.first()))
            val picture = (transport.execute(TransportRequest("GET", content.pages.first(), headers)) as Outcome.Success).value
            assertEquals(200, picture.status)
            assertTrue(decodes(picture.body))
            val novel = (client.search(SourceSearchQuery(title = "Test Novel", feed = "all")) as Outcome.Success).value.results.first()
            val novelChapter = (client.chapters(novel.mangaId) as Outcome.Success).value.single()
            val epub = (client.chapterPages(novel.mangaId, novelChapter.id, false) as Outcome.Success).value
            val text =
                rig.books
                    .resolve(rig.config.sourceId, novel.mangaId, novelChapter.id, assertNotNull(epub.book))
                    .get()
                    .text
            assertTrue(text != null && "Lorem ipsum" in text)
        }

    @Test
    fun `a saved server without the pin refuses to talk`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = LiveRig(ServerKind.Komga, env.getValue(V[0]), ServerAuthKind.ApiKey, null, env.getValue(V[1]), env.getValue(V[2]))
            rig.connect()
            rig.repository.update(rig.config.id) { it.copy(pinnedCertSha256 = null) }
            val answer = rig.client().search(SourceSearchQuery(feed = "all"))
            assertIs<Outcome.Failure>(answer)
            assertTrue("not trusted" in answer.error.message, answer.error.message)
        }
}
