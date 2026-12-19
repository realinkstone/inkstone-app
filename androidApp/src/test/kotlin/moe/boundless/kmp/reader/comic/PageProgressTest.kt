package moe.boundless.kmp.reader.comic

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageProgressTest {
    private val size = 200_000

    // The network is a canned picture body, so the test needs no server.
    private val client =
        OkHttpClient
            .Builder()
            .addInterceptor(PageProgress.interceptor)
            .addInterceptor(
                Interceptor { chain ->
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(ByteArray(size).toResponseBody("image/jpeg".toMediaType()))
                        .build()
                },
            ).build()

    @Test
    fun `a page that starts listening while its picture is on its way is told how far it got at once`() {
        val url = "https://example.com/late.jpg"
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val source = response.body!!.source()
            source.require(size / 2L)
            assertTrue(PageProgress.hasReading(url))

            var told: Pair<Long, Long?>? = null
            PageProgress.listen(url) { loaded, total -> told = loaded to total }
            val first = told
            assertTrue(first != null && first.first > 0L && first.second == size.toLong(), "told at once: $first")

            source.readByteArray()
            assertEquals(size.toLong(), told?.first)
            PageProgress.stop(url)
        }
        assertFalse(PageProgress.hasReading(url), "nothing is kept once the body is read")
    }

    @Test
    fun `a page that never listens costs nothing once its picture is read`() {
        val url = "https://example.com/cover.jpg"
        client.newCall(Request.Builder().url(url).build()).execute().use { it.body!!.bytes() }
        assertFalse(PageProgress.hasReading(url))
    }
}
