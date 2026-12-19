package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VidHideResolverTest {
    private val master = "https://Ab12Cd34.acek-cdn.com/hls2/01/00001/abc123_n/master.m3u8?t=TOKEN&s=1&e=129600&f=1"
    private val origin = "https://morencius.com/"
    private val referer = mapOf("Referer" to origin)

    @Test
    fun `the unpacked links object gives the HLS master`() {
        for (script in listOf(VIDHIDE_PACKED_SHORT, VIDHIDE_PACKED_LONG)) {
            val found = VidHideResolver.parse(vidHidePage(script), origin).found().single()

            assertEquals(Found(master, "hls", headers = referer), found)
        }
    }

    @Test
    fun `every link is a stream the highest numbered first the next a backup`() {
        val found = VidHideResolver.parse(vidHidePage(VIDHIDE_PACKED_TWO_LINKS), origin).found()

        assertEquals(
            listOf(
                "https://Zz99.acek-cdn.com/hls4/01/00001/abc123_n/master.m3u8?t=U&s=2",
                "https://Ab12Cd34.acek-cdn.com/hls2/01/00001/abc123_n/master.m3u8?t=T&s=1",
            ),
            found.map { it.url },
        )
        assertEquals(listOf(null, "backup"), found.map { it.quality })
        assertTrue(found.all { it.type == "hls" && it.headers == referer })
    }

    @Test
    fun `the live page shape gives both servers with the captions thumbnails left out`() {
        val found = VidHideResolver.parse(vidHidePage(VIDHIDE_LIVE_TRACKS), origin).found()

        assertEquals(
            listOf(
                "https://a1.streamnovexa.xyz/srv/hls3/01/08803/abc_o/master.txt",
                "https://a1.dramiyos-cdn.com/hls2/01/08803/abc_o/master.m3u8?t=T",
            ),
            found.map { it.url },
        )
        for (stream in found) {
            assertEquals(
                listOf(
                    VideoSubtitle("https://s.dramiyos-cdn.com/vtt/01/08803/abc_ind.vtt", "Indonesian", "ind", "vtt"),
                    VideoSubtitle("https://s.dramiyos-cdn.com/vtt/01/08803/abc_tha.vtt", "Thai", "tha", "vtt"),
                ),
                stream.subtitles,
            )
        }
    }

    @Test
    fun `a path link is on the page host`() {
        val page = """<script>var links={"hls4":"\/stream\/abc\/master.m3u8?t=1"};</script>"""

        assertEquals(
            "https://morencius.com/stream/abc/master.m3u8?t=1",
            VidHideResolver
                .parse(page, origin)
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `a links object in plain script is read too`() {
        val page =
            """<script>var links={"hls3":"https:\/\/x.acek-cdn.com\/hls3\/m.m3u8?t=1",""" +
                """"hls2":"https://y.acek-cdn.com/m.m3u8"};</script>"""

        assertEquals(
            listOf("https://x.acek-cdn.com/hls3/m.m3u8?t=1", "https://y.acek-cdn.com/m.m3u8"),
            VidHideResolver.parse(page, origin).found().map { it.url },
        )
    }

    @Test
    fun `a page without the script shape has no stream`() {
        for (page in listOf(
            "",
            "<html>File not found</html>",
            vidHidePage("var player = 1;"),
            """<script>var links={"mp4":"https://a/b.mp4"}</script>""",
        )) {
            val failure = assertIs<Outcome.Failure>(VidHideResolver.parse(page, origin))

            assertEquals(AppError.Source("VidHide page has no stream link."), failure.error)
        }
    }

    @Test
    fun `a link that is not a web address is ignored`() {
        val page = """<script>var links={"hls2":"javascript:alert(1)","hls1":"//cdn.example/m.m3u8"}</script>"""

        assertEquals(
            "https://cdn.example/m.m3u8",
            VidHideResolver
                .parse(page, origin)
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `it opens the family hosts and their subdomains only`() {
        val resolver = VidHideResolver()

        assertTrue(resolver.matches("morencius.com"))
        assertTrue(resolver.matches("www.vidhide.com"))
        assertTrue(resolver.matches("earnvids.com"))
        assertFalse(resolver.matches("evilmorencius.com"))
        assertFalse(resolver.matches("bysekoze.com"))
    }

    @Test
    fun `resolve fetches the page with the entry headers and labels the stream`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(vidHidePage(VIDHIDE_PACKED_SHORT)) }
            val entry = embedEntry("https://morencius.com/embed/abc123", "Hardsub", mapOf("Referer" to "https://site.example/"))

            val streams = VidHideResolver().resolve(entry, embedHttp(client)).found()

            val request = client.requests.single()
            assertEquals("https://morencius.com/embed/abc123", request.url)
            assertEquals(mapOf("Referer" to "https://site.example/"), request.headers)
            assertEquals("GET", request.method)
            assertEquals("Hardsub", streams.single().label)
            assertEquals("hls", streams.single().type)
            assertEquals(referer, streams.single().headers)
        }
}
