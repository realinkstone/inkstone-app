package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StreamWishResolverTest {
    @Test
    fun `the highest numbered link comes first and the next is a backup`() {
        val found = StreamWishResolver.parse(vidHidePage(VIDHIDE_PACKED_TWO_LINKS), "https://swdyu.com/")

        assertEquals("https://Zz99.acek-cdn.com/hls4/01/00001/abc123_n/master.m3u8?t=U&s=2", found.first().url)
        assertEquals(listOf(null, "backup"), found.map { it.quality })
        assertTrue(found.all { it.headers == mapOf("Referer" to "https://swdyu.com/") })
    }

    @Test
    fun `the captions of the setup go with every server`() {
        val found = StreamWishResolver.parse(vidHidePage(VIDHIDE_LIVE_TRACKS), "https://swdyu.com/")

        assertEquals(2, found.size)
        assertTrue(found.all { stream -> stream.subtitles.map { it.language } == listOf("ind", "tha") })
    }

    @Test
    fun `a relative hls4 is made absolute on the page host`() {
        val page = """<script>var links={"hls4":"\/stream\/abc\/master.m3u8?t=1","hls2":"https:\/\/x.cdn.example\/m.m3u8"};</script>"""

        assertEquals("https://swdyu.com/stream/abc/master.m3u8?t=1", StreamWishResolver.parse(page, "https://swdyu.com/").first().url)
    }

    @Test
    fun `an older file setup is read`() {
        val page = """<script>jwplayer("vplayer").setup({sources:[{file:"https://cdn.example/hls/v/master.m3u8?e=1"}]});</script>"""

        assertEquals("https://cdn.example/hls/v/master.m3u8?e=1", StreamWishResolver.parse(page, "https://streamwish.to/").single().url)
    }

    @Test
    fun `a page with no link gives nothing`() {
        assertTrue(StreamWishResolver.parse("<html>Video not found</html>", "https://streamwish.to/").isEmpty())
    }

    @Test
    fun `resolve labels the stream and keeps its Referer`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(vidHidePage(VIDHIDE_PACKED_SHORT)) }

            val stream =
                StreamWishResolver().resolve(embedEntry("https://playerwish.com/e/abc", "StreamWish"), embedHttp(client)).found().single()

            assertEquals("StreamWish", stream.label)
            assertEquals("hls", stream.type)
            assertEquals("https://playerwish.com/", stream.headers["Referer"])
        }
}
