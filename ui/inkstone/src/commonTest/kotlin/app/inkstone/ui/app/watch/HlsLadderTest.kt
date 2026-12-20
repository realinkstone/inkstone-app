package app.inkstone.ui.app.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HlsLadderTest {
    private val master =
        """
        #EXTM3U
        #EXT-X-VERSION:6
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="English",DEFAULT=YES,URI="audio/en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="aac"
        360/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2800000,AVERAGE-BANDWIDTH=2400000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
        720/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2600000,RESOLUTION=1280x720
        720b/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
        1080/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=16000000,RESOLUTION=3840x2160
        2160/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS="mp4a.40.2"
        audio-only.m3u8
        """.trimIndent()

    @Test
    fun `reads one rung per size, largest first, the best bitrate of each`() {
        val rungs = HlsLadder.parse(master)
        assertEquals(listOf(2160, 1080, 720, 360), rungs.map { it.tier })
        assertEquals(2_800_000L, rungs.first { it.tier == 720 }.bandwidth)
        assertEquals(listOf("4K", "1080p", "720p", "360p"), HlsLadder.tracks(rungs).map { it.label })
    }

    @Test
    fun `a portrait stream is named by its short side`() {
        val rungs =
            HlsLadder.parse(
                "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1080x1920\na\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=720x1280\nb",
            )
        assertEquals(listOf("1080p", "720p"), HlsLadder.tracks(rungs).map { it.label })
        assertEquals(1920, HlsLadder.rung(rungs, "q:1080")?.height)
    }

    @Test
    fun `a single size, a media playlist or a page offers nothing to choose`() {
        assertEquals(emptyList(), HlsLadder.tracks(HlsLadder.parse("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1280x720\na")))
        assertEquals(emptyList(), HlsLadder.parse("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nseg1.ts"))
        assertEquals(emptyList(), HlsLadder.parse("<html>not a playlist</html>"))
    }

    @Test
    fun `auto and an unknown id pick no rung`() {
        val rungs = HlsLadder.parse(master)
        assertNull(HlsLadder.rung(rungs, null))
        assertNull(HlsLadder.rung(rungs, "q:480"))
        assertEquals(1920, HlsLadder.rung(rungs, "q:1080")?.width)
    }
}
