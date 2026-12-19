package moe.boundless.data.sources.failure

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.VideoFailure
import moe.boundless.core.common.VideoFailureKind
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.fakes.FakeHostPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How a video call's error becomes the failure the player shows. */
class VideoFailuresTest {
    // HydraHD's own hosts: its site and two stream hosts.
    private val hydra =
        FakeHostPolicy { _, host ->
            if (host == "hydrahd.gd" || host == "vixsrc.to" || host == "vidspark.to") HostAccess.Allowed else HostAccess.HostNotAllowed
        }
    private val failures = VideoFailures(hydra)

    private val dns =
        "Could not reach vidspark.to: A server with the specified hostname could not be found. (NSURLErrorDomain error -1003)"

    @Test
    fun `the aggregate HydraHD threw is a challenge for vixsrc and says the lookup failed`() =
        runTest {
            val text = "HydraHD failed: HydraHD: Could not get past vixsrc.to's Cloudflare check.; $dns"

            val failure = failures.classify("hydrahd", AppError.Source(text))

            assertEquals(VideoFailureKind.Challenge, failure.kind)
            assertEquals(listOf("https://vixsrc.to"), failure.challengeOrigins)
            assertTrue("vixsrc.to is showing a security check" in failure.message, failure.message)
            assertTrue(
                "This device could not look up vidspark.to. Check the connection, a VPN, Private Relay or Secure DNS." in failure.message,
                failure.message,
            )
            assertEquals(text, failure.detail)
        }

    @Test
    fun `an aggregate with two checks lists both origins`() =
        runTest {
            val text =
                "HydraHD: Could not get past vixsrc.to's Cloudflare check.; " +
                    "vidspark.to just failed its Cloudflare check; waiting a moment before trying again."

            val failure = failures.classify("hydrahd", AppError.Source(text))

            assertEquals(VideoFailureKind.Challenge, failure.kind)
            assertEquals(listOf("https://vixsrc.to", "https://vidspark.to"), failure.challengeOrigins)
            assertTrue("vixsrc.to and vidspark.to are showing a security check" in failure.message, failure.message)
        }

    @Test
    fun `an origin the source may not reach is dropped`() =
        runTest {
            val text = "Could not get past vixsrc.to's Cloudflare check.; Could not get past phish.example's Cloudflare check."

            val failure = failures.classify("hydrahd", AppError.Source(text))

            assertEquals(listOf("https://vixsrc.to"), failure.challengeOrigins)
        }

    @Test
    fun `a check on a site the source may not reach is just the source's failure`() =
        runTest {
            val text = "Could not get past phish.example's Cloudflare check."

            val failure = failures.classify("hydrahd", AppError.Source(text))

            assertEquals(VideoFailure(VideoFailureKind.Source, text), failure)
        }

    @Test
    fun `a source that is gone keeps no origin`() =
        runTest {
            val gone = VideoFailures(FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled })

            val failure = gone.classify("hydrahd", AppError.Source("Could not get past vixsrc.to's Cloudflare check."))

            assertEquals(VideoFailureKind.Source, failure.kind)
            assertEquals(emptyList(), failure.challengeOrigins)
        }

    @Test
    fun `without a host policy no origin is kept`() =
        runTest {
            val failure = VideoFailures().classify("hydrahd", AppError.Source("Could not get past vixsrc.to's Cloudflare check."))

            assertEquals(VideoFailureKind.Source, failure.kind)
            assertEquals(emptyList(), failure.challengeOrigins)
        }

    @Test
    fun `the origin is the one the policy parsed`() =
        runTest {
            val failure = failures.classify("hydrahd", AppError.Source("Could not get past VixSrc.TO's Cloudflare check."))

            assertEquals(listOf("https://vixsrc.to"), failure.challengeOrigins)
        }

    @Test
    fun `a lookup failure alone is a network problem in plain words`() =
        runTest {
            val text = "HydraHD: $dns"

            val failure = failures.classify("hydrahd", AppError.Source(text))

            assertEquals(VideoFailureKind.Network, failure.kind)
            assertEquals(
                "This device could not look up vidspark.to. Check the connection, a VPN, Private Relay or Secure DNS.",
                failure.message,
            )
            assertEquals("vidspark.to", failure.host)
            assertEquals(text, failure.detail)
            assertEquals(emptyList(), failure.challengeOrigins)
        }

    @Test
    fun `an engine network error is classified from its text`() =
        runTest {
            val failure = failures.classify("hydrahd", AppError.Network(dns))

            assertEquals(VideoFailureKind.Network, failure.kind)
            assertEquals("vidspark.to", failure.host)
        }

    @Test
    fun `a network error with nothing to read keeps its message`() =
        runTest {
            val failure = failures.classify("hydrahd", AppError.Network("Something went wrong."))

            assertEquals(VideoFailure(VideoFailureKind.Network, "Something went wrong."), failure)
        }

    @Test
    fun `a status error is a network problem`() =
        runTest {
            val failure = failures.classify("hydrahd", AppError.Http(503, "HTTP 503"))

            assertEquals(VideoFailure(VideoFailureKind.Network, "HTTP 503"), failure)
        }

    @Test
    fun `a plain source failure keeps its text`() =
        runTest {
            val failure = failures.classify("hydrahd", AppError.Source("HydraHD failed: VixSrc has no stream for this title yet"))

            assertEquals(VideoFailure(VideoFailureKind.Source, "HydraHD failed: VixSrc has no stream for this title yet"), failure)
        }

    @Test
    fun `a challenge error keeps its origin`() =
        runTest {
            val error = AppError.Challenge("https://vixsrc.to", "Could not get past vixsrc.to's Cloudflare check.")

            val failure = failures.classify("hydrahd", error)

            assertEquals(VideoFailureKind.Challenge, failure.kind)
            assertEquals(listOf("https://vixsrc.to"), failure.challengeOrigins)
            assertEquals("Could not get past vixsrc.to's Cloudflare check.", failure.detail)
            assertTrue("vixsrc.to is showing a security check" in failure.message, failure.message)
        }

    @Test
    fun `a challenge error needs no policy because the engine already checked it`() =
        runTest {
            val failure = VideoFailures().classify("hydrahd", AppError.Challenge("https://vixsrc.to", "Could not load vixsrc.to."))

            assertEquals(listOf("https://vixsrc.to"), failure.challengeOrigins)
        }

    @Test
    fun `a refused host carries the host`() =
        runTest {
            val failure = failures.classify("hydrahd", AppError.Blocked("Host \"cdn.example\" is not on this source's allowed hosts list."))

            assertEquals(VideoFailureKind.Blocked, failure.kind)
            assertEquals("cdn.example", failure.host)
            assertEquals("cdn.example is not on this extension's allowed hosts list.", failure.message)
            assertEquals("Host \"cdn.example\" is not on this source's allowed hosts list.", failure.detail)
        }

    @Test
    fun `a lock on restricted content is blocked with its own words`() =
        runTest {
            val text = "\"X\" is a restricted-content source. Unlock restricted content in Settings first."

            val failure = failures.classify("x", AppError.Blocked(text))

            assertEquals(VideoFailure(VideoFailureKind.Blocked, text), failure)
        }

    @Test
    fun `the other errors map to their own kinds`() =
        runTest {
            assertEquals(VideoFailureKind.NotFound, failures.classify("x", AppError.NotFound("X is not installed.")).kind)
            assertEquals(VideoFailureKind.Unsupported, failures.classify("x", AppError.InvalidInput("This source has no video.")).kind)
            assertEquals(VideoFailureKind.Source, failures.classify("x", AppError.Parse("X returned something the app cannot read.")).kind)
            assertEquals(VideoFailureKind.Other, failures.classify("x", AppError.Storage("Secure storage is locked.")).kind)
        }

    @Test
    fun `only a challenge lists origins`() =
        runTest {
            val kinds =
                listOf(
                    AppError.Source("x"),
                    AppError.Network("x"),
                    AppError.Blocked("x"),
                    AppError.NotFound("x"),
                    AppError.Parse("x"),
                ).map { failures.classify("hydrahd", it) }

            assertTrue(kinds.all { it.challengeOrigins.isEmpty() })
            assertNull(kinds.first().detail)
        }
}
