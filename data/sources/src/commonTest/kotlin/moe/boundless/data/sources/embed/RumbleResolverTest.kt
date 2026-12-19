package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RumbleResolverTest {
    @Test
    fun `the id comes from an embed address or a watch page`() {
        assertEquals("v7hugv2", RumbleResolver.videoId("https://rumble.com/embed/v7hugv2/"))
        assertEquals("v7hugv2", RumbleResolver.videoId("https://rumble.com/embed/v7hugv2/?pub=4"))
        assertEquals("v7hugv2", RumbleResolver.videoId("https://rumble.com/v7hugv2-sw248-ms-1080p.html"))
        assertNull(RumbleResolver.videoId("https://rumble.com/"))
        assertEquals("https://rumble.com/embedJS/u3/?request=video&ver=2&v=v7hugv2", RumbleResolver.apiUrl("v7hugv2"))
    }

    @Test
    fun `the HLS master is used and the tar files never are`() {
        val found = RumbleResolver.parse(RUMBLE_REPLY).found().single()

        assertEquals("https://rumble.com/hls-vod/2xPVnUiE-PE/playlist.m3u8", found.url)
        assertEquals("hls", found.type)
        assertTrue(found.headers.isEmpty())
    }

    @Test
    fun `captions become subtitles by path or url`() {
        val found = RumbleResolver.parse(RUMBLE_REPLY).found().single()

        assertEquals(
            listOf(
                VideoSubtitle("https://hugh.cdn.rumble.cloud/video/a/b.ND04jb.vtt", "Thai", "th", "vtt"),
                VideoSubtitle("https://hugh.cdn.rumble.cloud/video/a/b.B26xqc.vtt", "Spanish", "es", "vtt"),
            ),
            found.subtitles,
        )
    }

    @Test
    fun `a reply with only the archives has no stream`() {
        // What a phone user agent is answered with: the qualities as tar files and no hls.
        val json = """{"ua":{"480":["https://hugh.cdn.rumble.cloud/video/a/b.caa.tar",0,{"bitrate":1059},[]]},"u":"x.tar"}"""

        val failure = assertIs<Outcome.Failure>(RumbleResolver.parse(json))

        assertEquals(AppError.Source("Rumble has no HLS stream for this video."), failure.error)
    }

    @Test
    fun `a tar behind another hls key is not taken`() {
        val json = """{"ua":{"hls":{"720":{"url":"https://x.example/a.tar?r=1"}}}}"""

        assertIs<Outcome.Failure>(RumbleResolver.parse(json))
    }

    @Test
    fun `a video Rumble does not know answers false`() {
        val failure = assertIs<Outcome.Failure>(RumbleResolver.parse("false"))

        assertEquals(AppError.Source("Rumble does not have this video."), failure.error)
        assertIs<Outcome.Failure>(RumbleResolver.parse(""))
        assertIs<Outcome.Failure>(RumbleResolver.parse("<html>Just a moment</html>"))
    }

    @Test
    fun `captions as an empty list are fine`() {
        val json = """{"ua":{"hls":{"auto":{"url":"https://rumble.com/hls-vod/x/playlist.m3u8"}}},"cc":[]}"""

        assertEquals(
            emptyList(),
            RumbleResolver
                .parse(json)
                .found()
                .single()
                .subtitles,
        )
    }

    @Test
    fun `resolve sends a plain user agent not a browser one`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(RUMBLE_REPLY) }
            val entry = embedEntry("https://rumble.com/embed/v7hugv2/", "Rumble 1080p")

            val streams = RumbleResolver().resolve(entry, embedHttp(client)).found()

            val request = client.requests.single()
            assertEquals("https://rumble.com/embedJS/u3/?request=video&ver=2&v=v7hugv2", request.url)
            assertEquals("Boundless/1.0", request.headers["User-Agent"])
            assertTrue(request.headers["User-Agent"]!!.none { it == '(' })
            assertEquals("Rumble 1080p", streams.single().label)
            assertEquals("hls", streams.single().type)
            assertEquals(2, streams.single().subtitles.size)
        }
}
