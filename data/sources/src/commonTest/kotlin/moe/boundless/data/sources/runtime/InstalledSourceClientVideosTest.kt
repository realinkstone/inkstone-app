package moe.boundless.data.sources.runtime

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SkipSpan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** `getVideos` through the client: streams, headers, subtitles and skip spans, on a fake engine. */
class InstalledSourceClientVideosTest {
    @Test
    fun `a stream carries its headers subtitles and skip spans`() =
        runTest {
            val json =
                """[{"url":"https://cdn.example/a.m3u8","quality":"Sub 1080p","headers":{"Referer":"https://site.example/"},""" +
                    """"subtitles":[{"url":"https://cdn.example/en.vtt","label":"English","language":"en","format":"ASS"}],""" +
                    """"intro":{"start":10000,"end":95500},"outro":{"start":1300000,"end":1300000},""" +
                    """"audio":[{"url":"https://cdn.example/ja.m4a","label":"Japanese","language":"ja"},{"url":"nope"}],"type":"HLS"},""" +
                    """{"url":"not a web address"}]"""
            val h = ClientHarness(this, respond = { _, _ -> resolved(json) })

            val result = h.client.videos("show", "ep-1")

            assertEquals(
                "getVideos",
                h.engine.calls
                    .single()
                    .first,
            )
            val streams = assertIs<Outcome.Success<*>>(result).value as List<*>
            assertEquals(1, streams.size)
            val stream = streams.single() as moe.boundless.core.model.VideoStream
            assertEquals("Sub 1080p", stream.label)
            assertEquals(mapOf("Referer" to "https://site.example/"), stream.headers)
            assertEquals("English", stream.subtitles.single().label)
            assertEquals("ass", stream.subtitles.single().format)
            assertEquals(SkipSpan(10.0, 95.5), stream.intro)
            assertTrue(stream.outro == null)
            assertEquals("Japanese", stream.audio.single().label)
            assertEquals("hls", stream.type)
        }

    @Test
    fun `an hlsKey of 32 hex characters is kept lower cased and anything else is dropped`() =
        runTest {
            val json =
                """[{"url":"https://cdn.example/a.m3u8","type":"hls","hlsKey":" 00112233445566778899AABBCCDDEEFF "},""" +
                    """{"url":"https://cdn.example/b.m3u8","hlsKey":"not hex at all, and not sixteen bytes"},""" +
                    """{"url":"https://cdn.example/c.m3u8","hlsKey":"00112233445566778899aabbccddee"},""" +
                    """{"url":"https://cdn.example/d.m3u8","hlsKey":123},{"url":"https://cdn.example/e.m3u8"}]"""
            val h = ClientHarness(this, respond = { _, _ -> resolved(json) })

            val streams = h.client.videos("show", "ep-1").value()

            assertEquals(listOf("00112233445566778899aabbccddeeff", null, null, null, null), streams.map { it.hlsKey })
        }

    @Test
    fun `each stream passes through the clearance of its source`() =
        runTest {
            val json = """[{"url":"https://vixsrc.to/playlist/1","quality":"Auto","headers":{"Referer":"https://vixsrc.to/"}}]"""
            val h = ClientHarness(this, respond = { _, _ -> resolved(json) })
            val seen = mutableListOf<String>()
            val client =
                InstalledSourceClient(
                    h.engine,
                    "Ext Source",
                    h.cache,
                    h.log,
                    h.background,
                    clearance =
                        StreamClearance { sourceId, stream ->
                            seen += sourceId
                            stream.copy(headers = stream.headers + ("Cookie" to "cf_clearance=x"))
                        },
                )

            val stream = client.videos("show", "ep-1").value().single()

            assertEquals(listOf("ext"), seen)
            assertEquals(mapOf("Referer" to "https://vixsrc.to/", "Cookie" to "cf_clearance=x"), stream.headers)
        }

    @Test
    fun `a failed call is not cleared`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> failed("HydraHD failed") })
            var cleared = false
            val client =
                InstalledSourceClient(
                    h.engine,
                    "Ext Source",
                    h.cache,
                    h.log,
                    h.background,
                    clearance =
                        StreamClearance { _, stream ->
                            cleared = true
                            stream
                        },
                )

            client.videos("show", "ep-1")

            assertEquals(false, cleared)
        }

    @Test
    fun `getVideos is the viewer's call and getChapters is not`() =
        runTest {
            val marked = mutableMapOf<String, Boolean>()
            val h =
                ClientHarness(
                    this,
                    respond = { method, _ ->
                        marked[method] = currentCoroutineContext()[ViewerInitiated.Key] != null
                        resolved("[]")
                    },
                )

            h.client.videos("show", "ep-1")
            h.client.chapters("show")

            assertEquals(mapOf("getVideos" to true, "getChapters" to false), marked)
        }
}
