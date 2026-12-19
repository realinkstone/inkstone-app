package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VidmolyResolverTest {
    private val master =
        "https://prx-12-ant-v.vmget.online/hls2/01/03054/abc123def456_n/master.m3u8?t=TOKEN&s=1762380000&e=43200&f=15216&srv=prx-12&i=0.4"
    private val thumbnails = """{file: "https://vidmoly.org/thumbs/abc123def456.vtt", kind: 'thumbnails'}"""

    // A page as Vidmoly serves it: a plain JW Player setup, `baseTracks` holding the thumbnails track.
    private fun page(
        tracks: String = thumbnails,
        sources: String = "sources: [{file: '$master'}],",
    ) = """
        <html><head><title>Watch abc123def456</title></head><body>
        <div id="vplayer"></div>
        <script src="/player/jwplayer.js"></script>
        <script type="text/javascript">
        var baseTracks = [$tracks];
        jwplayer("vplayer").setup({
          $sources
          image: "https://vidmoly.org/img/abc123def456.jpg",
          tracks: baseTracks,
          width: "100%", height: "100%"
        });
        </script></body></html>
        """.trimIndent()

    @Test
    fun `the setup source is the HLS master and a thumbnails track gives no subtitles`() {
        val found = VidmolyResolver.parse(page()).found().single()

        assertEquals(Found(master, "hls"), found)
        assertTrue(found.headers.isEmpty())
    }

    @Test
    fun `caption tracks become subtitles and thumbnails stay out`() {
        val tracks =
            listOf(
                thumbnails,
                """{file: "https://cdn.example/en.vtt", label: "English", language: "en", kind: 'captions', default: true}""",
                """{"file":"https:\/\/cdn.example\/fr.srt","label":"French","language":"FR","kind":"captions"}""",
                """{src: "//cdn.example/de.vtt", srclang: "de", kind: "captions"}""",
                """{file: "https://cdn.example/en.vtt", label: "English again", kind: 'captions'}""",
                """{label: "No file", kind: 'captions'}""",
                """{file: "javascript:alert(1)", label: "Bad", kind: 'captions'}""",
                """{file: "https://cdn.example/forced.vtt", label: "Forced", kind: 'forced'}""",
            ).joinToString(",")

        val found = VidmolyResolver.parse(page(tracks)).found().single()

        assertEquals(
            listOf(
                VideoSubtitle("https://cdn.example/en.vtt", "English", "en", "vtt"),
                VideoSubtitle("https://cdn.example/fr.srt", "French", "fr", "srt"),
                VideoSubtitle("https://cdn.example/de.vtt", "de", "de", "vtt"),
            ),
            found.subtitles,
        )
    }

    @Test
    fun `a caption with no label or language is called Subtitles`() {
        val found = VidmolyResolver.parse(page("""{file: "https://cdn.example/x.vtt", kind: 'captions'}""")).found().single()

        assertEquals(listOf(VideoSubtitle("https://cdn.example/x.vtt", "Subtitles", "", "vtt")), found.subtitles)
    }

    @Test
    fun `the source may be written with double quotes and escaped slashes`() {
        val page = page(sources = """"sources":[{"file":"https:\/\/prx-3.vmget.online\/hls2\/m.m3u8?t=1"}],""")

        assertEquals(
            "https://prx-3.vmget.online/hls2/m.m3u8?t=1",
            VidmolyResolver
                .parse(page)
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `a page without a usable source has no stream`() {
        val pages =
            listOf(
                "",
                "<html><body>File was deleted</body></html>",
                page(sources = "sources: [],"),
                page(sources = "sources: [{file: ''}],"),
                page(sources = "sources: [{file: 'javascript:alert(1)'}],"),
                page(sources = "sources: [{label: 'x'}],"),
                page(sources = "resources: [{file: '$master'}],"),
                page(sources = "sources: [{file: '$master"),
            )
        for (text in pages) {
            assertEquals(AppError.Source("Vidmoly page has no stream."), assertIs<Outcome.Failure>(VidmolyResolver.parse(text)).error)
        }
    }

    @Test
    fun `it opens vidmoly org biz and net with their subdomains only`() {
        val resolver = VidmolyResolver()

        assertEquals(listOf("vidmoly.org", "vidmoly.biz", "vidmoly.net"), VidmolyResolver.HOSTS)
        assertTrue(resolver.matches("vidmoly.org"))
        assertTrue(resolver.matches("www.vidmoly.biz"))
        assertTrue(resolver.matches("vidmoly.net"))
        assertFalse(resolver.matches("vidmoly.me"))
        assertFalse(resolver.matches("vidmoly.to"))
        assertFalse(resolver.matches("evilvidmoly.org"))
    }

    @Test
    fun `resolve fetches the page with the entry headers and labels the stream`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page()) }
            val entry = embedEntry("https://vidmoly.org/embed-abc123def456.html", "Vidmoly", mapOf("Referer" to "https://site.example/"))

            val streams = VidmolyResolver().resolve(entry, embedHttp(client)).found()

            val request = client.requests.single()
            assertEquals("https://vidmoly.org/embed-abc123def456.html", request.url)
            assertEquals(mapOf("Referer" to "https://site.example/"), request.headers)
            assertEquals("Vidmoly", streams.single().label)
            assertEquals("hls", streams.single().type)
            assertEquals(master, streams.single().url)
            assertTrue(streams.single().headers.isEmpty())
        }

    @Test
    fun `resolve passes a refused page on as the failure`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok("", status = 404) }

            val result = VidmolyResolver().resolve(embedEntry("https://vidmoly.me/embed-x.html"), embedHttp(client))

            assertEquals(AppError.Http(404, "Vidmoly answered HTTP 404."), assertIs<Outcome.Failure>(result).error)
        }

    @Test
    fun `the page host on the source's list is enough with or without the stream's`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page()) }
            val entry = embedEntry("https://vidmoly.org/embed-abc123def456.html", "Vidmoly")
            val open =
                ResolvingEmbedStreams(EmbedResolvers.standard(), client, policyFor("vidmoly.org", "*.vmget.online"), InMemoryErrorLog())
            val shut = ResolvingEmbedStreams(EmbedResolvers.standard(), client, policyFor("vidmoly.org"), InMemoryErrorLog())

            val streams = assertIs<EmbedResult.Streams>(open.resolve("ext", entry)).streams.single()
            // The stream's host is the player's to name: the page's host on the list is enough.
            val unlisted = assertIs<EmbedResult.Streams>(shut.resolve("ext", entry)).streams.single()

            assertEquals(master, streams.url)
            assertEquals("Vidmoly", streams.server)
            assertEquals(streams.url, unlisted.url)
        }
}
