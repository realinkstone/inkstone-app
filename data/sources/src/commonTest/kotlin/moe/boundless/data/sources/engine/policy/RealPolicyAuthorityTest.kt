package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.AddressAccess
import kotlin.test.Test
import kotlin.test.assertEquals

/** `checkAddress` against the real policy over the authority: credentials, ports and IPv6 hosts. */
class RealPolicyAuthorityTest {
    private val rig = PolicyRig()

    @Test
    fun `text before an at sign is credentials and the host after it is judged`() =
        runTest {
            rig.installAllowed()

            assertEquals("evil.example", rig.refusedHost("https://allowed.example@evil.example/"))
            assertEquals("evil.example", rig.refusedHost("https://user:allowed.example@evil.example/"))
        }

    @Test
    fun `credentials in front of an allowed host change neither the verdict nor the origin`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example", rig.allowedUrl("https://evil.example@allowed.example/").origin)
            assertEquals("https://allowed.example", rig.allowedUrl("https://user:pass@allowed.example/path").origin)
        }

    @Test
    fun `the last at sign ends the credentials`() =
        runTest {
            rig.installAllowed()

            assertEquals("evil.example", rig.refusedHost("https://allowed.example@x@evil.example/"))
            assertEquals("https://allowed.example", rig.allowedUrl("https://evil.example@x@allowed.example/").origin)
        }

    @Test
    fun `an at sign in the path query or fragment does not move the host`() =
        runTest {
            rig.installAllowed()

            assertEquals("evil.example", rig.refusedHost("https://evil.example/@allowed.example"))
            assertEquals("evil.example", rig.refusedHost("https://evil.example?next=@allowed.example"))
            assertEquals("evil.example", rig.refusedHost("https://evil.example#@allowed.example"))
        }

    @Test
    fun `a port does not change the host that is judged`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example:8443", rig.allowedUrl("https://allowed.example:8443/x").origin)
            assertEquals("evil.example", rig.refusedHost("https://evil.example:8443/"))
        }

    @Test
    fun `a port written as credentials is not the host`() =
        runTest {
            rig.installAllowed()

            assertEquals("evil.example", rig.refusedHost("https://allowed.example:443@evil.example/"))
        }

    @Test
    fun `a default port is dropped from the origin`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example", rig.allowedUrl("https://allowed.example:443/").origin)
            assertEquals("http://allowed.example", rig.allowedUrl("http://allowed.example:80/").origin)
            assertEquals("http://allowed.example:443", rig.allowedUrl("http://allowed.example:443/").origin)
        }

    @Test
    fun `a port that is not a valid number is not an address`() =
        runTest {
            rig.installAllowed()

            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed.example:abc/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed.example:99999/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed.example:80:80/"))
        }

    @Test
    fun `an IPv6 host is judged without its brackets`() =
        runTest {
            rig.install(hosts = listOf("::1"))

            assertEquals("https://[::1]:8080", rig.allowedUrl("https://[::1]:8080/x").origin)
            assertEquals("https://[::1]", rig.allowedUrl("https://[::1]/").origin)
        }

    @Test
    fun `an IPv6 host is refused when the list does not name it`() =
        runTest {
            rig.installAllowed()

            assertEquals("::1", rig.refusedHost("https://[::1]/"))
            assertEquals("2001:db8::1", rig.refusedHost("https://[2001:DB8::1]:8443/"))
        }

    @Test
    fun `a source with no declared hosts reaches an IPv6 host`() =
        runTest {
            rig.install(hosts = emptyList())

            assertEquals("https://[::1]:8080", rig.allowedUrl("https://[::1]:8080/").origin)
        }

    @Test
    fun `a malformed IPv6 host is not an address`() =
        runTest {
            rig.install(hosts = emptyList())

            assertEquals(AddressAccess.NotHttp, rig.access("https://[::1/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://[allowed.example]/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://[::1]x/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://[::zz]/"))
        }
}
