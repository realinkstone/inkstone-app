package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

// What `settings` answered on 2026-11-18 for a video behind the picture check, cut to the keys that tell the videos apart.
private const val BYSE_GATED =
    """{"code":"pfaaklvvmfcw","premium_only":false,"embed_domain_allowed":"","ads_mode":"1","captcha_required":true,"cache_status":"hit"}"""
private const val BYSE_OPEN =
    """{"code":"pfaaklvvmfcw","premium_only":false,"embed_domain_allowed":"","ads_mode":"1","captcha_required":false,"cache_status":"hit"}"""
private const val BYSE_GONE = """{"error":"video record missing: video not found"}"""
private const val BYSE_OTHER_SITE =
    """{"error":"embedding from verani.me is not allowed for this video: embedding from this domain is not allowed for this video"}"""

class ByseResolverTest {
    @Test
    fun `the family is known by its listed domains and by the shape of a new one`() {
        val resolver = ByseResolver()

        for (host in listOf("bysekoze.com", "byselapuix.com", "bysezoxexe.com", "www.bysekoze.com", "bysequvalo.com")) {
            assertTrue(resolver.matches(host), host)
        }
        for (host in listOf("byse.com", "bysekoze.net", "notbysekoze.com", "cdn.bysequvalo.com.evil.example", "voe.sx")) {
            assertFalse(resolver.matches(host), host)
        }
    }

    @Test
    fun `the code is read from the embed address`() {
        assertEquals("pfaaklvvmfcw", ByseResolver.codeOf("https://byselapuix.com/e/pfaaklvvmfcw"))
        assertEquals("g4zip01jxao8", ByseResolver.codeOf("https://bysekoze.com/e/g4zip01jxao8?autoplay=1#t=3"))
        assertNull(ByseResolver.codeOf("https://bysekoze.com/"))
    }

    @Test
    fun `the settings call names the site the page is embedded in`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(BYSE_GATED) }
            val entry =
                embedEntry(
                    "https://bysekoze.com/e/g4zip01jxao8",
                    headers =
                        mapOf("referer" to "https://www.mundodonghua.com/ver/1st-kiss/16"),
                )

            ByseResolver().resolve(entry, embedHttp(client))

            val sent = client.requests.single()
            assertEquals("https://bysekoze.com/api/videos/g4zip01jxao8/embed/settings", sent.url)
            assertEquals("https://www.mundodonghua.com/ver/1st-kiss/16", sent.headers["X-Embed-Referer"])
            assertEquals("www.mundodonghua.com", sent.headers["X-Embed-Origin"])
        }

    @Test
    fun `a video behind the picture check is the page itself for the viewer to open`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(BYSE_GATED) }
            val entry = embedEntry("https://byselapuix.com/e/pfaaklvvmfcw", "Byse", mapOf("Referer" to "https://verani.me/"))

            val page = ByseResolver().resolve(entry, embedHttp(client)).found().single()

            assertEquals("https://byselapuix.com/e/pfaaklvvmfcw", page.url)
            assertEquals(VideoStream.VIEWER_EMBED_TYPE, page.type)
            assertTrue(page.needsViewer)
            assertTrue(page.isPendingEmbed)
            assertEquals("Byse", page.label)
            assertEquals(mapOf("Referer" to "https://verani.me/"), page.headers)
            assertNull(ByseResolver.verdict("byselapuix.com", 200, BYSE_GATED))
        }

    @Test
    fun `the page is offered only where it can be shown and skipped with a sentence elsewhere`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(BYSE_GATED) }
            val entry = embedEntry("https://byselapuix.com/e/pfaaklvvmfcw", "Byse")
            val log = InMemoryErrorLog()
            val shows = ResolvingEmbedStreams(EmbedResolvers.standard(), client, FakeHostPolicy(), log, viewerPages = { true })
            val hides = ResolvingEmbedStreams(EmbedResolvers.standard(), client, FakeHostPolicy(), log)

            val offered = assertIs<EmbedResult.Pending>(shows.resolve("ext", entry)).stream
            val skipped = assertIs<EmbedResult.Skipped>(hides.resolve("ext", entry)).error

            assertTrue(offered.needsViewer)
            assertEquals("https://byselapuix.com/e/pfaaklvvmfcw", offered.url)
            assertEquals(
                AppError.Blocked("The player at byselapuix.com asks each viewer to pass a check on its page, which the app cannot do."),
                skipped,
            )
        }

    @Test
    fun `a video with no picture check is left to the web view`() {
        assertIs<AppError.Source>(ByseResolver.verdict("bysekoze.com", 200, BYSE_OPEN))
    }

    @Test
    fun `a video that is gone and a video kept to another site say so`() {
        assertEquals(
            AppError.NotFound("The player at bysekoze.com no longer has this video."),
            ByseResolver.verdict("bysekoze.com", 404, BYSE_GONE),
        )
        assertEquals(
            AppError.Blocked("The player at bysekoze.com shows this video only inside its own site."),
            ByseResolver.verdict("bysekoze.com", 403, BYSE_OTHER_SITE),
        )
    }

    @Test
    fun `an answer that is not the family's leaves the page to the web view`() {
        assertIs<AppError.Source>(ByseResolver.verdict("bysequvalo.com", 200, "<html>Welcome</html>"))
        assertIs<AppError.Source>(ByseResolver.verdict("bysequvalo.com", 502, ""))
    }

    @Test
    fun `the standard set opens a Byse page with this resolver`() {
        assertIs<ByseResolver>(EmbedResolvers.standard().forHost("byselapuix.com"))
        assertIs<ByseResolver>(EmbedResolvers.standard().forHost("bysequvalo.com"))
    }
}
