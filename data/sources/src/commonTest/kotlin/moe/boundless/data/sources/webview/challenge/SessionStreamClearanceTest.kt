package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.VideoAudio
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val VIX = "https://vixsrc.to"
private const val COOKIES = "cf_clearance=abc; other=1"
private const val SESSION_AGENT = "SolvedBrowser/9.0"

/** The cookie and agent of a solved check, carried onto the stream it cleared. */
class SessionStreamClearanceTest {
    private val clock = FakeClock()
    private val store = FakeChallengeSessionStore { clock.now().toEpochMilliseconds() }
    private val allowed = setOf("vixsrc.to", "cdn.vixsrc.to", "subs.example")
    private val policy = FakeHostPolicy { _, host -> if (host in allowed) HostAccess.Allowed else HostAccess.HostNotAllowed }
    private val clearance = SessionStreamClearance(store, policy, clock)

    private suspend fun solved(
        origin: String = VIX,
        cookies: String = COOKIES,
        agent: String = SESSION_AGENT,
        lasts: Duration = 30.minutes,
    ) {
        val now = clock.now().toEpochMilliseconds()
        store.save(ChallengeSession(origin, cookies, agent, ChallengeMode.CookieBridge, now, now + lasts.inWholeMilliseconds))
    }

    private fun stream(
        url: String = "$VIX/playlist/1?token=t",
        headers: Map<String, String> = emptyMap(),
        subtitles: List<VideoSubtitle> = emptyList(),
        audio: List<VideoAudio> = emptyList(),
    ) = VideoStream(url = url, label = "Auto", headers = headers, subtitles = subtitles, audio = audio, type = "hls")

    @Test
    fun `a stream on a cleared host carries the cookie and the agent of the check`() =
        runTest {
            solved()

            val result = clearance.apply("hydrahd", stream())

            assertEquals(mapOf("Cookie" to COOKIES, "User-Agent" to SESSION_AGENT), result.headers)
        }

    @Test
    fun `the headers the source set stay beside them`() =
        runTest {
            solved()

            val result = clearance.apply("hydrahd", stream(headers = mapOf("Referer" to "$VIX/")))

            assertEquals(mapOf("Referer" to "$VIX/", "Cookie" to COOKIES, "User-Agent" to SESSION_AGENT), result.headers)
        }

    @Test
    fun `the rest of the stream is untouched`() =
        runTest {
            solved()
            val original = stream(subtitles = listOf(VideoSubtitle("$VIX/en.vtt", "English", "en")))

            val result = clearance.apply("hydrahd", original)

            assertEquals(original.url, result.url)
            assertEquals(original.subtitles, result.subtitles)
            assertEquals("hls", result.type)
        }

    @Test
    fun `a host with no saved check is left as it was`() =
        runTest {
            val original = stream()

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `only the stream's own origin is looked up`() =
        runTest {
            solved(origin = "https://cdn.vixsrc.to")
            val original = stream()

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `an expired check is left out`() =
        runTest {
            solved(lasts = 10.minutes)
            clock.advance(11.minutes)
            val original = stream()

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `a session with no cookies attaches nothing`() =
        runTest {
            solved(cookies = " ")
            val original = stream()

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `a host the source may not reach gets nothing`() =
        runTest {
            solved(origin = "https://evil.example")
            val original = stream(url = "https://evil.example/a.m3u8")

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `a cookie the source set is kept and nothing is added`() =
        runTest {
            solved()
            val original = stream(headers = mapOf("cookie" to "mine=1", "User-Agent" to "SourceAgent/1"))

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `an agent the source set gives way to the one the cookie was issued to`() =
        runTest {
            solved()

            val result = clearance.apply("hydrahd", stream(headers = mapOf("user-agent" to "SourceAgent/1", "Referer" to "r")))

            assertEquals(mapOf("Referer" to "r", "Cookie" to COOKIES, "User-Agent" to SESSION_AGENT), result.headers)
        }

    @Test
    fun `a session that names no agent leaves the source's agent`() =
        runTest {
            solved(agent = "")

            val result = clearance.apply("hydrahd", stream(headers = mapOf("User-Agent" to "SourceAgent/1")))

            assertEquals(mapOf("User-Agent" to "SourceAgent/1", "Cookie" to COOKIES), result.headers)
        }

    @Test
    fun `a subtitle on the same origin rides the same headers`() =
        runTest {
            solved()
            val original = stream(subtitles = listOf(VideoSubtitle("$VIX/sub.vtt", "English", "en")))

            assertEquals(COOKIES, clearance.apply("hydrahd", original).headers["Cookie"])
        }

    @Test
    fun `a subtitle or audio file on another host the source may reach still gets the headers`() =
        runTest {
            solved()
            val original =
                stream(
                    subtitles = listOf(VideoSubtitle("https://subs.example/en.vtt", "English", "en")),
                    audio = listOf(VideoAudio("https://cdn.vixsrc.to/ja.m4a", "Japanese", "ja")),
                )

            assertEquals(COOKIES, clearance.apply("hydrahd", original).headers["Cookie"])
        }

    @Test
    fun `a subtitle on a host the source may not reach keeps the cookie at home`() =
        runTest {
            solved()
            val original = stream(subtitles = listOf(VideoSubtitle("https://evil.example/en.vtt", "English", "en")))

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `an audio file on a host the source may not reach keeps the cookie at home`() =
        runTest {
            solved()
            val original = stream(audio = listOf(VideoAudio("https://evil.example/ja.m4a", "Japanese", "ja")))

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `a stream that is not a web address is left alone`() =
        runTest {
            solved()
            val original = stream(url = "file:///movie.mp4")

            assertSame(original, clearance.apply("hydrahd", original))
        }

    @Test
    fun `the policy is asked about the source that made the stream`() =
        runTest {
            solved()
            val onlyHydra = FakeHostPolicy { id, _ -> if (id == "hydrahd") HostAccess.Allowed else HostAccess.HostNotAllowed }
            val strict = SessionStreamClearance(store, onlyHydra, clock)
            val original = stream()

            assertEquals(COOKIES, strict.apply("hydrahd", original).headers["Cookie"])
            assertSame(original, strict.apply("other", original))
        }
}
