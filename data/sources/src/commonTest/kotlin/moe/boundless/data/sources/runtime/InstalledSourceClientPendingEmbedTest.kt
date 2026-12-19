package moe.boundless.data.sources.runtime

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.VideoFailureKind
import moe.boundless.core.model.SkipSpan
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.webview.EmbedSniffer
import moe.boundless.core.webview.SniffFailure
import moe.boundless.core.webview.SniffRequest
import moe.boundless.core.webview.SniffResult
import moe.boundless.core.webview.SniffedMedia
import moe.boundless.data.sources.embed.DAILYMOTION_METADATA
import moe.boundless.data.sources.embed.EmbedEntry
import moe.boundless.data.sources.embed.EmbedHttp
import moe.boundless.data.sources.embed.EmbedOpener
import moe.boundless.data.sources.embed.EmbedResolver
import moe.boundless.data.sources.embed.EmbedResolvers
import moe.boundless.data.sources.embed.ResolvingEmbedStreams
import moe.boundless.data.sources.embed.SniffingEmbedOpener
import moe.boundless.data.sources.embed.policyFor
import moe.boundless.data.sources.failure.VideoFailures
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.http.SourceRequest
import moe.boundless.data.sources.http.SourceResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Player pages with no resolver in `getVideos` (kept as pending streams) and `openEmbed` through the client. The resolved case,
 * the skipped case and the host checks are in [InstalledSourceClientEmbedTest].
 */
class InstalledSourceClientPendingEmbedTest {
    private val lmanime = arrayOf("lmanime.com", "*.lmanime.com", "dailymotion.com", "*.dailymotion.com", "cdn.example")
    private val dmUrl = "https://geo.dailymotion.com/player/xyz12.html?video=xbtfi56"

    private class Rig(
        scope: TestScope,
        json: String,
        policy: FakeHostPolicy,
        resolvers: EmbedResolvers = EmbedResolvers.standard(),
        clearance: StreamClearance = StreamClearance.None,
        answer: suspend (SniffRequest) -> SniffResult = { SniffResult.Failed(SniffFailure.NoStream) },
        handler: suspend (SourceRequest) -> Outcome<SourceResponse> = { FakeSourceHttpClient.ok("", status = 404) },
    ) {
        val h = ClientHarness(scope, respond = { _, _ -> resolved(json) })
        val http = FakeSourceHttpClient(handler)
        val requests = mutableListOf<SniffRequest>()
        private val streams = ResolvingEmbedStreams(resolvers, http, policy, h.log)
        private val sniffer =
            object : EmbedSniffer {
                override suspend fun sniff(request: SniffRequest): SniffResult {
                    requests += request
                    return answer(request)
                }
            }
        val client =
            InstalledSourceClient(
                h.engine,
                "Ext Source",
                h.cache,
                h.log,
                h.background,
                clearance = clearance,
                embeds = streams,
                opener = SniffingEmbedOpener(streams, sniffer, policy, { "Device/1.0" }, h.log, FakeClock()),
            )

        suspend fun streams(): List<VideoStream> = client.videos("show", "ep-1").value()

        val warnings get() = h.log.entries.filter { it.level == LogLevel.Warning }
    }

    private fun TestScope.rig(
        json: String,
        policy: FakeHostPolicy = policyFor(*lmanime, "player.example", "other.example", "*.player.example"),
        resolvers: EmbedResolvers = EmbedResolvers.standard(),
        clearance: StreamClearance = StreamClearance.None,
        handler: suspend (SourceRequest) -> Outcome<SourceResponse> = { FakeSourceHttpClient.ok("", status = 404) },
        sniff: suspend (SniffRequest) -> SniffResult = { SniffResult.Failed(SniffFailure.NoStream) },
    ) = Rig(this, json, policy, resolvers, clearance, sniff, handler)

    private fun embed(
        url: String,
        quality: String,
        extra: String = "",
    ) = """{"type":"embed","url":"$url","quality":"$quality"$extra}"""

    private fun plain(url: String) = """{"url":"$url","quality":"Direct"}"""

    // Pending streams in the list.

    @Test
    fun `a player page with no resolver is kept as a pending stream when the source may reach it`() =
        runTest {
            val extra =
                ""","server":"Mirror 2","headers":{"Referer":"https://lmanime.com/ep-1"},""" +
                    """"subtitles":[{"url":"https://cdn.example/en.vtt","label":"English","language":"en"}],""" +
                    """"intro":{"start":1000,"end":91000},"outro":{"start":1300000,"end":1400000}"""
            val r = rig("[" + embed("https://player.example/e/abc", "HD", extra) + "]")

            val stream = r.streams().single()

            assertEquals(
                VideoStream(
                    url = "https://player.example/e/abc",
                    label = "HD",
                    headers = mapOf("Referer" to "https://lmanime.com/ep-1"),
                    subtitles = listOf(VideoSubtitle("https://cdn.example/en.vtt", "English", "en")),
                    intro = SkipSpan(1.0, 91.0),
                    outro = SkipSpan(1300.0, 1400.0),
                    type = "embed",
                    server = "Mirror 2",
                ),
                stream,
            )
            assertTrue(stream.isPendingEmbed)
            assertTrue(r.http.requests.isEmpty())
            assertEquals(emptyList(), r.warnings)
        }

    @Test
    fun `a scheme relative page is kept as an https address`() =
        runTest {
            val r = rig("""[{"type":"embed","url":"//player.example/e/1","quality":"x"}]""")

            assertEquals("https://player.example/e/1", r.streams().single().url)
        }

    @Test
    fun `resolved streams stay first and pending ones follow in the order given`() =
        runTest {
            val json =
                "[" + embed("https://player.example/e/1", "P1") + "," + plain("https://cdn.example/a.m3u8") + "," +
                    embed(dmUrl, "DM") + "," + embed("https://other.example/e/2", "P2") + "," + plain("https://cdn.example/b.mp4") +
                    "]"
            val r =
                rig(json, handler = { request ->
                    FakeSourceHttpClient.ok(
                        if ("player/metadata" in
                            request.url
                        ) {
                            DAILYMOTION_METADATA
                        } else {
                            ""
                        },
                    )
                })

            val streams = r.streams()

            assertEquals(listOf("Direct", "DM", "Direct", "P1", "P2"), streams.map { it.label })
            assertEquals(listOf(false, false, false, true, true), streams.map { it.isPendingEmbed })
        }

    @Test
    fun `a page listed twice is kept once in its first place`() =
        runTest {
            val json =
                "[" + embed("https://player.example/e/1", "First") + "," + embed("https://other.example/e/2", "Other") + "," +
                    embed("https://player.example/e/1", "Again") + "]"
            val r = rig(json)

            assertEquals(listOf("First", "Other"), r.streams().map { it.label })
        }

    @Test
    fun `pages that differ only in their query are different pages`() =
        runTest {
            val json = "[" + embed("https://player.example/e/1?s=a", "A") + "," + embed("https://player.example/e/1?s=b", "B") + "]"
            val r = rig(json)

            assertEquals(listOf("A", "B"), r.streams().map { it.label })
        }

    @Test
    fun `a page on the denylist is skipped with the no resolver warning`() =
        runTest {
            val r =
                rig(
                    "[" + embed("https://short.icu/abc", "Ads") + "," + embed("https://player.example/e/1", "P1") + "]",
                    policyFor("short.icu", "player.example"),
                )

            assertEquals(listOf("P1"), r.streams().map { it.label })
            val warning = r.warnings.single()
            assertTrue("Embed short.icu: no resolver" in warning.message, warning.message)
            assertEquals("ext", warning.source)
        }

    @Test
    fun `a page on a host the source does not list is skipped not kept`() =
        runTest {
            val r = rig("[" + plain("https://cdn.example/a.m3u8") + "," + embed("https://unlisted.example/e/1", "X") + "]")

            assertEquals(listOf("https://cdn.example/a.m3u8"), r.streams().map { it.url })
            assertTrue("Embed unlisted.example: no resolver" in r.warnings.single().message)
        }

    @Test
    fun `when every page was skipped the call still fails with No resolver for the host`() =
        runTest {
            val r = rig("[" + embed("https://short.icu/abc", "Ads") + "," + embed("https://unlisted.example/1", "X") + "]")

            val error = r.client.videos("show", "ep-1").error()

            assertEquals(AppError.Source("No resolver for short.icu and unlisted.example"), error)
        }

    @Test
    fun `a pending stream keeps the call from failing when everything else was skipped`() =
        runTest {
            val r = rig("[" + embed("https://short.icu/abc", "Ads") + "," + embed("https://player.example/e/1", "P1") + "]")

            assertEquals(listOf("P1"), r.streams().map { it.label })
            assertEquals(1, r.warnings.size)
        }

    private fun resolverFinding(
        host: String,
        answer: Outcome<List<VideoStream>>,
    ) = EmbedResolvers(
        listOf(
            object : EmbedResolver {
                override val name = "Known"
                override val hosts = listOf(host)

                override suspend fun resolve(
                    entry: EmbedEntry,
                    http: EmbedHttp,
                ): Outcome<List<VideoStream>> = answer
            },
        ),
    )

    @Test
    fun `a host with a resolver that found nothing is skipped never turned into a pending stream`() =
        runTest {
            val r =
                rig(
                    "[" + embed("https://known.example/e/1", "K") + "]",
                    FakeHostPolicy(),
                    resolverFinding("known.example", Outcome.Success(emptyList())),
                )

            assertEquals(AppError.Source("Known found no stream."), r.client.videos("show", "ep-1").error())
            assertEquals("Extension \"ext\".getVideos: Embed known.example: Known found no stream.", r.warnings.single().message)
        }

    @Test
    fun `a host with a resolver that failed is skipped beside a pending stream`() =
        runTest {
            val broken = resolverFinding("known.example", Outcome.Failure(AppError.Source("Known could not be read.")))
            val r =
                rig(
                    "[" + embed("https://known.example/e/1", "K") + "," + embed("https://player.example/e/1", "P1") + "]",
                    FakeHostPolicy(),
                    broken,
                )

            assertEquals(listOf("P1"), r.streams().map { it.label })
            assertTrue("Embed known.example: Known could not be read." in r.warnings.single().message)
        }

    // openEmbed.

    @Test
    fun `a pending stream from the list opens into the streams the page asks for`() =
        runTest {
            val r =
                rig(
                    "[" + plain("https://cdn.example/a.m3u8") + "," + embed("https://player.example/e/1", "P1", ""","server":"Mirror"""") +
                        "]",
                ) {
                    SniffResult.Found(listOf(SniffedMedia("https://media.example/p1/master.m3u8", "application/x-mpegURL")))
                }
            val listed = r.streams()
            assertEquals(2, listed.size)

            val opened = r.client.openEmbed(listed.last()).value()

            assertEquals(listOf("https://media.example/p1/master.m3u8"), opened.map { it.url })
            assertEquals("P1", opened.single().label)
            assertEquals("Mirror", opened.single().server)
            assertEquals("hls", opened.single().type)
            assertFalse(opened.single().isPendingEmbed)
            assertEquals("https://player.example/e/1", r.requests.single().pageUrl)
        }

    @Test
    fun `a stream that is not pending is not a player page`() =
        runTest {
            val r = rig("[]")

            val error = r.client.openEmbed(VideoStream("https://cdn.example/a.m3u8", "Direct", type = "hls")).error()

            assertEquals(AppError.InvalidInput("This stream is not a player page."), error)
            assertTrue(r.requests.isEmpty())
        }

    @Test
    fun `the viewer's mark is on the sniffer's call`() =
        runTest {
            var marked = false
            val r =
                rig("[]") {
                    marked = currentCoroutineContext()[ViewerInitiated.Key] != null
                    SniffResult.Found(listOf(SniffedMedia("https://media.example/a.mp4")))
                }

            r.client.openEmbed(VideoStream("https://player.example/e/1", "P1", type = "embed")).value()

            assertTrue(marked)
        }

    @Test
    fun `a security check on the page is a challenge the viewer can finish`() =
        runTest {
            val r = rig("[]") { SniffResult.Failed(SniffFailure.NeedsCheck("https://player.example")) }

            val error = r.client.openEmbed(VideoStream("https://player.example/e/1", "P1", type = "embed")).error()

            assertEquals(AppError.Challenge("https://player.example", "Could not get past player.example's Cloudflare check."), error)
            val shown = VideoFailures(policyFor("player.example")).classify("ext", error)
            assertEquals(VideoFailureKind.Challenge, shown.kind)
        }

    @Test
    fun `the saved clearance is applied to the streams that were found`() =
        runTest {
            val clearance = StreamClearance { _, stream -> stream.copy(headers = stream.headers + ("X-Cleared" to "yes")) }
            val r = rig("[]", clearance = clearance) { SniffResult.Found(listOf(SniffedMedia("https://media.example/a.mp4"))) }

            val stream =
                r.client
                    .openEmbed(VideoStream("https://player.example/e/1", "P1", type = "embed"))
                    .value()
                    .single()

            assertEquals("yes", stream.headers["X-Cleared"])
            assertEquals("https://player.example/e/1", stream.headers["Referer"])
        }

    @Test
    fun `a client built without an opener cannot open a page`() =
        runTest {
            val h = ClientHarness(this)

            val error = h.client.openEmbed(VideoStream("https://player.example/e/1", "P1", type = "embed")).error()

            assertEquals(AppError.Source("This device cannot open that player."), error)
        }

    @Test
    fun `a renewed client opens the page with the new engine`() =
        runTest {
            val first = ClientHarness(this)
            val seen = mutableListOf<String>()
            val second =
                InstalledSourceClient(
                    first.engine,
                    "Ext Source",
                    first.cache,
                    first.log,
                    first.background,
                    opener =
                        EmbedOpener { _, pending ->
                            seen += pending.url
                            Outcome.Success(listOf(VideoStream("https://media.example/a.mp4", pending.label)))
                        },
                )
            val renewing = RenewingSourceClient(first.client, closed = { true }, renewed = { Outcome.Success(second) })

            val opened = renewing.openEmbed(VideoStream("https://player.example/e/1", "P1", type = "embed")).value()

            assertEquals(listOf("https://media.example/a.mp4"), opened.map { it.url })
            assertEquals(listOf("https://player.example/e/1"), seen)
        }
}
