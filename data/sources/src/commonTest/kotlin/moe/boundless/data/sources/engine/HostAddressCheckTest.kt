package moe.boundless.data.sources.engine

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.fakes.FakeHostPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class HostAddressCheckTest {
    @Test
    fun `an allowed address comes back parsed`() =
        runTest {
            val policy = FakeHostPolicy()

            val access = policy.checkAddress("a", "HTTPS://Example.COM:8443/path?q=1")

            assertEquals("https://example.com:8443", assertIs<AddressAccess.Allowed>(access).url.origin)
            assertEquals(listOf("a" to "example.com"), policy.asked)
        }

    @Test
    fun `text before an at sign is never the host that is asked about`() =
        runTest {
            val policy = FakeHostPolicy()

            policy.checkAddress("a", "https://allowed.com@evil.com/")

            assertEquals(listOf("a" to "evil.com"), policy.asked)
        }

    @Test
    fun `an address that is not http or https never reaches the policy`() =
        runTest {
            val policy = FakeHostPolicy()

            assertEquals(AddressAccess.NotHttp, policy.checkAddress("a", "file:///etc/passwd"))
            assertEquals(AddressAccess.NotHttp, policy.checkAddress("a", "about:blank"))
            assertEquals(AddressAccess.NotHttp, policy.checkAddress("a", ""))
            assertEquals(AddressAccess.NotHttp, policy.checkAddress("a", null))
            assertEquals(emptyList(), policy.asked)
        }

    @Test
    fun `a host the policy refuses is not allowed`() =
        runTest {
            val policy = FakeHostPolicy { _, _ -> HostAccess.HostNotAllowed }

            val access = policy.checkAddress("a", "https://evil.com/")

            assertEquals("evil.com", assertIs<AddressAccess.NotAllowed>(access).url.host)
        }

    @Test
    fun `a removed source is not installed`() =
        runTest {
            val policy = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled }

            val access = policy.checkAddress("a", "https://example.com/")

            assertEquals("example.com", assertIs<AddressAccess.NotInstalled>(access).url.host)
        }

    @Test
    fun `an allowed address has no refusal text`() =
        runTest {
            assertNull(FakeHostPolicy().checkAddress("a", "https://example.com/").refusalText)
        }

    @Test
    fun `an address with no host is refused with an empty host name`() =
        runTest {
            val text = FakeHostPolicy().checkAddress("a", "about:blank").refusalText

            assertEquals("Host \"\" is not on this source's allowed hosts list.", text)
        }

    private val onlyAllowedExample =
        FakeHostPolicy { _, host -> if (host == "allowed.example") HostAccess.Allowed else HostAccess.HostNotAllowed }

    @Test
    fun `a challenge origin on the allowlist comes back as the parsed origin`() =
        runTest {
            val origin = onlyAllowedExample.verifiedChallengeOrigin("a", "HTTPS://Allowed.Example:443/solve?x=1")

            assertEquals("https://allowed.example", origin)
        }

    @Test
    fun `a forged challenge origin off the allowlist is dropped`() =
        runTest {
            assertNull(onlyAllowedExample.verifiedChallengeOrigin("a", "https://phish.example"))
        }

    @Test
    fun `credentials cannot smuggle a forged challenge origin past the allowlist`() =
        runTest {
            assertNull(onlyAllowedExample.verifiedChallengeOrigin("a", "https://allowed.example@phish.example/"))
        }

    @Test
    fun `a challenge origin that is not an http address is dropped`() =
        runTest {
            assertNull(onlyAllowedExample.verifiedChallengeOrigin("a", "file:///etc/passwd"))
            assertNull(onlyAllowedExample.verifiedChallengeOrigin("a", ""))
            assertNull(onlyAllowedExample.verifiedChallengeOrigin("a", null))
        }

    @Test
    fun `a challenge origin of a removed source is dropped`() =
        runTest {
            val removed = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled }

            assertNull(removed.verifiedChallengeOrigin("a", "https://allowed.example"))
        }

    @Test
    fun `a refused host and a removed source read the same`() =
        runTest {
            val refused = FakeHostPolicy { _, _ -> HostAccess.HostNotAllowed }.checkAddress("a", "https://evil.com/")
            val removed = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled }.checkAddress("a", "https://evil.com/")

            assertEquals("Host \"evil.com\" is not on this source's allowed hosts list.", refused.refusalText)
            assertEquals(refused.refusalText, removed.refusalText)
        }
}
