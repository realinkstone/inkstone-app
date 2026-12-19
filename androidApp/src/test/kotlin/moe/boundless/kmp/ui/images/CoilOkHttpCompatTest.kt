package moe.boundless.kmp.ui.images

import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.okhttp.asNetworkClient
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Coil's `coil-network-okhttp` is built against OkHttp 4.12 while Ktor brings OkHttp 5.5, and Gradle picks 5.5 for the app.
 * This runs Coil's client over whichever OkHttp is on the classpath, on the JVM, so a bump of either that breaks the
 * binary contract fails here and not on a phone.
 */
class CoilOkHttpCompatTest {
    @Test
    fun `coils okhttp client reads a response through the okhttp the app ships`() {
        val seen = mutableListOf<Request>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    Interceptor { chain ->
                        seen += chain.request()
                        Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("X-Seed", "7")
                            .body("pixels".toResponseBody("image/png".toMediaType()))
                            .build()
                    },
                ).build()
        val headers = NetworkHeaders.Builder().set("Referer", "https://example.com/").build()

        val result =
            runBlocking {
                client.asNetworkClient().executeRequest(
                    NetworkRequest(url = "https://cdn.example.com/a.png", headers = headers),
                ) { response ->
                    val buffer = Buffer()
                    response.body?.writeTo(buffer)
                    Triple(response.code, buffer.readUtf8(), response.headers.get("X-Seed"))
                }
            }

        assertEquals(Triple(200, "pixels", "7"), result)
        assertEquals("https://cdn.example.com/a.png", seen.single().url.toString())
        assertEquals("https://example.com/", seen.single().header("Referer"))
    }

    @Test
    fun `a failing status reaches the caller as a status not an exception`() {
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    Interceptor { chain ->
                        Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(403)
                            .message("Forbidden")
                            .body("no".toResponseBody("text/plain".toMediaType()))
                            .build()
                    },
                ).build()

        val code =
            runBlocking {
                client.asNetworkClient().executeRequest(NetworkRequest(url = "https://cdn.example.com/a.png")) { response -> response.code }
            }

        assertEquals(403, code)
    }
}
