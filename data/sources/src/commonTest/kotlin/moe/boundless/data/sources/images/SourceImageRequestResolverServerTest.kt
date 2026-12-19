package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.runtime.ServerAuth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** A reader's own server: the login is added at fetch time and the stored reference and cache key never hold it. */
class SourceImageRequestResolverServerTest {
    private val auth =
        object : ServerAuth {
            override suspend fun headersFor(
                sourceId: String,
                url: String,
            ) = if (url.startsWith("http://nas.local")) mapOf("Authorization" to "Bearer T") else null

            override suspend fun urlFor(
                sourceId: String,
                url: String,
            ) = "$url&apiKey=K"

            override fun transportFor(sourceId: String): HttpTransport? = null
        }

    private val registry = WebViewHostRegistry().also { it.host = FakeWebViewHost(IMAGE_DEVICE_AGENT) }
    private val resolver = SourceImageRequestResolver(FakeHostPolicy(), RecordingSessionStore(), registry, servers = auth)

    @Test
    fun `the key joins the address of the servers own origin and never the cache key`() =
        runTest {
            val ref = coverRef(url = "http://nas.local/api/Image/series-cover?seriesId=1", sourceId = "server:k1")
            val request = resolver.resolve(ref)
            assertEquals("http://nas.local/api/Image/series-cover?seriesId=1&apiKey=K", request.url)
            assertEquals("Bearer T", request.headers["Authorization"])
            assertFalse("apiKey" in request.cacheKey)
            assertEquals(ImageCacheKey.of(ref), request.cacheKey)
        }

    @Test
    fun `another origin gets neither the header nor the key`() =
        runTest {
            val ref = coverRef(url = "https://evil.example/a.jpg?x=1", sourceId = "server:k1")
            val request = resolver.resolve(ref)
            assertEquals("https://evil.example/a.jpg?x=1", request.url)
            assertEquals(null, request.headers["Authorization"])
        }
}
