package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.verifiedChallengeOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * `verifiedChallengeOrigin` against the real policy. A source can throw `{kind: 'challenge', origin}` itself, so what
 * reaches a screen must be an origin the source's allowlist admits, parsed by the app and never the script's text.
 */
class RealPolicyChallengeOriginTest {
    private val rig = PolicyRig()

    private suspend fun verified(origin: String?) = rig.policy.verifiedChallengeOrigin("ext", origin)

    @Test
    fun `an origin on the allowlist comes back as the parsed origin`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example", verified("HTTPS://Allowed.Example:443/solve?x=1#top"))
        }

    @Test
    fun `a port that is not the default stays in the origin`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example:8443", verified("https://allowed.example:8443/x"))
            assertEquals("http://allowed.example", verified("http://allowed.example:80"))
        }

    @Test
    fun `credentials in front of an allowed host are dropped from the origin`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example", verified("https://user:secret@allowed.example/"))
        }

    @Test
    fun `a trailing dot is dropped from the origin`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example", verified("https://allowed.example./"))
        }

    @Test
    fun `a subdomain covered by a wildcard entry passes`() =
        runTest {
            rig.install(hosts = listOf("*.allowed.example"))

            assertEquals("https://cdn.allowed.example", verified("https://CDN.allowed.example/"))
            assertNull(verified("https://allowed.example"))
        }

    @Test
    fun `an IPv6 origin keeps its brackets`() =
        runTest {
            rig.install(hosts = listOf("::1"))

            assertEquals("https://[::1]:8080", verified("https://[::1]:8080/"))
        }

    @Test
    fun `a forged origin off the allowlist is dropped`() =
        runTest {
            rig.installAllowed()

            assertNull(verified("https://phish.example"))
            assertNull(verified("https://phish.example:8443/solve"))
        }

    @Test
    fun `an allowed name in the credentials cannot carry a forged origin`() =
        runTest {
            rig.installAllowed()

            assertNull(verified("https://allowed.example@phish.example"))
            assertNull(verified("https://allowed.example:443@phish.example/"))
        }

    @Test
    fun `an allowed name in the path query or fragment cannot carry a forged origin`() =
        runTest {
            rig.installAllowed()

            assertNull(verified("https://phish.example/allowed.example"))
            assertNull(verified("https://phish.example/?host=allowed.example"))
            assertNull(verified("https://phish.example/#allowed.example"))
        }

    @Test
    fun `a lookalike of an allowed host is dropped`() =
        runTest {
            rig.installAllowed()

            assertNull(verified("https://evilallowed.example"))
            assertNull(verified("https://allowed.example.phish.example"))
            assertNull(verified("https://sub.allowed.example"))
        }

    @Test
    fun `an origin that is not http or https is dropped`() =
        runTest {
            rig.installAllowed()

            assertNull(verified("file:///etc/passwd"))
            assertNull(verified("ftp://allowed.example"))
            assertNull(verified("javascript:alert(1)"))
            assertNull(verified("allowed.example"))
        }

    @Test
    fun `a missing or blank origin is dropped`() =
        runTest {
            rig.installAllowed()

            assertNull(verified(null))
            assertNull(verified(""))
            assertNull(verified("   "))
        }

    @Test
    fun `an origin of a source that was removed meanwhile is dropped`() =
        runTest {
            rig.installAllowed()
            assertEquals("https://allowed.example", verified("https://allowed.example"))

            rig.store.delete("ext")

            assertNull(verified("https://allowed.example"))
        }

    @Test
    fun `an origin for a source that was never installed is dropped`() =
        runTest {
            assertNull(verified("https://allowed.example"))
        }

    @Test
    fun `a source with no declared hosts admits any http origin and still drops one that is not`() =
        runTest {
            rig.install(hosts = emptyList())

            assertEquals("https://any.example", verified("https://any.example/check"))
            assertNull(verified("file:///etc/passwd"))
            assertNull(verified(null))
        }

    @Test
    fun `a source switched to allow all admits any http origin`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"), allowAllHosts = true)

            assertEquals("https://phish.example", verified("https://phish.example/"))
        }

    @Test
    fun `an origin the reader narrowed away between two calls is dropped the second time`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"), allowAllHosts = true)
            assertEquals("https://other.example", verified("https://other.example"))

            rig.store.setAllowAllHosts("ext", false)

            assertNull(verified("https://other.example"))
            assertEquals("https://allowed.example", verified("https://allowed.example"))
        }

    @Test
    fun `an origin removed by an update is dropped the second time`() =
        runTest {
            rig.install(hosts = listOf("allowed.example", "other.example"))
            assertEquals("https://other.example", verified("https://other.example"))

            rig.update(hosts = listOf("allowed.example"))

            assertNull(verified("https://other.example"))
        }

    @Test
    fun `an origin the reader opened between two calls passes the second time`() =
        runTest {
            rig.installAllowed()
            assertNull(verified("https://other.example"))

            rig.store.setAllowAllHosts("ext", true)

            assertEquals("https://other.example", verified("https://other.example"))
        }

    @Test
    fun `each source is judged by its own allowlist`() =
        runTest {
            rig.install(id = "a", hosts = listOf("a.example"))
            rig.install(id = "b", hosts = listOf("b.example"))

            assertEquals("https://a.example", rig.policy.verifiedChallengeOrigin("a", "https://a.example"))
            assertNull(rig.policy.verifiedChallengeOrigin("a", "https://b.example"))
            assertEquals("https://b.example", rig.policy.verifiedChallengeOrigin("b", "https://b.example"))
        }
}
