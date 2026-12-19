package moe.boundless.kmp.ui.images

import kotlinx.coroutines.test.runTest
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.PlainImageRequestResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ImageRequestMappingTest {
    private val cover = ImageRef(url = "https://Cdn.Example.com:443/covers/a.jpg#top", sourceId = "mangadex")

    private fun requestWith(headers: Map<String, String>) =
        ImageRequest(url = cover.url, headers = headers, descramble = false, cacheKey = ImageCacheKey.of(cover))

    @Test
    fun `the disk key is the cache key of the reference with no size`() {
        assertEquals(ImageCacheKey.of(cover), diskCacheKey(cover))
        assertTrue("@" !in diskCacheKey(cover), "a size in the disk key")
    }

    @Test
    fun `a scrambled picture has its own disk key`() {
        assertNotEquals(diskCacheKey(cover), diskCacheKey(cover.copy(scrambled = true)))
    }

    @Test
    fun `the memory key adds the bucket of the longest side`() {
        val key = memoryCacheKey(cover, widthPx = 300, heightPx = 450)
        assertEquals(ImageCacheKey.sized(ImageCacheKey.of(cover), 450), key)
        assertTrue(key.endsWith("@512"), key)
    }

    @Test
    fun `near sizes share a memory entry and far ones do not`() {
        assertEquals(memoryCacheKey(cover, 300, 440), memoryCacheKey(cover, 302, 450))
        assertNotEquals(memoryCacheKey(cover, 300, 450), memoryCacheKey(cover, 100, 150))
    }

    @Test
    fun `a side that is not fixed is left out of the size`() {
        assertEquals(300, longestSidePx(widthPx = 300, heightPx = null))
        assertEquals(450, longestSidePx(widthPx = null, heightPx = 450))
        assertTrue(memoryCacheKey(cover, widthPx = 300, heightPx = null).endsWith("@384"))
    }

    @Test
    fun `a size that is not fixed at all takes the largest bucket`() {
        assertEquals(Int.MAX_VALUE, longestSidePx(widthPx = null, heightPx = null))
        assertTrue(memoryCacheKey(cover, widthPx = null, heightPx = null).endsWith("@4096"))
    }

    @Test
    fun `the resolver and the loader file a picture under the same key`() =
        runTest {
            val resolved = PlainImageRequestResolver.resolve(cover)
            assertEquals(resolved.cacheKey, diskCacheKey(cover))
            val scrambled = PlainImageRequestResolver.resolve(cover.copy(scrambled = true))
            assertEquals(scrambled.cacheKey, diskCacheKey(cover.copy(scrambled = true)))
        }

    @Test
    fun `declared headers and a saved session pass through unchanged`() {
        val headers =
            mapOf(
                "Referer" to "https://example.com/",
                "Cookie" to "cf_clearance=abc; session=1",
                "User-Agent" to "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36",
                "Authorization" to "Bearer token",
            )
        assertEquals(headers, networkHeaders(requestWith(headers)))
    }

    @Test
    fun `no headers stay no headers`() {
        assertEquals(emptyMap(), networkHeaders(requestWith(emptyMap())))
    }

    @Test
    fun `a header the client would refuse is dropped and the rest are kept`() {
        val headers =
            mapOf(
                "Referer" to "https://example.com/",
                "" to "empty name",
                "Bad Name" to "space in the name",
                "X-Line" to "one\ntwo",
                "X-Accent" to "café",
                "X-Control" to "a\u0007b",
            )
        assertEquals(mapOf("Referer" to "https://example.com/"), networkHeaders(requestWith(headers)))
    }

    @Test
    fun `header names may use every token character`() {
        val headers = mapOf("X-Custom_1.0~Tag" to "ok", "!#\$%&'*+-.^_`|~" to "all punctuation")
        assertEquals(headers, networkHeaders(requestWith(headers)))
    }

    @Test
    fun `a value is trimmed and may hold a tab`() {
        assertEquals(mapOf("X-One" to "a\tb"), networkHeaders(requestWith(mapOf("X-One" to "  a\tb  "))))
    }

    @Test
    fun `accept encoding is dropped in any case so the client decompresses for itself`() {
        val headers = mapOf("accept-encoding" to "gzip", "Accept-Encoding" to "br", "Accept" to "image/webp")
        assertEquals(mapOf("Accept" to "image/webp"), networkHeaders(requestWith(headers)))
    }

    @Test
    fun `repeated response headers are joined with a comma`() {
        val raw = mapOf("x-seed" to listOf("7"), "set-cookie" to listOf("a=1", "b=2"))
        assertEquals(mapOf("x-seed" to "7", "set-cookie" to "a=1, b=2"), responseHeaders(raw))
    }
}
