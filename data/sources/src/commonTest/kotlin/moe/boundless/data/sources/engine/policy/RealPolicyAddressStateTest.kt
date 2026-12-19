package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.refusalText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** `checkAddress` against the real policy as the installed source changes between two calls, and what a script is told. */
class RealPolicyAddressStateTest {
    private val rig = PolicyRig()

    @Test
    fun `a removed source is not installed for a real address`() =
        runTest {
            rig.installAllowed()
            rig.store.delete("ext")

            val removed = assertIs<AddressAccess.NotInstalled>(rig.access("https://allowed.example/x"))

            assertEquals("allowed.example", removed.url.host)
        }

    @Test
    fun `a removed source is not installed for a host it never declared`() =
        runTest {
            val removed = assertIs<AddressAccess.NotInstalled>(rig.access("https://other.example:8443/"))

            assertEquals("https://other.example:8443", removed.url.origin)
        }

    @Test
    fun `a removed source still reads not http for an address that is not http`() =
        runTest {
            rig.installAllowed()
            rig.store.delete("ext")

            assertEquals(AddressAccess.NotHttp, rig.access("file:///etc/passwd"))
            assertEquals(AddressAccess.NotHttp, rig.access(null))
        }

    @Test
    fun `an address the reader narrowed away between two calls is refused the second time`() =
        runTest {
            rig.install(hosts = listOf("allowed.example", "other.example"))
            assertEquals("https://other.example", rig.allowedUrl("https://other.example/a").origin)

            rig.update(hosts = listOf("allowed.example"))

            assertEquals("other.example", rig.refusedHost("https://other.example/a"))
            assertEquals("https://allowed.example", rig.allowedUrl("https://allowed.example/a").origin)
        }

    @Test
    fun `an address the reader opened between two calls is allowed the second time`() =
        runTest {
            rig.installAllowed()
            assertEquals("other.example", rig.refusedHost("https://other.example/a"))

            rig.store.setAllowAllHosts("ext", true)

            assertEquals("https://other.example", rig.allowedUrl("https://other.example/a").origin)
        }

    @Test
    fun `an allowed address has no refusal text`() =
        runTest {
            rig.installAllowed()

            assertNull(rig.access("https://allowed.example/").refusalText)
        }

    @Test
    fun `a refusal names the parsed host and never the credentials`() =
        runTest {
            rig.installAllowed()

            assertEquals(
                "Host \"evil.example\" is not on this source's allowed hosts list.",
                rig.access("https://allowed.example@evil.example/").refusalText,
            )
        }

    @Test
    fun `an address with no host reads an empty host name`() =
        runTest {
            rig.installAllowed()

            assertEquals("Host \"\" is not on this source's allowed hosts list.", rig.access("about:blank").refusalText)
        }

    @Test
    fun `a removed source reads the same as a host that is not allowed`() =
        runTest {
            rig.installAllowed()
            val refused = rig.access("https://other.example/").refusalText
            rig.store.delete("ext")

            assertEquals(refused, rig.access("https://other.example/").refusalText)
        }
}
