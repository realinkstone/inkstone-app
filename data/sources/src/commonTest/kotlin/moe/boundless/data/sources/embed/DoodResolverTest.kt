package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val DOOD_PAGE =
    """<script>function makePlay(){};${'$'}.get('/pass_md5/12345-678-90/abcdefghij', function(data){ dsplayer.src(data + makePlay()); });</script>"""

class DoodResolverTest {
    @Test
    fun `the pass link gives the file address with the token and expiry`() {
        val path = DoodResolver.passPath(DOOD_PAGE)

        assertEquals("12345-678-90/abcdefghij", path)
        assertEquals(
            "https://x.cdn.example/u5kj~ABCDEFGHIJ?token=abcdefghij&expiry=1700000000000",
            DoodResolver.streamUrl("https://x.cdn.example/u5kj~", path!!, 1_700_000_000_000, "ABCDEFGHIJ"),
        )
    }

    @Test
    fun `resolve asks the pass on the page host with the page as Referer`() =
        runTest {
            val client =
                FakeSourceHttpClient { request ->
                    if ("/pass_md5/" in
                        request.url
                    ) {
                        FakeSourceHttpClient.ok("https://x.cdn.example/u5kj~\n")
                    } else {
                        FakeSourceHttpClient.ok(DOOD_PAGE)
                    }
                }

            val stream =
                DoodResolver(now = { 1L }, filler = { "XXXXXXXXXX" })
                    .resolve(embedEntry("https://dood.wf/e/abc", "Doodstream"), embedHttp(client))
                    .found()
                    .single()

            assertEquals("https://x.cdn.example/u5kj~XXXXXXXXXX?token=abcdefghij&expiry=1", stream.url)
            assertEquals("mp4", stream.type)
            assertEquals(mapOf("Referer" to "https://dood.wf/"), stream.headers)
            assertEquals("https://dood.wf/pass_md5/12345-678-90/abcdefghij", client.requests[1].url)
            assertEquals(mapOf("Referer" to "https://dood.wf/"), client.requests[1].headers)
        }

    // Every domain of the family answers a 301 to playmogo.com now, and the pass asked on the old domain is refused.
    @Test
    fun `a pass the entry's own host refuses is asked again on the family's home and the file takes that Referer`() =
        runTest {
            val client =
                FakeSourceHttpClient { request ->
                    when {
                        request.url.startsWith("https://playmogo.com/pass_md5/") -> FakeSourceHttpClient.ok("https://x.cdn.example/u5kj~")
                        "/pass_md5/" in request.url -> FakeSourceHttpClient.ok("<html>Not Found</html>")
                        else -> FakeSourceHttpClient.ok(DOOD_PAGE)
                    }
                }

            val stream =
                DoodResolver(now = { 1L }, filler = { "XXXXXXXXXX" })
                    .resolve(embedEntry("https://doodstream.com/e/abc", "Doodstream"), embedHttp(client))
                    .found()
                    .single()

            assertEquals("https://x.cdn.example/u5kj~XXXXXXXXXX?token=abcdefghij&expiry=1", stream.url)
            assertEquals(mapOf("Referer" to "https://playmogo.com/"), stream.headers)
            assertEquals(
                listOf("https://doodstream.com/pass_md5/12345-678-90/abcdefghij", "https://playmogo.com/pass_md5/12345-678-90/abcdefghij"),
                client.requests.drop(1).map { it.url },
            )
            assertEquals(mapOf("Referer" to "https://playmogo.com/"), client.requests.last().headers)
        }

    @Test
    fun `a page on the family's home asks its pass there once`() {
        assertEquals(listOf("https://playmogo.com/"), DoodResolver.homes("https://playmogo.com/"))
        assertEquals(listOf("https://dood.wf/", "https://playmogo.com/"), DoodResolver.homes("https://dood.wf/"))
    }

    @Test
    fun `a page with no pass link is a source failure the web view may try`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok("<html>Not Found</html>") }

            val result = DoodResolver().resolve(embedEntry("https://dood.wf/e/gone"), embedHttp(client))

            assertIs<AppError.Source>(assertIs<Outcome.Failure>(result).error)
            assertNull(DoodResolver.passPath("<html></html>"))
        }
}
