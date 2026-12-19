package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.fakes.FakeHostPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Credential headers a source declares are kept only for a host it may reach (ADR 0011, rule 3). The policy here is a
 * double that answers per host; the real policy's allowAllHosts and empty list rules are in the real policy test.
 */
class SourceImageRequestResolverHostTest {
    private val declared =
        mapOf(
            "Authorization" to "Bearer secret",
            "Proxy-Authorization" to "Basic proxy",
            "Cookie" to "declared=1",
            "Referer" to "https://site.example/",
            "User-Agent" to "SourceAgent/1.0",
            "Accept" to "image/webp",
        )

    private val policy = policyAllowing("allowed.example")
    private val rig = ResolverRig(policy)

    @Test
    fun `an off allowlist host loses Authorization but keeps Referer`() =
        runTest {
            val request = rig.resolve(coverRef(url = "https://cdn.other.example/a.jpg", headers = declared))

            assertNull(request.headers["Authorization"])
            assertNull(request.headers["Proxy-Authorization"])
            assertNull(request.headers["Cookie"])
            assertEquals("https://site.example/", request.headers["Referer"])
            assertEquals("SourceAgent/1.0", request.headers["User-Agent"])
            assertEquals("image/webp", request.headers["Accept"])
        }

    @Test
    fun `an allowed host keeps Authorization`() =
        runTest {
            val request = rig.resolve(coverRef(url = "https://allowed.example/a.jpg", headers = declared))

            assertEquals("Bearer secret", request.headers["Authorization"])
            assertEquals("Basic proxy", request.headers["Proxy-Authorization"])
            assertEquals("declared=1", request.headers["Cookie"])
            assertEquals("https://site.example/", request.headers["Referer"])
        }

    @Test
    fun `the credential headers are dropped in any case`() =
        runTest {
            val lower = mapOf("authorization" to "a", "PROXY-AUTHORIZATION" to "b", "cOOkie" to "c", "referer" to "r")

            val request = rig.resolve(coverRef(url = "https://cdn.other.example/a.jpg", headers = lower))

            assertEquals(setOf("referer", "User-Agent"), request.headers.keys)
        }

    @Test
    fun `a reference with no source loses the credentials it declared`() =
        runTest {
            val request = rig.resolve(coverRef(url = "https://allowed.example/a.jpg", sourceId = null, headers = declared))

            assertNull(request.headers["Authorization"])
            assertNull(request.headers["Proxy-Authorization"])
            assertNull(request.headers["Cookie"])
            assertEquals("https://site.example/", request.headers["Referer"])
        }

    @Test
    fun `a source that was removed loses the credentials it declared`() =
        runTest {
            val gone = ResolverRig(FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled })

            val request = gone.resolve(coverRef(headers = declared))

            assertNull(request.headers["Authorization"])
            assertNull(request.headers["Cookie"])
            assertEquals("https://site.example/", request.headers["Referer"])
        }

    @Test
    fun `the policy is asked once about the source and the host of the image`() =
        runTest {
            rig.resolve(coverRef(url = "https://Allowed.Example:443/a.jpg", headers = declared))

            assertEquals(listOf(IMAGE_SOURCE_ID to "allowed.example"), policy.asked)
        }

    @Test
    fun `a credential in the address does not change which host is checked`() =
        runTest {
            val request = rig.resolve(coverRef(url = "https://allowed.example@evil.example/a.jpg", headers = declared))

            assertEquals(listOf(IMAGE_SOURCE_ID to "evil.example"), policy.asked)
            assertNull(request.headers["Authorization"])
        }

    @Test
    fun `the device agent applies for a host the source may not reach`() =
        runTest {
            val request = rig.resolve(coverRef(url = "https://cdn.other.example/a.jpg", headers = mapOf("Authorization" to "x")))

            assertEquals(mapOf("User-Agent" to IMAGE_DEVICE_AGENT), request.headers)
        }
}
