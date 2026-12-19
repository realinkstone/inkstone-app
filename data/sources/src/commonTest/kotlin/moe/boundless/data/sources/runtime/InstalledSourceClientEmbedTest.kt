package moe.boundless.data.sources.runtime

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.VideoFailureKind
import moe.boundless.core.model.SkipSpan
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.embed.DAILYMOTION_METADATA
import moe.boundless.data.sources.embed.EmbedEntry
import moe.boundless.data.sources.embed.EmbedHttp
import moe.boundless.data.sources.embed.EmbedResolver
import moe.boundless.data.sources.embed.EmbedResolvers
import moe.boundless.data.sources.embed.MP4UPLOAD_PAGE
import moe.boundless.data.sources.embed.RUMBLE_REPLY
import moe.boundless.data.sources.embed.ResolvingEmbedStreams
import moe.boundless.data.sources.embed.policyFor
import moe.boundless.data.sources.failure.VideoFailures
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.http.SourceRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `getVideos` entries of `type: 'embed'` through the client: replaced in order, skipped with a warning, host checked. */
class InstalledSourceClientEmbedTest {
    private val lmanime = arrayOf("lmanime.com", "*.lmanime.com", "dailymotion.com", "*.dailymotion.com", "cdn.example")
    private val dmUrl = "https://geo.dailymotion.com/player/xyz12.html?video=xbtfi56"
    private val dmMaster = "https://cdndirector.dailymotion.com/cdn/manifest/video/xbtfi56.m3u8?sec=TOKEN&dmTs=567914&dmV1st=ABC"
    private val mp4Page = "https://www.mp4upload.com/embed-cfdxfgf2r8hz.html"
    private val mp4File = "https://a4.mp4upload.com:183/d/xkx2ovvvz3b4quuolcsbsncelf3riciy/video.mp4"

    private fun answer(request: SourceRequest): Outcome<moe.boundless.data.sources.http.SourceResponse> =
        when {
            "player/metadata" in request.url -> FakeSourceHttpClient.ok(DAILYMOTION_METADATA)
            "mp4upload.com/embed" in request.url -> FakeSourceHttpClient.ok(MP4UPLOAD_PAGE)
            "embedJS" in request.url -> FakeSourceHttpClient.ok(RUMBLE_REPLY)
            else -> FakeSourceHttpClient.ok("", status = 404)
        }

    private class Rig(
        scope: TestScope,
        json: String,
        val http: FakeSourceHttpClient,
        policy: FakeHostPolicy,
        resolvers: EmbedResolvers = EmbedResolvers.standard(),
    ) {
        val h = ClientHarness(scope, respond = { _, _ -> resolved(json) })
        val log: InMemoryErrorLog = h.log
        val client =
            InstalledSourceClient(
                h.engine,
                "Ext Source",
                h.cache,
                h.log,
                h.background,
                embeds = ResolvingEmbedStreams(resolvers, http, policy, h.log),
            )

        suspend fun streams(): List<VideoStream> = client.videos("show", "ep-1").value()

        suspend fun failure(): AppError = client.videos("show", "ep-1").error()

        val warnings get() = log.entries.filter { it.level == LogLevel.Warning }
    }

    private fun TestScope.rig(
        json: String,
        policy: FakeHostPolicy = policyFor(*lmanime, "*.mp4upload.com", "mp4upload.com", "rumble.com", "ok.ru"),
        resolvers: EmbedResolvers = EmbedResolvers.standard(),
        handler: suspend (SourceRequest) -> Outcome<moe.boundless.data.sources.http.SourceResponse> = ::answer,
    ) = Rig(this, json, FakeSourceHttpClient(handler), policy, resolvers)

    private fun embed(
        url: String,
        quality: String,
        extra: String = "",
    ) = """{"type":"embed","url":"$url","quality":"$quality"$extra}"""

    @Test
    fun `each embed is replaced by its streams in order and other entries pass through`() =
        runTest {
            val json =
                "[" +
                    """{"url":"https://cdn.example/a.m3u8","quality":"Direct","type":"hls"},""" +
                    embed(dmUrl, "Hardsub English", ""","server":" Mirror 1 ","headers":{"Referer":"https://lmanime.com/ep"}""") + "," +
                    """{"url":"https://cdn.example/b.mp4","quality":"Direct 2"},""" +
                    embed(mp4Page, "mp4upload", ""","headers":{"Referer":"https://lmanime.com/ep"}""") +
                    "]"
            val r = rig(json)

            val streams = r.streams()

            assertEquals(listOf("https://cdn.example/a.m3u8", dmMaster, "https://cdn.example/b.mp4", mp4File), streams.map { it.url })
            assertEquals(listOf("Direct", "Hardsub English", "Direct 2", "mp4upload"), streams.map { it.label })
            assertEquals(listOf("hls", "hls", null, "mp4"), streams.map { it.type })
            assertEquals(
                mapOf("Referer" to "https://www.dailymotion.com/", "Origin" to "https://www.dailymotion.com"),
                streams[1].headers,
            )
            assertEquals(mapOf("Referer" to "https://www.mp4upload.com/"), streams[3].headers)
            assertEquals(
                mapOf("Referer" to "https://lmanime.com/ep"),
                r.http.requests
                    .last()
                    .headers,
            )
            assertEquals(emptyList(), r.warnings)
        }

    @Test
    fun `a list without embeds is untouched and makes no request`() =
        runTest {
            val json =
                """[{"url":"https://cdn.example/a.m3u8","quality":"Direct","type":"hls",""" +
                    """"headers":{"Referer":"https://site.example/"}}]"""
            val policy = FakeHostPolicy()
            val r = rig(json, policy)

            val streams = r.streams()

            assertEquals(
                VideoStream("https://cdn.example/a.m3u8", "Direct", mapOf("Referer" to "https://site.example/"), type = "hls"),
                streams.single(),
            )
            assertTrue(r.http.requests.isEmpty())
            assertTrue(policy.asked.isEmpty())
        }

    @Test
    fun `the entry's subtitles and skip spans stay on the streams it resolves to`() =
        runTest {
            val extra =
                ""","subtitles":[{"url":"https://cdn.example/en.vtt","label":"English","language":"en"}],""" +
                    """"intro":{"start":1000,"end":91000},"outro":{"start":1300000,"end":1400000}"""
            val r = rig("[" + embed(dmUrl, "DM", extra) + "]")

            val stream = r.streams().single()

            assertEquals("English", stream.subtitles.first().label)
            assertEquals(VideoSubtitle("https://cdn.example/en.vtt", "English", "en"), stream.subtitles.first())
            assertEquals(3, stream.subtitles.size)
            assertEquals(SkipSpan(1.0, 91.0), stream.intro)
            assertEquals(SkipSpan(1300.0, 1400.0), stream.outro)
        }

    @Test
    fun `server is trimmed blank or absent is null and an embed keeps its own or takes the resolver's name`() =
        runTest {
            val json =
                "[" +
                    """{"url":"https://cdn.example/1.m3u8","server":"  Alpha  "},""" +
                    """{"url":"https://cdn.example/2.m3u8","server":"   "},""" +
                    """{"url":"https://cdn.example/3.m3u8"},""" +
                    embed(dmUrl, "DM", ""","server":"Mirror 1"""") + "," +
                    embed(mp4Page, "mp4", "") + "," +
                    embed("https://rumble.com/embed/v7hugv2/", "Rumble", ""","server":"  """") +
                    "]"
            val r = rig(json)

            val streams = r.streams()

            assertEquals(listOf("Alpha", null, null, "Mirror 1", "mp4upload", "Rumble"), streams.map { it.server })
        }

    @Test
    fun `an embed with no resolver is skipped with one warning and the rest play`() =
        runTest {
            val plain = """{"url":"https://cdn.example/a.m3u8","quality":"Direct"}"""
            val r = rig("[$plain," + embed("https://player.example.org/e/1", "Other") + "]")

            val streams = r.streams()

            assertEquals(listOf("https://cdn.example/a.m3u8"), streams.map { it.url })
            val warning = r.warnings.single()
            assertEquals("ext", warning.source)
            assertTrue("Embed player.example.org: no resolver" in warning.message, warning.message)
            assertTrue(r.http.requests.isEmpty())
        }

    @Test
    fun `when every entry was skipped the call fails with No resolver for the host`() =
        runTest {
            // A host on the page denylist is never kept as a pending stream.
            val r = rig("[" + embed("https://short.icu/e/1", "Other") + "]", policyFor("short.icu"))

            val error = r.failure()

            assertEquals(AppError.Source("No resolver for short.icu"), error)
            val failure = VideoFailures(policyFor("short.icu")).classify("ext", error)
            assertEquals(VideoFailureKind.Source, failure.kind)
            assertEquals("No resolver for short.icu", failure.message)
            assertEquals(1, r.warnings.size)
        }

    @Test
    fun `a host nothing opens is reported as having no resolver even when it is not on the source's hosts`() =
        runTest {
            val r = rig("[" + embed("https://player.example.org/e/1", "Other") + "]", policyFor("lmanime.com"))

            assertEquals(AppError.Source("No resolver for player.example.org"), r.failure())
        }

    @Test
    fun `several hosts with no resolver are named together`() =
        runTest {
            val json =
                "[" + embed("https://a.example.org/1", "A") + "," + embed("https://b.example.org/1", "B") + "," +
                    embed("https://a.example.org/2", "A2") +
                    "]"
            // None of the hosts is on the source's list, so none is kept as a pending stream.
            val r = rig(json, policyFor("lmanime.com"))

            assertEquals(AppError.Source("No resolver for a.example.org and b.example.org"), r.failure())
            assertEquals(3, r.warnings.size)
        }

    @Test
    fun `an embed page off the source's hosts is refused before any request`() =
        runTest {
            val r = rig("[" + embed(dmUrl, "DM") + "]", policyFor("lmanime.com"))

            val error = r.failure()

            assertEquals(AppError.Blocked("Host \"geo.dailymotion.com\" is not on this source's allowed hosts list."), error)
            assertTrue(r.http.requests.isEmpty())
            assertTrue("Embed geo.dailymotion.com:" in r.warnings.single().message)
            val shown = VideoFailures(null).classify("ext", error)
            assertEquals(VideoFailureKind.Blocked, shown.kind)
            assertEquals("geo.dailymotion.com", shown.host)
        }

    @Test
    fun `a request host the source did not list is refused too`() =
        runTest {
            // The player page is listed but the metadata call goes to www.dailymotion.com.
            val r = rig("[" + embed(dmUrl, "DM") + "]", policyFor("geo.dailymotion.com", "cdndirector.dailymotion.com"))

            val error = r.failure()

            assertEquals(AppError.Blocked("Host \"www.dailymotion.com\" is not on this source's allowed hosts list."), error)
            assertTrue(r.http.requests.isEmpty())
        }

    @Test
    fun `a stream host need not be on the list since the player page names it`() =
        runTest {
            // The pages and the metadata call are listed; neither stream host is (a player's CDN rotates domains).
            val policy = policyFor("geo.dailymotion.com", "www.dailymotion.com", "www.mp4upload.com")
            val r = rig("[" + embed(dmUrl, "DM") + "," + embed(mp4Page, "mp4") + "]", policy)

            val streams = r.streams()

            assertEquals(listOf(dmMaster, mp4File), streams.map { it.url })
            assertTrue(":183" in streams.last().url)
            assertTrue(r.warnings.isEmpty())
        }

    @Test
    fun `a stream on this device or its network is dropped and the others stay`() =
        runTest {
            val r =
                rig("[" + embed(dmUrl, "DM") + "," + embed(mp4Page, "mp4") + "]") { request ->
                    if ("player/metadata" in request.url) {
                        FakeSourceHttpClient.ok(
                            DAILYMOTION_METADATA.replace("https://cdndirector.dailymotion.com/", "http://192.168.1.10/"),
                        )
                    } else {
                        answer(request)
                    }
                }

            val streams = r.streams()

            assertEquals(listOf(mp4File), streams.map { it.url })
            val warning = r.warnings.single()
            assertTrue("192.168.1.10" in warning.message, warning.message)
            assertEquals("ext", warning.source)
        }

    @Test
    fun `when the only stream is not a public address the call is blocked`() =
        runTest {
            for (address in listOf("http://127.0.0.1:8080/", "https://localhost/", "https://router.local/", "http://[::1]/")) {
                val r =
                    rig("[" + embed(dmUrl, "DM") + "]") { request ->
                        FakeSourceHttpClient.ok(DAILYMOTION_METADATA.replace("https://cdndirector.dailymotion.com/", address))
                    }

                assertIs<AppError.Blocked>(r.failure(), address)
            }
        }

    @Test
    fun `a security check on the embed fails the call as a challenge the viewer can finish`() =
        runTest {
            val r =
                rig("[" + embed(dmUrl, "DM") + "]") {
                    Outcome.Failure(
                        AppError.Challenge("https://www.dailymotion.com", "Could not get past www.dailymotion.com's Cloudflare check."),
                    )
                }

            val error = r.failure()

            assertEquals(
                AppError.Challenge("https://www.dailymotion.com", "Could not get past www.dailymotion.com's Cloudflare check."),
                error,
            )
            val shown = VideoFailures(policyFor(*lmanime)).classify("ext", error)
            assertEquals(VideoFailureKind.Challenge, shown.kind)
            assertEquals(listOf("https://www.dailymotion.com"), shown.challengeOrigins)
        }

    @Test
    fun `a network failure is reported as one when nothing else plays`() =
        runTest {
            val r =
                rig("[" + embed(dmUrl, "DM") + "," + embed("https://short.icu/e/1", "Other") + "]", FakeHostPolicy()) {
                    FakeSourceHttpClient.unreachable("Could not reach www.dailymotion.com.")
                }

            assertEquals(AppError.Network("Could not reach www.dailymotion.com."), r.failure())
        }

    @Test
    fun `an embed that fails does not take the others down`() =
        runTest {
            val r =
                rig("[" + embed(dmUrl, "DM") + "," + embed(mp4Page, "mp4") + "]") { request ->
                    if ("player/metadata" in request.url) FakeSourceHttpClient.ok("{}", status = 500) else answer(request)
                }

            assertEquals(listOf(mp4File), r.streams().map { it.url })
            assertTrue("Embed geo.dailymotion.com: Dailymotion answered HTTP 500." in r.warnings.single().message)
        }

    @Test
    fun `a stream that two embeds lead to or the list already has is listed once`() =
        runTest {
            val other = "https://www.dailymotion.com/embed/video/xbtfi56"
            val json =
                "[" + """{"url":"$mp4File","quality":"Direct mp4upload"},""" + embed(dmUrl, "DM") + "," + embed(other, "DM again") + "," +
                    embed(mp4Page, "mp4") +
                    "]"
            val r = rig(json)

            val streams = r.streams()

            assertEquals(listOf(mp4File, dmMaster), streams.map { it.url })
            assertEquals(listOf("Direct mp4upload", "DM"), streams.map { it.label })
        }

    @Test
    fun `the viewer's mark is on the embed requests`() =
        runTest {
            var marked = false
            val r =
                rig("[" + embed(dmUrl, "DM") + "]") { request ->
                    marked = currentCoroutineContext()[ViewerInitiated.Key] != null
                    answer(request)
                }

            r.streams()

            assertTrue(marked)
        }

    @Test
    fun `a scheme relative address is made https`() =
        runTest {
            val json = """[{"type":"embed","url":"//ok.ru/videoembed/16975416003111","quality":"OK"}]"""
            val r = rig(json) { FakeSourceHttpClient.ok("<html></html>") }

            r.failure()

            assertEquals(
                "https://ok.ru/videoembed/16975416003111",
                r.http.requests
                    .single()
                    .url,
            )
        }

    @Test
    fun `an embed entry without an address is dropped like any other entry`() =
        runTest {
            val r = rig("""[{"type":"embed","quality":"x"},{"type":"embed","url":"  "},{"url":"https://cdn.example/a.m3u8"}]""")

            assertEquals(listOf("https://cdn.example/a.m3u8"), r.streams().map { it.url })
            assertEquals(emptyList(), r.warnings)
        }

    @Test
    fun `an address that is not a web address is skipped`() =
        runTest {
            val r = rig("""[{"type":"embed","url":"ftp://example.com/a","quality":"x"}]""", FakeHostPolicy())

            assertEquals(AppError.Source("The embed address is not a web address."), r.failure())
        }

    @Test
    fun `a resolver that throws is a skipped embed not a crashed call`() =
        runTest {
            val broken =
                object : EmbedResolver {
                    override val name = "Broken"
                    override val hosts = listOf("broken.example")

                    override suspend fun resolve(
                        entry: EmbedEntry,
                        http: EmbedHttp,
                    ): Outcome<List<VideoStream>> = error("boom")
                }
            val r = rig("[" + embed("https://broken.example/e/1", "B") + "]", FakeHostPolicy(), EmbedResolvers(listOf(broken)))

            assertEquals(AppError.Source("Broken could not be read: boom"), r.failure())
        }

    @Test
    fun `a resolver that finds nothing is a skipped embed`() =
        runTest {
            val empty =
                object : EmbedResolver {
                    override val name = "Empty"
                    override val hosts = listOf("empty.example")

                    override suspend fun resolve(
                        entry: EmbedEntry,
                        http: EmbedHttp,
                    ): Outcome<List<VideoStream>> = Outcome.Success(emptyList())
                }
            val r = rig("[" + embed("https://empty.example/e/1", "E") + "]", FakeHostPolicy(), EmbedResolvers(listOf(empty)))

            assertEquals(AppError.Source("Empty found no stream."), r.failure())
            assertEquals("Extension \"ext\".getVideos: Embed empty.example: Empty found no stream.", r.warnings.single().message)
        }

    @Test
    fun `the first resolver whose host matches is used`() =
        runTest {
            fun named(
                label: String,
                host: String,
            ) = object : EmbedResolver {
                override val name = label
                override val hosts = listOf(host)

                override suspend fun resolve(
                    entry: EmbedEntry,
                    http: EmbedHttp,
                ): Outcome<List<VideoStream>> = Outcome.Success(listOf(VideoStream("https://cdn.example/$label.m3u8", entry.label)))
            }
            val r =
                rig(
                    "[" + embed("https://x.example/e/1", "E") + "]",
                    FakeHostPolicy(),
                    EmbedResolvers(listOf(named("one", "x.example"), named("two", "x.example"))),
                )

            assertEquals(listOf("https://cdn.example/one.m3u8"), r.streams().map { it.url })
        }

    @Test
    fun `embeds are opened side by side but listed in the order the source gave`() =
        runTest {
            val r =
                rig(
                    "[" + embed(dmUrl, "DM") + "," + embed(mp4Page, "mp4") + "," + embed("https://rumble.com/embed/v7hugv2/", "Rumble") +
                        "]",
                ) { request ->
                    if ("player/metadata" in request.url) delay(5_000)
                    answer(request)
                }

            val streams = r.streams()

            assertEquals(listOf("DM", "mp4", "Rumble"), streams.map { it.label })
            assertEquals(3, r.http.requests.size)
        }

    @Test
    fun `a client built without embeds skips them as having no resolver`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("[" + embed(dmUrl, "DM") + "]") })

            val error = h.client.videos("show", "ep-1").error()

            assertEquals(AppError.Source("No resolver for geo.dailymotion.com"), error)
            assertNull(h.log.entries.firstOrNull { it.level == LogLevel.Error })
            assertIs<AppError.Source>(error)
        }
}
