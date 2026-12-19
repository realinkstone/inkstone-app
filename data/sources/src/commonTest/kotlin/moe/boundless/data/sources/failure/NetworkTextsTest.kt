package moe.boundless.data.sources.failure

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The platform's words for a network problem, said plainly. */
class NetworkTextsTest {
    private val lookupText =
        "Could not reach vidspark.to: A server with the specified hostname could not be found. (NSURLErrorDomain error -1003)"

    @Test
    fun `a failed lookup on Apple names the host`() {
        assertEquals(NetworkTrouble(NetworkProblem.Lookup, listOf("vidspark.to")), NetworkTexts.troubleIn(lookupText))
    }

    @Test
    fun `the sentence for a failed lookup is the one the viewer reads`() {
        val trouble = checkNotNull(NetworkTexts.troubleIn(lookupText))

        assertEquals(
            "This device could not look up vidspark.to. Check the connection, a VPN, Private Relay or Secure DNS.",
            NetworkTexts.sentence(trouble),
        )
    }

    @Test
    fun `the bare code is enough`() {
        assertEquals(NetworkProblem.Lookup, NetworkTexts.troubleIn("The operation failed (-1003)")?.problem)
    }

    @Test
    fun `an unresolved host on Android is a failed lookup with its host`() {
        val text = "Could not reach vidspark.to: Unable to resolve host \"vidspark.to\": No address associated with hostname"

        assertEquals(NetworkTrouble(NetworkProblem.Lookup, listOf("vidspark.to")), NetworkTexts.troubleIn(text))
    }

    @Test
    fun `could not be resolved is a failed lookup`() {
        assertEquals(NetworkProblem.Lookup, NetworkTexts.troubleIn("The host could not be resolved")?.problem)
    }

    @Test
    fun `an unknown host exception is a failed lookup`() {
        assertEquals(NetworkProblem.Lookup, NetworkTexts.troubleIn("java.net.UnknownHostException: vidspark.to")?.problem)
    }

    @Test
    fun `an offline phone says so`() {
        val text = "Could not reach a.example: The Internet connection appears to be offline. (-1009)"
        val trouble = checkNotNull(NetworkTexts.troubleIn(text))

        assertEquals(NetworkProblem.Offline, trouble.problem)
        assertEquals("This device looks offline. Check the connection and try again.", NetworkTexts.sentence(trouble))
    }

    @Test
    fun `a timeout names the site that did not answer`() {
        val trouble = checkNotNull(NetworkTexts.troubleIn("Could not reach a.example: The request timed out."))

        assertEquals(NetworkTrouble(NetworkProblem.Timeout, listOf("a.example")), trouble)
        assertEquals("a.example did not answer in time. Check the connection and try again.", NetworkTexts.sentence(trouble))
    }

    @Test
    fun `the engine's own timeout text counts`() {
        assertEquals(NetworkProblem.Timeout, NetworkTexts.troubleIn("HydraHD did not answer in time.")?.problem)
    }

    @Test
    fun `a dropped connection is said as one`() {
        val trouble = checkNotNull(NetworkTexts.troubleIn("Could not reach a.example: The network connection was lost. (-1005)"))

        assertEquals(NetworkProblem.Connection, trouble.problem)
        assertEquals("The connection to a.example dropped. Check the connection and try again.", NetworkTexts.sentence(trouble))
    }

    @Test
    fun `a secure connection that failed is said as one and not as a dropped connection`() {
        val text = "Could not reach kagane.moe: A TLS error caused the secure connection to fail. (-1200)"
        val trouble = checkNotNull(NetworkTexts.troubleIn(text))

        assertEquals(NetworkTrouble(NetworkProblem.Secure, listOf("kagane.moe")), trouble)
        assertEquals(
            "The secure connection to kagane.moe could not be made. A filter on the network may be cutting it, or the date on this " +
                "device is off. Another server, another network or a VPN may work.",
            NetworkTexts.sentence(trouble),
        )
    }

    @Test
    fun `a handshake or a certificate the JVM refuses is a secure connection problem`() {
        assertEquals(NetworkProblem.Secure, NetworkTexts.troubleIn("javax.net.ssl.SSLHandshakeException: Remote host terminated")?.problem)
        assertEquals(
            NetworkProblem.Secure,
            NetworkTexts.troubleIn("Trust anchor for certification path not found.")?.problem,
        )
    }

    @Test
    fun `a reset connection stays a dropped one and a timeout outranks a secure failure`() {
        assertEquals(NetworkProblem.Connection, NetworkTexts.troubleIn("Could not reach a.example: Connection reset by peer")?.problem)
        assertEquals(
            NetworkProblem.Timeout,
            NetworkTexts.troubleIn("The request timed out. A TLS error caused the secure connection to fail.")?.problem,
        )
    }

    @Test
    fun `the sentence of an Apple error is enough once the codes are gone`() {
        assertEquals(
            NetworkProblem.Connection,
            NetworkTexts.troubleIn("Could not reach a.example: Could not connect to the server.")?.problem,
        )
        assertEquals(
            NetworkProblem.Secure,
            NetworkTexts.troubleIn("Could not reach a.example: The certificate for this server is invalid.")?.problem,
        )
        assertEquals(
            NetworkProblem.Connection,
            NetworkTexts.troubleIn("Could not reach a.example: The network connection was lost.")?.problem,
        )
        assertEquals(NetworkProblem.Timeout, NetworkTexts.troubleIn("Could not reach a.example: The request timed out.")?.problem)
    }

    @Test
    fun `a lookup outranks a timeout in the same text`() {
        val text = "Could not reach a.example: timed out; Could not reach b.example: hostname could not be found"

        assertEquals(NetworkTrouble(NetworkProblem.Lookup, listOf("b.example")), NetworkTexts.troubleIn(text))
    }

    @Test
    fun `hosts come only from the parts that report the problem`() {
        val text = "Could not reach a.example: hostname could not be found; Could not reach b.example: hostname could not be found"

        assertEquals(listOf("a.example", "b.example"), NetworkTexts.troubleIn(text)?.hosts)
        assertEquals(
            "This device could not look up a.example and b.example. Check the connection, a VPN, Private Relay or Secure DNS.",
            NetworkTexts.sentence(checkNotNull(NetworkTexts.troubleIn(text))),
        )
    }

    @Test
    fun `a problem with no host still has a sentence`() {
        val trouble = checkNotNull(NetworkTexts.troubleIn("NSURLErrorDomain -1003"))

        assertEquals(emptyList(), trouble.hosts)
        assertEquals(
            "This device could not look up the site. Check the connection, a VPN, Private Relay or Secure DNS.",
            NetworkTexts.sentence(trouble),
        )
    }

    @Test
    fun `text with no network problem is none`() {
        assertNull(NetworkTexts.troubleIn("VixSrc has no stream for this title yet"))
        assertNull(NetworkTexts.troubleIn("Could not get past vixsrc.to's Cloudflare check."))
    }
}
