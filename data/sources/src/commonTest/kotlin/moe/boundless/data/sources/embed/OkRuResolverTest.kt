package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** OK.ru on fixtures shaped like the live page of 2026-11-18. */
class OkRuResolverTest {
    @Test
    fun `the id comes from every address shape`() {
        assertEquals("16975416003111", OkRuResolver.videoId("https://ok.ru/videoembed/16975416003111?nochat=1"))
        assertEquals("16975416003111", OkRuResolver.videoId("https://m.ok.ru/videoembed/16975416003111"))
        assertEquals("16975416003111", OkRuResolver.videoId("https://ok.ru/video/16975416003111"))
        assertNull(OkRuResolver.videoId("https://ok.ru/"))
        assertEquals("https://ok.ru/videoembed/1", OkRuResolver.embedUrl("1"))
    }

    @Test
    fun `an HLS manifest wins over the files`() {
        val found = OkRuResolver.parse(okRuPage(OKRU_METADATA_HLS)).found().single()

        assertEquals(Found("https://vd2.okcdn.ru/video.m3u8?id=1&sig=z", "hls", headers = AGENT_HEADER), found)
    }

    @Test
    fun `the best file is chosen by name when there is no manifest`() {
        val found = OkRuResolver.parse(okRuPage(OKRU_METADATA_FILES)).found().single()

        assertEquals(Found("https://vd1.okcdn.ru/?type=3&sig=c", "mp4", headers = AGENT_HEADER, quality = "720p"), found)
    }

    @Test
    fun `every name ranks in its order and an unknown one is last`() {
        fun best(vararg names: String): Found {
            val files = names.joinToString(",") { """{"name":"$it","url":"https://vd.example/$it"}""" }
            return OkRuResolver.parse(okRuPage("""{"videos":[$files]}""")).found().single()
        }

        assertEquals("144p", best("mobile").quality)
        assertEquals("1080p", best("hd", "full", "sd").quality)
        assertEquals("2160p", best("quad", "ultra", "full").quality)
        assertEquals("1440p", best("quad", "low", "lowest").quality)
        assertEquals("https://vd.example/hd", best("weird", "hd").url)
        assertEquals("weird", best("weird").quality)
    }

    @Test
    fun `the other manifest keys are read from the metadata or from flashvars`() {
        for (key in listOf("hlsMasterPlaylistUrl", "hlsManifestUrl", "ondemandHls")) {
            val page = okRuPage("""{"$key":"https://vd.example/$key.m3u8?a=1&amp;b=2","videos":[]}""")

            assertEquals(
                "https://vd.example/$key.m3u8?a=1&b=2",
                OkRuResolver
                    .parse(page)
                    .found()
                    .single()
                    .url,
            )
        }
        val outside = okRuPage("""{"videos":[]}""", flashvarsExtra = ""","hlsManifestUrl":"//vd.example/m.m3u8"""")
        assertEquals(
            "https://vd.example/m.m3u8",
            OkRuResolver
                .parse(outside)
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `metadata that is already an object is read`() {
        val options = """{"flashvars":{"metadata":{"videos":[{"name":"sd","url":"https://vd.example/a"}]}}}"""
        val page = """<div data-options='${options.replace("'", "&#39;")}'></div>"""

        assertEquals(
            "480p",
            OkRuResolver
                .parse(page)
                .found()
                .single()
                .quality,
        )
    }

    @Test
    fun `html entities in the attribute are decoded`() {
        val page = okRuPage("""{"videos":[{"name":"hd","url":"https://vd.example/?a=1&b=2"}]}""")

        assertTrue("&quot;" in page)
        assertEquals(
            "https://vd.example/?a=1&b=2",
            OkRuResolver
                .parse(page)
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `a page without the data fails with a sentence never a crash`() {
        val cases =
            mapOf(
                "" to "OK.ru page has no player data.",
                "<html>Video has been blocked</html>" to "OK.ru page has no player data.",
                """<div data-options="{&quot;flashvars&quot;:{}}"></div>""" to "OK.ru page has no video data.",
                """<div data-options="not json"></div>""" to "OK.ru page has no player data.",
                okRuPage("""{"videos":[]}""") to "OK.ru has no stream for this video.",
                okRuPage("""{"videos":[{"name":"hd"},{"url":"x"},7]}""") to "OK.ru has no stream for this video.",
                okRuPage("not json") to "OK.ru page has no video data.",
            )
        for ((page, message) in cases) {
            assertEquals(AppError.Source(message), assertIs<Outcome.Failure>(OkRuResolver.parse(page), page).error)
        }
    }

    @Test
    fun `resolve fetches the embed page of the id whatever host the entry named`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(okRuPage(OKRU_METADATA_HLS)) }
            val entry =
                embedEntry("https://m.ok.ru/videoembed/16975416003111?nochat=1", "OK.ru", mapOf("Referer" to "https://site.example/"))

            val streams = OkRuResolver().resolve(entry, embedHttp(client)).found()

            assertEquals("https://ok.ru/videoembed/16975416003111", client.requests.single().url)
            assertEquals(mapOf("Referer" to "https://site.example/") + AGENT_HEADER, client.requests.single().headers)
            assertEquals("OK.ru", streams.single().label)
            assertEquals("hls", streams.single().type)
            assertEquals(AGENT_HEADER, streams.single().headers)
        }

    @Test
    fun `the page is read as the agent the streams carry over the entry's own`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(okRuPage(OKRU_METADATA_FILES)) }
            val entry = embedEntry("https://ok.ru/videoembed/1", "OK.ru", mapOf("user-agent" to "Other/1"))

            val streams = OkRuResolver().resolve(entry, embedHttp(client)).found()

            assertEquals(AGENT_HEADER, client.requests.single().headers)
            assertEquals(AGENT_HEADER, streams.single().headers)
            assertTrue("Safari/" in OkRuResolver.AGENT && "Macintosh" in OkRuResolver.AGENT)
        }

    @Test
    fun `a file stream is labelled with its resolution`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(okRuPage(OKRU_METADATA_FILES)) }

            val streams = OkRuResolver().resolve(embedEntry("https://ok.ru/videoembed/1", "OK.ru"), embedHttp(client)).found()

            assertEquals("OK.ru 720p", streams.single().label)
            assertEquals("mp4", streams.single().type)
        }
}

private val AGENT_HEADER = mapOf("User-Agent" to OkRuResolver.AGENT)
