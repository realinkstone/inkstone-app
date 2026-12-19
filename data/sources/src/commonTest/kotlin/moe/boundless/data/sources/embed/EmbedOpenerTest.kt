package moe.boundless.data.sources.embed

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.VideoFailureKind
import moe.boundless.core.model.SkipSpan
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.EmbedSniffer
import moe.boundless.core.webview.SniffFailure
import moe.boundless.core.webview.SniffRequest
import moe.boundless.core.webview.SniffResult
import moe.boundless.core.webview.SniffedMedia
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.failure.VideoFailures
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.http.SourceRequest
import moe.boundless.data.sources.http.SourceResponse
import moe.boundless.data.sources.webview.challenge.ChallengedPages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** A sniffer a test scripts. [answer] runs for each request; the clock moves [took] before it reports. */
private class FakeSniffer(
    private val clock: FakeClock,
) : EmbedSniffer {
    val requests = mutableListOf<SniffRequest>()
    var took = 0L
    var answer: suspend (SniffRequest) -> SniffResult = { SniffResult.Failed(SniffFailure.NoStream) }

    override suspend fun sniff(request: SniffRequest): SniffResult {
        requests += request
        val result = answer(request)
        clock.advance(took.milliseconds)
        return result
    }
}

private class OpenerRig(
    val policy: FakeHostPolicy = policyFor("player.example", "*.player.example", "lmanime.com"),
    resolvers: EmbedResolvers = EmbedResolvers.standard(),
    handler: suspend (SourceRequest) -> Outcome<SourceResponse> = { FakeSourceHttpClient.ok("", status = 404) },
    agent: suspend (String) -> String = { "Device/1.0" },
    retry: SniffRetry? = null,
    val pages: ChallengedPages? = null,
) {
    val clock = FakeClock()
    val log = InMemoryErrorLog()
    val http = FakeSourceHttpClient(handler)
    val sniffer = FakeSniffer(clock)
    val opener =
        SniffingEmbedOpener(
            ResolvingEmbedStreams(resolvers, http, policy, log, challengedPages = pages),
            sniffer,
            policy,
            agent,
            log,
            clock,
            retry,
            pages,
        )

    val warnings get() = log.entries.filter { it.level == LogLevel.Warning }

    suspend fun open(pending: VideoStream) = opener.open("ext", pending)

    fun finds(vararg media: SniffedMedia) {
        sniffer.answer = { SniffResult.Found(media.toList()) }
    }

    fun fails(reason: SniffFailure) {
        sniffer.answer = { SniffResult.Failed(reason) }
    }
}

private fun pending(
    url: String = "https://player.example/e/abc",
    label: String = "Player 1",
    server: String? = "Mirror",
    headers: Map<String, String> = mapOf("Referer" to "https://lmanime.com/ep-1"),
) = VideoStream(url = url, label = label, headers = headers, type = VideoStream.EMBED_TYPE, server = server)

private fun hls(name: String = "master") = SniffedMedia("https://cdn.example/v/$name.m3u8", "application/vnd.apple.mpegurl")

private fun <T> Outcome<T>.streams(): T = assertIs<Outcome.Success<T>>(this).value

private fun Outcome<*>.failure(): AppError = assertIs<Outcome.Failure>(this).error

@OptIn(ExperimentalCoroutinesApi::class)
class EmbedOpenerTest {
    // A page only the viewer can open.

    @Test
    fun `a page that needs the viewer is shown to them for its own long time and no resolver is asked`() =
        runTest {
            val rig = OpenerRig(policy = policyFor("byselapuix.com"))
            rig.finds(hls())
            val page = pending(url = "https://byselapuix.com/e/pfaaklvvmfcw", label = "Byse").copy(type = VideoStream.VIEWER_EMBED_TYPE)

            val stream = rig.open(page).streams().single()

            val asked = rig.sniffer.requests.single()
            assertTrue(asked.assisted)
            assertEquals(SniffRequest.ASSISTED_TIMEOUT_MILLIS, asked.timeoutMillis)
            assertEquals("https://byselapuix.com/e/pfaaklvvmfcw", asked.pageUrl)
            assertEquals("https://lmanime.com/ep-1", asked.referer)
            assertTrue(rig.http.requests.isEmpty())
            assertEquals("https://cdn.example/v/master.m3u8", stream.url)
            assertEquals("Byse", stream.label)
        }

    @Test
    fun `a page opened unseen is never an assisted run`() =
        runTest {
            val rig = OpenerRig()
            rig.finds(hls())

            rig.open(pending())

            val asked = rig.sniffer.requests.single()
            assertFalse(asked.assisted)
            assertEquals(SniffRequest.DEFAULT_TIMEOUT_MILLIS, asked.timeoutMillis)
        }

    // Found.

    @Test
    fun `the first accepted media becomes a stream with the page's label server and headers`() =
        runTest {
            val r = OpenerRig()
            r.finds(hls())

            val stream = r.open(pending()).streams().single()

            assertEquals("https://cdn.example/v/master.m3u8", stream.url)
            assertEquals("Player 1", stream.label)
            assertEquals("Mirror", stream.server)
            assertEquals("hls", stream.type)
            assertEquals(
                mapOf("Referer" to "https://player.example/e/abc", "Origin" to "https://player.example", "User-Agent" to "Device/1.0"),
                stream.headers,
            )
            assertEquals(emptyList(), r.warnings)
        }

    @Test
    fun `at most three streams are kept first request first without repeats`() =
        runTest {
            val r = OpenerRig()
            r.finds(
                hls("a"),
                hls("a"),
                SniffedMedia("https://cdn.example/v/b.mp4", "video/mp4"),
                hls("c"),
                SniffedMedia("https://cdn.example/v/d.mpd"),
                hls("e"),
            )

            val streams = r.open(pending()).streams()

            assertEquals(
                listOf("https://cdn.example/v/a.m3u8", "https://cdn.example/v/b.mp4", "https://cdn.example/v/c.m3u8"),
                streams.map { it.url },
            )
            assertEquals(listOf("hls", "mp4", "hls"), streams.map { it.type })
        }

    @Test
    fun `media the guards refuse is skipped and the next accepted one is used`() =
        runTest {
            val r = OpenerRig()
            r.finds(
                SniffedMedia("https://ads.doubleclick.net/ad.mp4", "video/mp4"),
                SniffedMedia("blob:https://player.example/1-2"),
                SniffedMedia("https://cdn.example/seg/1.ts", "video/mp2t"),
                SniffedMedia("https://cdn.example/poster.jpg", "image/jpeg"),
                hls(),
            )

            assertEquals(listOf("https://cdn.example/v/master.m3u8"), r.open(pending()).streams().map { it.url })
        }

    @Test
    fun `when no media is accepted the page gave no stream`() =
        runTest {
            val r = OpenerRig()
            r.finds(SniffedMedia("https://ads.doubleclick.net/ad.mp4", "video/mp4"), SniffedMedia("data:video/mp4;base64,AAAA"))

            val error = r.open(pending()).failure()

            assertEquals(AppError.Source("The player at player.example gave no stream."), error)
            assertEquals(1, r.warnings.size)
        }

    @Test
    fun `a cookie the page holds for the media host goes on the stream`() =
        runTest {
            val r = OpenerRig()
            r.finds(SniffedMedia("https://cdn.example/v/master.m3u8", null, "sid=1; k=2"))

            val stream = r.open(pending()).streams().single()

            assertEquals("sid=1; k=2", stream.headers["Cookie"])
        }

    @Test
    fun `a file a frame of another site asked for goes on the stream with that frame's origin`() =
        runTest {
            val r = OpenerRig()
            r.finds(SniffedMedia("https://cdn.example/pl/1", "application/vnd.apple.mpegurl", null, "https://frame.example/embed/9?va=t"))

            val stream = r.open(pending()).streams().single()

            assertEquals("https://frame.example/", stream.headers["Referer"])
            assertEquals("https://frame.example", stream.headers["Origin"])
        }

    @Test
    fun `the pending stream's subtitles and skip spans stay on the streams`() =
        runTest {
            val r = OpenerRig()
            r.finds(hls())
            val subtitle = VideoSubtitle("https://cdn.example/en.vtt", "English", "en")
            val page = pending().copy(subtitles = listOf(subtitle), intro = SkipSpan(1.0, 90.0), outro = SkipSpan(1300.0, 1400.0))

            val stream = r.open(page).streams().single()

            assertEquals(listOf(subtitle), stream.subtitles)
            assertEquals(SkipSpan(1.0, 90.0), stream.intro)
            assertEquals(SkipSpan(1300.0, 1400.0), stream.outro)
        }

    @Test
    fun `a stream whose type nothing names has a null type`() =
        runTest {
            val r = OpenerRig()
            r.finds(SniffedMedia("https://cdn.example/stream/1", "video/webm"))

            assertNull(
                r
                    .open(pending())
                    .streams()
                    .single()
                    .type,
            )
        }

    // The request the sniffer gets.

    @Test
    fun `the sniffer is asked with the page its referer the agent the default time and the source's hosts`() =
        runTest {
            val r = OpenerRig(agent = { origin -> "Agent for $origin" })
            r.finds(hls())

            r.open(pending(url = "https://player.example/e/abc?k=1"))

            assertEquals(
                SniffRequest(
                    pageUrl = "https://player.example/e/abc?k=1",
                    referer = "https://lmanime.com/ep-1",
                    userAgent = "Agent for https://player.example",
                    timeoutMillis = 15_000,
                    allowedHosts = setOf("player.example", "*.player.example", "lmanime.com"),
                ),
                r.sniffer.requests.single(),
            )
        }

    @Test
    fun `the referer is read ignoring the case of its name and is null when absent or blank`() =
        runTest {
            val r = OpenerRig()
            r.finds(hls())

            r.open(pending(headers = mapOf("referer" to "https://lmanime.com/x")))
            r.open(pending(headers = emptyMap()))
            r.open(pending(headers = mapOf("Referer" to "  ")))

            assertEquals(listOf("https://lmanime.com/x", null, null), r.sniffer.requests.map { it.referer })
        }

    @Test
    fun `a source with no hosts listed sends an empty set which allows every host`() =
        runTest {
            val r = OpenerRig(policy = FakeHostPolicy())
            r.finds(hls())

            r.open(pending())

            assertEquals(
                emptySet(),
                r.sniffer.requests
                    .single()
                    .allowedHosts,
            )
        }

    // Failures.

    @Test
    fun `a timeout is a plain sentence and one warning with the host the path the reason and the seconds`() =
        runTest {
            val r = OpenerRig()
            r.fails(SniffFailure.Timeout)
            r.sniffer.took = 15_000

            val error = r.open(pending(url = "https://player.example/e/abc?token=SECRET#x")).failure()

            assertEquals(AppError.Source("The player at player.example did not give a stream in time."), error)
            val warning = r.warnings.single()
            assertEquals("ext", warning.source)
            assertEquals("Extension \"ext\".openEmbed: player.example/e/abc: Timeout after 15.0s", warning.message)
        }

    @Test
    fun `each failure kind has its own sentence`() =
        runTest {
            val expected =
                mapOf(
                    SniffFailure.NoStream to "The player at player.example gave no stream.",
                    SniffFailure.Blocked to "The player at player.example was blocked.",
                    SniffFailure.Unsupported to "This device cannot open that player.",
                    SniffFailure.Cancelled to "Opening the player at player.example was cancelled.",
                )
            expected.forEach { (reason, sentence) ->
                val r = OpenerRig()
                r.fails(reason)

                assertEquals(AppError.Source(sentence), r.open(pending()).failure(), reason.toString())
                assertEquals(1, r.warnings.size, reason.toString())
            }
        }

    @Test
    fun `the warning names the reason and the time`() =
        runTest {
            val r = OpenerRig()
            r.fails(SniffFailure.NoStream)
            r.sniffer.took = 3_450

            r.open(pending())

            assertEquals("Extension \"ext\".openEmbed: player.example/e/abc: NoStream after 3.4s", r.warnings.single().message)
        }

    @Test
    fun `no sentence or warning holds a query string a fragment or credentials`() =
        runTest {
            val url = "https://user:pw@player.example:8443/e/abc?token=SECRET&id=7#frag-SECRET"
            listOf(
                SniffFailure.Timeout,
                SniffFailure.NoStream,
                SniffFailure.Blocked,
                SniffFailure.Unsupported,
                SniffFailure.Cancelled,
                SniffFailure.NeedsCheck("https://player.example:8443"),
            ).forEach { reason ->
                val r = OpenerRig()
                r.fails(reason)

                val error = r.open(pending(url = url)).failure()

                val texts = listOf(error.message) + r.log.entries.map { it.message }
                texts.forEach { text ->
                    assertFalse("SECRET" in text || "token" in text || "pw" in text || "?" in text, text)
                }
            }
        }

    @Test
    fun `a security check is a challenge the viewer can finish`() =
        runTest {
            val r = OpenerRig()
            r.fails(SniffFailure.NeedsCheck("https://player.example"))

            val error = r.open(pending()).failure()

            assertEquals(AppError.Challenge("https://player.example", "Could not get past player.example's Cloudflare check."), error)
            assertEquals("Extension \"ext\".openEmbed: player.example/e/abc: NeedsCheck after 0.0s", r.warnings.single().message)
            val shown = VideoFailures(r.policy).classify("ext", error)
            assertEquals(VideoFailureKind.Challenge, shown.kind)
            assertEquals(listOf("https://player.example"), shown.challengeOrigins)
        }

    @Test
    fun `the origin of a check is the one the policy returns`() =
        runTest {
            val r = OpenerRig()
            r.fails(SniffFailure.NeedsCheck("HTTPS://Sub.Player.Example/path?x=1"))

            val error = r.open(pending()).failure()

            assertEquals("https://sub.player.example", assertIs<AppError.Challenge>(error).origin)
        }

    // A check that guards only the player page is not shown at the site's root: the page is noted for the Verify button.

    @Test
    fun `a security check notes the page it was met at without its query or credentials`() =
        runTest {
            val pages = ChallengedPages()
            val r = OpenerRig(pages = pages)
            r.fails(SniffFailure.NeedsCheck("https://player.example"))

            r.open(pending(url = "https://user:pw@player.example/e/abc?token=SECRET#frag")).failure()

            assertEquals("https://player.example/e/abc", pages.pageFor("ext", "https://player.example"))
        }

    @Test
    fun `a check met after a redirect is noted under the origin of the check`() =
        runTest {
            val pages = ChallengedPages()
            val r = OpenerRig(pages = pages)
            r.fails(SniffFailure.NeedsCheck("https://sub.player.example"))

            r.open(pending(url = "https://player.example/e/abc")).failure()

            assertEquals("https://player.example/e/abc", pages.pageFor("ext", "https://sub.player.example"))
            assertNull(pages.pageFor("ext", "https://player.example"))
        }

    @Test
    fun `a check at a host the source may not reach notes no page`() =
        runTest {
            val pages = ChallengedPages()
            val r = OpenerRig(pages = pages)
            r.fails(SniffFailure.NeedsCheck("https://evil.example"))

            r.open(pending()).failure()

            assertNull(pages.pageFor("ext", "https://evil.example"))
            assertNull(pages.pageFor("ext", "https://player.example"))
        }

    @Test
    fun `an end that is not a check notes no page`() =
        runTest {
            val pages = ChallengedPages()
            val r = OpenerRig(pages = pages)
            r.fails(SniffFailure.NoStream)

            r.open(pending()).failure()

            assertNull(pages.pageFor("ext", "https://player.example"))
        }

    @Test
    fun `a check at a host the source may not reach is a plain failure not a challenge`() =
        runTest {
            val r = OpenerRig()
            r.fails(SniffFailure.NeedsCheck("https://evil.example"))

            val error = r.open(pending()).failure()

            assertEquals(AppError.Source("The player at player.example is showing a security check."), error)
        }

    @Test
    fun `the plain sentences are told as a source failure and never as a network one`() =
        runTest {
            val failures = VideoFailures(OpenerRig().policy)
            listOf(SniffFailure.Timeout, SniffFailure.NoStream, SniffFailure.Blocked, SniffFailure.Unsupported, SniffFailure.Cancelled)
                .forEach { reason ->
                    val r = OpenerRig()
                    r.fails(reason)

                    val shown = failures.classify("ext", r.open(pending()).failure())

                    assertEquals(VideoFailureKind.Source, shown.kind, reason.toString())
                }
        }

    @Test
    fun `a sniffer that throws is a failure with its message`() =
        runTest {
            val r = OpenerRig()
            r.sniffer.answer = { error("web view crashed") }

            val error = r.open(pending()).failure()

            assertEquals(AppError.Source("The player at player.example could not be opened: web view crashed"), error)
            assertEquals(1, r.warnings.size)
        }

    @Test
    fun `a sniffer that never answers is stopped a little after its own time`() =
        runTest {
            val r = OpenerRig()
            r.sniffer.answer = { awaitCancellation() }

            val error = r.open(pending()).failure()

            assertEquals(AppError.Source("The player at player.example did not give a stream in time."), error)
            assertEquals(20_000L, testScheduler.currentTime)
            assertEquals(1, r.warnings.size)
        }

    // Refusals before the sniffer runs.

    @Test
    fun `a page host off the source's list is blocked and the sniffer is not run`() =
        runTest {
            val r = OpenerRig(policy = policyFor("lmanime.com"))

            val error = r.open(pending()).failure()

            assertEquals(AppError.Blocked("Host \"player.example\" is not on this source's allowed hosts list."), error)
            assertTrue(r.sniffer.requests.isEmpty())
            assertEquals(1, r.warnings.size)
        }

    @Test
    fun `a source that was removed is not found`() =
        runTest {
            val r = OpenerRig(policy = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled })

            assertIs<AppError.NotFound>(r.open(pending()).failure())
            assertTrue(r.sniffer.requests.isEmpty())
        }

    @Test
    fun `an address that is not a web address fails`() =
        runTest {
            val r = OpenerRig()

            assertEquals(
                AppError.Source("The player address is not a web address."),
                r.open(pending(url = "ftp://player.example/e")).failure(),
            )
            assertEquals("Extension \"ext\".openEmbed: (not a web address): Invalid after 0.0s", r.warnings.single().message)
            assertTrue(r.sniffer.requests.isEmpty())
        }

    @Test
    fun `a dead host is refused even when the source lists it`() =
        runTest {
            val r = OpenerRig(policy = policyFor("short.icu", "lmanime.com"))

            val error = r.open(pending(url = "https://short.icu/abc")).failure()

            assertEquals(AppError.Source("The player at short.icu is no longer available."), error)
            assertTrue(r.sniffer.requests.isEmpty())
        }

    @Test
    fun `hosts that cannot be read are a refusal`() =
        runTest {
            val r = OpenerRig()
            r.policy.allowedHostList = emptyList()

            val error = r.open(pending()).failure()

            assertIs<AppError.Blocked>(error)
            assertTrue(r.sniffer.requests.isEmpty())
        }

    // Resolvers.

    @Test
    fun `a page a resolver now opens is answered by the resolver and the sniffer is not run`() =
        runTest {
            val page = "https://www.mp4upload.com/embed-cfdxfgf2r8hz.html"
            val r =
                OpenerRig(
                    policy = policyFor("www.mp4upload.com", "*.mp4upload.com", "lmanime.com"),
                    handler = { FakeSourceHttpClient.ok(MP4UPLOAD_PAGE) },
                )

            val streams = r.open(pending(url = page, label = "mp4upload", server = null)).streams()

            assertEquals("https://a4.mp4upload.com:183/d/xkx2ovvvz3b4quuolcsbsncelf3riciy/video.mp4", streams.single().url)
            assertEquals("mp4upload", streams.single().server)
            assertTrue(r.sniffer.requests.isEmpty())
            assertEquals(emptyList(), r.warnings)
        }

    private fun resolverAnswering(answer: Outcome<List<VideoStream>>) =
        EmbedResolvers(
            listOf(
                object : EmbedResolver {
                    override val name = "Known"
                    override val hosts = listOf("player.example")

                    override suspend fun resolve(
                        entry: EmbedEntry,
                        http: EmbedHttp,
                    ): Outcome<List<VideoStream>> = answer
                },
            ),
        )

    @Test
    fun `a resolver that cannot read its page leaves the sniffer a try`() =
        runTest {
            val r = OpenerRig(resolvers = resolverAnswering(Outcome.Failure(AppError.Source("Known could not be read."))))
            r.finds(hls())

            val streams = r.open(pending()).streams()

            assertEquals(listOf("https://cdn.example/v/master.m3u8"), streams.map { it.url })
            assertEquals(1, r.sniffer.requests.size)
        }

    @Test
    fun `a resolver that found nothing leaves the sniffer a try`() =
        runTest {
            val r = OpenerRig(resolvers = resolverAnswering(Outcome.Success(emptyList())))
            r.finds(hls())

            assertEquals(1, r.open(pending()).streams().size)
        }

    @Test
    fun `a security check or a network failure from a resolver is not repeated by the sniffer`() =
        runTest {
            val challenge = AppError.Challenge("https://player.example", "Could not get past player.example's Cloudflare check.")
            val errors =
                listOf(challenge, AppError.Network("Could not reach player.example."), AppError.Http(503, "Known answered HTTP 503."))
            errors.forEach { e ->
                val r = OpenerRig(resolvers = resolverAnswering(Outcome.Failure(e)))
                r.finds(hls())

                assertEquals(e, r.open(pending()).failure())
                assertTrue(r.sniffer.requests.isEmpty())
                assertEquals(1, r.warnings.size)
            }
        }

    // Cancellation.

    @Test
    fun `cancelling the caller cancels the sniffer and leaves no warning`() =
        runTest {
            val r = OpenerRig()
            val running = CompletableDeferred<Unit>()
            var stopped = false
            r.sniffer.answer = {
                try {
                    running.complete(Unit)
                    awaitCancellation()
                } finally {
                    stopped = true
                }
            }

            val job = launch { r.open(pending()) }
            running.await()
            job.cancel()
            job.join()

            assertTrue(stopped)
            assertTrue(job.isCancelled)
            assertEquals(emptyList(), r.warnings)
        }

    // The sweep's trace.

    private suspend fun traced(block: suspend () -> Unit): List<EmbedTraceEntry> {
        val trace = EmbedTrace()
        withContext(trace) { block() }
        return trace.entries
    }

    @Test
    fun `a page the sniffer opens is traced as pending then found by the sniffer with the stream addresses`() =
        runTest {
            val r = OpenerRig()
            r.finds(hls("a"), hls("b"))

            val entries = traced { r.open(pending()).streams() }

            assertEquals(listOf("none", "sniffer"), entries.map { it.via })
            assertEquals(listOf("pending", "found"), entries.map { it.outcome })
            assertEquals(listOf("player.example"), entries.map { it.pageHost }.distinct())
            assertEquals(
                listOf("https://cdn.example/v/a.m3u8", "https://cdn.example/v/b.m3u8"),
                entries.last().streamUrls,
            )
        }

    @Test
    fun `a sniffer failure is traced with its reason`() =
        runTest {
            val reasons =
                mapOf(
                    SniffFailure.Timeout to "timeout",
                    SniffFailure.NoStream to "no-stream",
                    SniffFailure.Blocked to "blocked",
                    SniffFailure.Unsupported to "unsupported",
                    SniffFailure.NeedsCheck("https://player.example") to "needs-check",
                )
            reasons.forEach { (reason, word) ->
                val r = OpenerRig()
                r.fails(reason)

                val entries = traced { r.open(pending()) }

                assertEquals(word, entries.last().outcome)
                assertEquals("sniffer", entries.last().via)
            }
        }

    @Test
    fun `a known resolver is traced by its name`() =
        runTest {
            val found = VideoStream("https://player.example/v/k.m3u8", "x", type = "hls")
            val r = OpenerRig(resolvers = resolverAnswering(Outcome.Success(listOf(found))))

            val entries = traced { r.open(pending()).streams() }

            assertEquals(listOf("Known"), entries.map { it.via })
            assertEquals(listOf("found"), entries.map { it.outcome })
            assertEquals(listOf("https://player.example/v/k.m3u8"), entries.single().streamUrls)
        }

    @Test
    fun `nothing is traced unless the caller asks`() =
        runTest {
            val r = OpenerRig()
            r.finds(hls())

            assertEquals(1, r.open(pending()).streams().size)
        }

    // A page that gave no stream is run once more.

    @Test
    fun `a page that gave no stream is run once more after a pause and the second answer is told`() =
        runTest {
            val r = OpenerRig(retry = SniffRetry.Standard)
            var runs = 0
            r.sniffer.answer = { if (++runs == 1) SniffResult.Failed(SniffFailure.NoStream) else SniffResult.Found(listOf(hls())) }

            val stream = r.open(pending()).streams().single()

            assertEquals("https://cdn.example/v/master.m3u8", stream.url)
            assertEquals(2, r.sniffer.requests.size)
            assertEquals(SniffRequest.DEFAULT_TIMEOUT_MILLIS, r.sniffer.requests[0].timeoutMillis)
            assertEquals(SniffRetry.Standard.retryTimeoutMillis, r.sniffer.requests[1].timeoutMillis)
            assertEquals(SniffRetry.Standard.pauseMillis, testScheduler.currentTime)
            assertTrue(r.warnings.isEmpty())
        }

    @Test
    fun `a page that timed out is run once more too and two misses end as the second one`() =
        runTest {
            val r = OpenerRig(retry = SniffRetry.Standard)
            var runs = 0
            r.sniffer.answer = { SniffResult.Failed(if (++runs == 1) SniffFailure.Timeout else SniffFailure.NoStream) }

            val failure = r.open(pending()).failure()

            assertEquals(AppError.Source("The player at player.example gave no stream."), failure)
            assertEquals(2, r.sniffer.requests.size)
            assertEquals(1, r.warnings.size)
        }

    @Test
    fun `an end that a second run cannot change is never run again`() =
        runTest {
            for (reason in listOf(
                SniffFailure.Blocked,
                SniffFailure.Unsupported,
                SniffFailure.Cancelled,
                SniffFailure.NeedsCheck("https://player.example"),
            )) {
                val r = OpenerRig(retry = SniffRetry.Standard)
                r.fails(reason)

                r.open(pending())

                assertEquals(1, r.sniffer.requests.size, reason.toString())
            }
        }

    @Test
    fun `a page the viewer opens is never run again`() =
        runTest {
            val r = OpenerRig(policy = policyFor("byselapuix.com"), retry = SniffRetry.Standard)
            r.fails(SniffFailure.NoStream)
            val page = pending(url = "https://byselapuix.com/e/pfaaklvvmfcw", label = "Byse").copy(type = VideoStream.VIEWER_EMBED_TYPE)

            r.open(page)

            assertEquals(1, r.sniffer.requests.size)
        }

    @Test
    fun `the pause is the time left of the cool-down since the host's last success`() =
        runTest {
            val r = OpenerRig(retry = SniffRetry.Standard)
            r.finds(hls())
            r.open(pending()).streams()
            val start = testScheduler.currentTime

            // The next page of that host starts 5 s later and misses after 15 s: 20 s since the success, so 5 s of the 25 are left.
            r.clock.advance(5_000.milliseconds)
            var runs = 0
            r.sniffer.took = 15_000
            r.sniffer.answer = { if (++runs == 1) SniffResult.Failed(SniffFailure.NoStream) else SniffResult.Found(listOf(hls("second"))) }
            val stream = r.open(pending(url = "https://player.example/e/other")).streams().single()

            assertEquals("https://cdn.example/v/second.m3u8", stream.url)
            assertEquals(SniffRetry.Standard.coolDownMillis - 20_000L, testScheduler.currentTime - start)
        }

    @Test
    fun `a sniffer that never answers is stopped and the page is run once more`() =
        runTest {
            val r = OpenerRig(retry = SniffRetry.Standard)
            var runs = 0
            r.sniffer.answer = { if (++runs == 1) awaitCancellation() else SniffResult.Found(listOf(hls())) }

            val stream = r.open(pending()).streams().single()

            assertEquals("https://cdn.example/v/master.m3u8", stream.url)
            assertEquals(2, r.sniffer.requests.size)
            // The first run is stopped 5 s after its own 15 s, then the plain pause.
            assertEquals(20_000L + SniffRetry.Standard.pauseMillis, testScheduler.currentTime)
        }

    @Test
    fun `cancelling during the pause ends the open and the page is not run again`() =
        runTest {
            val r = OpenerRig(retry = SniffRetry.Standard)
            r.fails(SniffFailure.NoStream)

            val job = launch { r.open(pending()) }
            testScheduler.advanceTimeBy(SniffRetry.Standard.pauseMillis / 2)
            testScheduler.runCurrent()
            job.cancel()
            testScheduler.advanceUntilIdle()

            assertTrue(job.isCancelled)
            assertEquals(1, r.sniffer.requests.size)
        }

    @Test
    fun `the cool-down is kept for each page host`() =
        runTest {
            val r = OpenerRig(retry = SniffRetry.Standard)
            r.finds(hls())
            r.open(pending()).streams()

            // Another host just missed: it never succeeded, so it gets the plain pause and not what is left of the first host's.
            r.clock.advance(5_000.milliseconds)
            val start = testScheduler.currentTime
            var runs = 0
            r.sniffer.answer = { if (++runs == 1) SniffResult.Failed(SniffFailure.NoStream) else SniffResult.Found(listOf(hls("second"))) }
            r.open(pending(url = "https://other.player.example/e/abc")).streams()

            assertEquals(SniffRetry.Standard.pauseMillis, testScheduler.currentTime - start)
        }

    @Test
    fun `a host with no recent success gets the plain pause`() =
        runTest {
            val r = OpenerRig(retry = SniffRetry.Standard)
            r.finds(hls())
            r.open(pending()).streams()
            val start = testScheduler.currentTime

            // 40 s later the cool-down is long over.
            r.clock.advance(40_000.milliseconds)
            var runs = 0
            r.sniffer.answer = { if (++runs == 1) SniffResult.Failed(SniffFailure.NoStream) else SniffResult.Found(listOf(hls("second"))) }
            r.open(pending(url = "https://player.example/e/other")).streams()

            assertEquals(SniffRetry.Standard.pauseMillis, testScheduler.currentTime - start)
        }
}
