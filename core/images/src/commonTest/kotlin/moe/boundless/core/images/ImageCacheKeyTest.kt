package moe.boundless.core.images

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ImageCacheKeyTest {
    private fun key(
        url: String,
        sourceId: String? = "s",
        scrambled: Boolean = false,
    ) = ImageCacheKey.of(ImageRef(url, sourceId, scrambled = scrambled))

    @Test
    fun `the same picture spelled two ways is one entry`() {
        assertEquals(key("https://cdn.example.com/a.jpg"), key("  HTTPS://Cdn.Example.com:443/a.jpg#top "))
    }

    @Test
    fun `credentials and a trailing dot are not part of the key`() {
        assertEquals(key("https://cdn.example.com/a.jpg"), key("https://user:pw@cdn.example.com./a.jpg"))
    }

    @Test
    fun `the path and the query decide which picture it is`() {
        assertNotEquals(key("https://cdn.example.com/a.jpg"), key("https://cdn.example.com/b.jpg"))
        assertNotEquals(key("https://cdn.example.com/a.jpg?w=1"), key("https://cdn.example.com/a.jpg?w=2"))
    }

    @Test
    fun `a non default port stays`() {
        assertNotEquals(key("https://cdn.example.com/a.jpg"), key("https://cdn.example.com:8443/a.jpg"))
    }

    @Test
    fun `two sources never share an entry`() {
        assertNotEquals(key("https://cdn.example.com/a.jpg", sourceId = "one"), key("https://cdn.example.com/a.jpg", sourceId = "two"))
    }

    @Test
    fun `a picture no source owns has its own scope`() {
        assertEquals("img1||https://cdn.example.com/a.jpg|p", key("https://cdn.example.com/a.jpg", sourceId = null))
        assertNotEquals(key("https://cdn.example.com/a.jpg", sourceId = null), key("https://cdn.example.com/a.jpg", sourceId = "none"))
    }

    @Test
    fun `a scrambled picture is a different entry from the plain one`() {
        assertNotEquals(key("https://cdn.example.com/a.jpg", scrambled = true), key("https://cdn.example.com/a.jpg"))
    }

    @Test
    fun `headers do not change the key`() {
        val plain = ImageCacheKey.of(ImageRef("https://cdn.example.com/a.jpg", "s"))
        val withCookie = ImageCacheKey.of(ImageRef("https://cdn.example.com/a.jpg", "s", headers = mapOf("Cookie" to "a=b")))

        assertEquals(plain, withCookie)
    }

    @Test
    fun `an address that is not http keeps its text without the fragment`() {
        assertEquals("file:///tmp/a.jpg", ImageCacheKey.normalizeUrl(" file:///tmp/a.jpg#x "))
        assertEquals("data:image/png;base64,AAAA", ImageCacheKey.normalizeUrl("data:image/png;base64,AAAA"))
    }

    @Test
    fun `an address with no path keeps just its origin`() {
        assertEquals("https://cdn.example.com", ImageCacheKey.normalizeUrl("https://CDN.example.com"))
        assertEquals("https://cdn.example.com?x=1", ImageCacheKey.normalizeUrl("https://cdn.example.com?x=1"))
    }

    @Test
    fun `the key says its version`() {
        assertEquals("img1|s|https://cdn.example.com/a.jpg|p", key("https://cdn.example.com/a.jpg"))
    }

    @Test
    fun `a size is added after the bucket rounds up`() {
        val base = key("https://cdn.example.com/a.jpg")

        assertEquals("$base@384", ImageCacheKey.sized(base, 301))
        assertEquals(ImageCacheKey.sized(base, 301), ImageCacheKey.sized(base, 384))
    }

    @Test
    fun `two nearby sizes share an entry but distant ones do not`() {
        val base = key("https://cdn.example.com/a.jpg")

        assertEquals(ImageCacheKey.sized(base, 300), ImageCacheKey.sized(base, 310))
        assertNotEquals(ImageCacheKey.sized(base, 300), ImageCacheKey.sized(base, 900))
    }
}
