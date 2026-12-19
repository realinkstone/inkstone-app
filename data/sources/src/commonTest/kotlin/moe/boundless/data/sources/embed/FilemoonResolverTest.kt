package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class FilemoonResolverTest {
    private val master = "https://Ab12Cd34.acek-cdn.com/hls2/01/00001/abc123_n/master.m3u8?t=TOKEN&s=1&e=129600&f=1"

    @Test
    fun `a packed links object gives the HLS master with the page as Origin and Referer`() {
        val found = FilemoonResolver.parse(vidHidePage(VIDHIDE_PACKED_SHORT), "https://filemoon.sx/")

        assertEquals(Found(master, "hls", mapOf("Origin" to "https://filemoon.sx", "Referer" to "https://filemoon.sx/")), found)
    }

    @Test
    fun `a plain file setup is read too`() {
        val page =
            """<script>jwplayer("vplayer").setup({sources:[{file:""" +
                """"https:\/\/be2.cdn.example\/hls2\/01\/x\/master.m3u8?t=A&s=1"}]});</script>"""

        assertEquals("https://be2.cdn.example/hls2/01/x/master.m3u8?t=A&s=1", FilemoonResolver.parse(page, "https://filemoon.to/")?.url)
    }

    @Test
    fun `a page with only an iframe is followed once with the page as Referer`() =
        runTest {
            val client =
                FakeSourceHttpClient { request ->
                    if (request.url == "https://filemoon.sx/e/abc") {
                        FakeSourceHttpClient.ok("""<iframe src="https://filemoon.to/e/abc/xyz" frameborder="0"></iframe>""")
                    } else {
                        FakeSourceHttpClient.ok(vidHidePage(VIDHIDE_PACKED_SHORT))
                    }
                }

            val stream = FilemoonResolver().resolve(embedEntry("https://filemoon.sx/e/abc", "Filemoon"), embedHttp(client)).found().single()

            assertEquals(master, stream.url)
            assertEquals("https://filemoon.to/e/abc/xyz", client.requests[1].url)
            assertEquals(mapOf("Referer" to "https://filemoon.sx/"), client.requests[1].headers)
            assertEquals("https://filemoon.to/", stream.headers["Referer"])
        }

    @Test
    fun `a page with no stream is a source failure the web view may try`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok("<html>File was deleted</html>") }

            val result = FilemoonResolver().resolve(embedEntry("https://filemoon.sx/e/gone"), embedHttp(client))

            assertIs<AppError.Source>(assertIs<Outcome.Failure>(result).error)
        }
}
