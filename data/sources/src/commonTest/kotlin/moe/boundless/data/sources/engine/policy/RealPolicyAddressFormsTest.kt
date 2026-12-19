package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.AddressAccess
import kotlin.test.Test
import kotlin.test.assertEquals

/** `checkAddress` against the real policy over case, trailing dots, other schemes and malformed addresses. */
class RealPolicyAddressFormsTest {
    private val rig = PolicyRig()

    @Test
    fun `host case does not matter and the origin is lower case`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example", rig.allowedUrl("HTTPS://ALLOWED.Example/Path").origin)
            assertEquals("evil.example", rig.refusedHost("https://EVIL.Example/"))
        }

    @Test
    fun `an entry in capitals still admits the same host`() =
        runTest {
            rig.install(hosts = listOf("Allowed.EXAMPLE"))

            assertEquals("https://allowed.example", rig.allowedUrl("https://allowed.example/").origin)
        }

    @Test
    fun `a trailing dot is dropped before the host is judged`() =
        runTest {
            rig.installAllowed()

            assertEquals("allowed.example", rig.allowedUrl("https://allowed.example./").host)
            assertEquals("https://allowed.example", rig.allowedUrl("https://allowed.example.:443/x").origin)
        }

    @Test
    fun `a trailing dot cannot reach a host the list refuses`() =
        runTest {
            rig.installAllowed()

            assertEquals("evil.example", rig.refusedHost("https://evil.example./"))
        }

    @Test
    fun `a wildcard entry covers a subdomain written with a trailing dot`() =
        runTest {
            rig.install(hosts = listOf("*.allowed.example"))

            assertEquals("cdn.allowed.example", rig.allowedUrl("https://cdn.allowed.example./").host)
            assertEquals("allowed.example", rig.refusedHost("https://allowed.example./"))
        }

    @Test
    fun `more than one trailing dot is not an address`() =
        runTest {
            rig.installAllowed()

            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed.example../"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://.allowed.example/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed..example/"))
        }

    @Test
    fun `a scheme other than http and https is not an address and is never looked up`() =
        runTest {
            rig.installAllowed()
            val others =
                listOf(
                    "file:///etc/passwd",
                    "ftp://allowed.example/file",
                    "javascript:alert(1)",
                    "data:text/html,hello",
                    "about:blank",
                    "mailto:a@allowed.example",
                    "wss://allowed.example/socket",
                    "httpx://allowed.example/",
                    "https:/allowed.example/",
                    "https:allowed.example",
                    "//allowed.example/path",
                    "allowed.example/path",
                )

            for (address in others) {
                assertEquals(AddressAccess.NotHttp, rig.access(address), address)
            }
            assertEquals(0, rig.repository.reads)
        }

    @Test
    fun `a missing or blank address is not an address`() =
        runTest {
            rig.installAllowed()

            assertEquals(AddressAccess.NotHttp, rig.access(null))
            assertEquals(AddressAccess.NotHttp, rig.access(""))
            assertEquals(AddressAccess.NotHttp, rig.access("   "))
            assertEquals(0, rig.repository.reads)
        }

    @Test
    fun `a scheme in capitals is still http`() =
        runTest {
            rig.installAllowed()

            assertEquals("http://allowed.example", rig.allowedUrl("HTTP://allowed.example/").origin)
        }

    @Test
    fun `whitespace backslash and control characters in the authority are not an address`() =
        runTest {
            rig.install(hosts = emptyList())
            val broken =
                listOf(
                    "https://allowed.example\\@evil.example/",
                    "https://allowed.example evil.example/",
                    "https://allowed.example\t.evil.example/",
                    "https://allowed.example\u0000/",
                    "https://allowed.example\u007f/",
                    "https:// allowed.example/",
                )

            for (address in broken) {
                assertEquals(AddressAccess.NotHttp, rig.access(address), address)
            }
        }

    @Test
    fun `a percent sign or a non ASCII character in the host is not an address`() =
        runTest {
            rig.install(hosts = emptyList())

            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed%2eexample/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed.exämple/"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://allowed.example。evil/"))
        }

    @Test
    fun `an address with no host is not an address`() =
        runTest {
            rig.install(hosts = emptyList())

            assertEquals(AddressAccess.NotHttp, rig.access("https://"))
            assertEquals(AddressAccess.NotHttp, rig.access("https:///path"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://user@/path"))
            assertEquals(AddressAccess.NotHttp, rig.access("https://:8080/"))
        }

    @Test
    fun `a space in the query is still an address`() =
        runTest {
            rig.installAllowed()

            assertEquals("https://allowed.example", rig.allowedUrl("https://allowed.example/search?q=one piece").origin)
        }

    @Test
    fun `a source with no declared hosts reaches any real address`() =
        runTest {
            rig.install(hosts = emptyList())

            assertEquals("https://any.example", rig.allowedUrl("https://any.example/").origin)
        }
}
