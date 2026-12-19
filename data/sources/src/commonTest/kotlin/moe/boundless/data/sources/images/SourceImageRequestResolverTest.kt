package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeWebViewHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The declared headers, the shape of the request and the cache key. Rules about hosts and sessions have their own files. */
class SourceImageRequestResolverTest {
    private val policy = FakeHostPolicy()
    private val rig = ResolverRig(policy)

    @Test
    fun `the declared headers reach the request`() =
        runTest {
            val request = rig.resolve(coverRef(headers = mapOf("Referer" to "https://site.example/", "Accept" to "image/avif")))

            assertEquals(CDN_COVER, request.url)
            assertEquals("https://site.example/", request.headers["Referer"])
            assertEquals("image/avif", request.headers["Accept"])
        }

    @Test
    fun `header names compare ignoring case and a later duplicate wins`() =
        runTest {
            val declared = linkedMapOf("referer" to "https://one.example/", "Referer" to "https://two.example/")

            val request = rig.resolve(coverRef(headers = declared))

            val referers = request.headers.named("referer")
            assertEquals(1, referers.size)
            assertEquals("https://two.example/", referers.single().value)
        }

    @Test
    fun `a reference with no headers still gets the device agent`() =
        runTest {
            val request = rig.resolve(coverRef(headers = null))

            assertEquals(mapOf("User-Agent" to IMAGE_DEVICE_AGENT), request.headers)
        }

    @Test
    fun `an address that is not http gets no headers`() =
        runTest {
            val declared = mapOf("Referer" to "https://site.example/", "Authorization" to "Bearer t", "User-Agent" to "SourceAgent/1.0")
            val addresses =
                listOf(
                    "ftp://cdn.example.com/a.jpg",
                    "file:///etc/passwd",
                    "data:image/png;base64,AAAA",
                    "//cdn.example.com/a.jpg",
                    "cdn.example.com/a.jpg",
                    "https://bad host.example/a.jpg",
                    "",
                )

            for (address in addresses) {
                val ref = coverRef(url = address, headers = declared)

                val request = rig.resolve(ref)

                assertEquals(address, request.url)
                assertEquals(emptyMap(), request.headers, "headers for '$address'")
                assertEquals(ImageCacheKey.of(ref), request.cacheKey)
            }
        }

    @Test
    fun `an address that is not http is never checked or looked up`() =
        runTest {
            rig.resolve(coverRef(url = "ftp://cdn.example.com/a.jpg", headers = mapOf("Authorization" to "Bearer t")))

            assertEquals(emptyList(), policy.asked)
            assertEquals(emptyList(), rig.store.asked)
        }

    @Test
    fun `an address that is not http keeps the scrambled flag`() =
        runTest {
            assertTrue(rig.resolve(coverRef(url = "ftp://cdn.example.com/a.jpg", scrambled = true)).descramble)
            assertFalse(rig.resolve(coverRef(url = "ftp://cdn.example.com/a.jpg")).descramble)
        }

    @Test
    fun `the descramble flag follows the reference`() =
        runTest {
            assertTrue(rig.resolve(coverRef(scrambled = true)).descramble)
            assertFalse(rig.resolve(coverRef(scrambled = false)).descramble)
        }

    @Test
    fun `the cache key is the rule for the reference`() =
        runTest {
            val ref = coverRef(headers = mapOf("Referer" to "https://site.example/"))

            val request = rig.resolve(ref)

            assertEquals(ImageCacheKey.of(ref), request.cacheKey)
            assertEquals("img1|ext|$CDN_COVER|p", request.cacheKey)
        }

    @Test
    fun `a scrambled reference has its own cache key`() =
        runTest {
            val plain = rig.resolve(coverRef()).cacheKey
            val scrambled = rig.resolve(coverRef(scrambled = true)).cacheKey

            assertEquals("img1|ext|$CDN_COVER|s", scrambled)
            assertFalse(plain == scrambled)
        }

    @Test
    fun `the cache key ignores the headers and the session`() =
        runTest {
            val bare = rig.resolve(coverRef()).cacheKey
            rig.save(imageSession(CDN_ORIGIN))

            val withSession = rig.resolve(coverRef(headers = mapOf("Referer" to "https://site.example/"))).cacheKey

            assertEquals(bare, withSession)
        }

    @Test
    fun `a reference with no source has a key with no source`() =
        runTest {
            assertEquals("img1||$CDN_COVER|p", rig.resolve(coverRef(sourceId = null)).cacheKey)
        }

    @Test
    fun `the address is sent as the reference gave it`() =
        runTest {
            val address = "HTTPS://Cdn.Example.com:443/a.jpg#top"

            assertEquals(address, rig.resolve(coverRef(url = address)).url)
        }

    @Test
    fun `a request that names no browser speaks as the device's own`() =
        runTest {
            val request = rig.resolve(coverRef(headers = mapOf("Referer" to "https://site.example/")))

            assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
        }

    @Test
    fun `a source's own user agent is kept in any case and never doubled`() =
        runTest {
            val request = rig.resolve(coverRef(headers = mapOf("user-agent" to "SourceAgent/1.0", "Accept" to "image/webp")))

            assertEquals("SourceAgent/1.0", request.headers["user-agent"])
            assertEquals(1, request.headers.named("user-agent").size)
            assertEquals("image/webp", request.headers["Accept"])
        }

    @Test
    fun `an empty or blank user agent from a source counts as absent`() =
        runTest {
            for (blank in listOf("", "   ")) {
                val request = rig.resolve(coverRef(headers = mapOf("user-agent" to blank)))

                assertEquals(IMAGE_DEVICE_AGENT, request.headers["User-Agent"])
                assertEquals(1, request.headers.named("user-agent").size)
            }
        }

    @Test
    fun `the device agent is read from the host installed now`() =
        runTest {
            rig.registry.host = FakeWebViewHost("Replaced/2.0")

            assertEquals("Replaced/2.0", rig.resolve(coverRef()).headers["User-Agent"])
        }

    @Test
    fun `the device agent applies for a reference with no source`() =
        runTest {
            assertEquals(IMAGE_DEVICE_AGENT, rig.resolve(coverRef(sourceId = null)).headers["User-Agent"])
        }
}
