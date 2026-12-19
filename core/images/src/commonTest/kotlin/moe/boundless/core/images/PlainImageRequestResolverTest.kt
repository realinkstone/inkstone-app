package moe.boundless.core.images

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlainImageRequestResolverTest {
    @Test
    fun `the request carries the declared headers`() =
        runTest {
            val ref = ImageRef("https://cdn.example.com/a.jpg", "s", mapOf("Referer" to "https://site.example/"))

            val request = PlainImageRequestResolver.resolve(ref)

            assertEquals("https://cdn.example.com/a.jpg", request.url)
            assertEquals(mapOf("Referer" to "https://site.example/"), request.headers)
        }

    @Test
    fun `a reference with no headers has an empty set`() =
        runTest {
            assertEquals(emptyMap(), PlainImageRequestResolver.resolve(ImageRef("https://cdn.example.com/a.jpg")).headers)
        }

    @Test
    fun `the descramble flag follows the reference`() =
        runTest {
            assertTrue(PlainImageRequestResolver.resolve(ImageRef("https://cdn.example.com/a.jpg", scrambled = true)).descramble)
            assertFalse(PlainImageRequestResolver.resolve(ImageRef("https://cdn.example.com/a.jpg")).descramble)
        }

    @Test
    fun `the cache key is the rule for the reference`() =
        runTest {
            val ref = ImageRef("https://cdn.example.com/a.jpg", "s")

            assertEquals(ImageCacheKey.of(ref), PlainImageRequestResolver.resolve(ref).cacheKey)
        }
}
