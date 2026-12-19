package moe.boundless.kmp.ui.images

import coil3.network.HttpException
import coil3.network.NetworkClient
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequest
import okio.Buffer
import kotlin.coroutines.coroutineContext
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DescrambleFetchTest {
    private val request =
        ImageRequest(
            url = "https://cdn.example.com/page-1.bin",
            headers = mapOf("Referer" to "https://example.com/", "Cookie" to "cf_clearance=abc"),
            descramble = true,
            cacheKey = "img1|comix|https://cdn.example.com/page-1.bin|s",
        )

    private class FakeClient(
        private val response: NetworkResponse,
    ) : NetworkClient {
        var lastRequest: NetworkRequest? = null

        override suspend fun <T> executeRequest(
            request: NetworkRequest,
            block: suspend (NetworkResponse) -> T,
        ): T {
            lastRequest = request
            return block(response)
        }
    }

    private class FakeGateway(
        private val result: Outcome<ByteArray>,
    ) : ImageDescrambleGateway {
        var calls = 0
        var bytes: ByteArray? = null
        var headers: Map<String, String>? = null
        var contextName: String? = null

        override suspend fun descramble(
            bytes: ByteArray,
            headers: Map<String, String>,
            recipe: String?,
        ): Outcome<ByteArray> {
            calls++
            this.bytes = bytes
            this.headers = headers
            contextName = coroutineContext[CoroutineName]?.name
            return result
        }
    }

    private fun response(
        code: Int = 200,
        body: ByteArray? = byteArrayOf(1, 2, 3, 4),
        headers: Map<String, String> = emptyMap(),
    ): NetworkResponse {
        val builder = NetworkHeaders.Builder()
        for ((name, value) in headers) builder.set(name, value)
        return NetworkResponse(
            code = code,
            requestMillis = 0L,
            responseMillis = 0L,
            headers = builder.build(),
            body = body?.let { NetworkResponseBody(Buffer().write(it)) },
            delegate = Unit,
        )
    }

    @Test
    fun `the body and the response headers go to the gateway and its bytes come back`() =
        runTest {
            val client = FakeClient(response(headers = mapOf("X-Seed" to "7", "X-Length" to "4")))
            val gateway = FakeGateway(Outcome.Success(byteArrayOf(9, 8, 7)))

            val result = fetchDescrambled(client, request, gateway)

            assertContentEquals(byteArrayOf(9, 8, 7), result)
            assertContentEquals(byteArrayOf(1, 2, 3, 4), gateway.bytes)
            val seen = gateway.headers.orEmpty().mapKeys { it.key.lowercase() }
            assertEquals("7", seen["x-seed"])
            assertEquals("4", seen["x-length"])
        }

    @Test
    fun `the request goes to the resolved address with the resolved headers`() =
        runTest {
            val client = FakeClient(response())

            fetchDescrambled(client, request, FakeGateway(Outcome.Success(byteArrayOf())))

            val sent = client.lastRequest
            assertEquals("https://cdn.example.com/page-1.bin", sent?.url)
            assertEquals("GET", sent?.method)
            assertEquals("https://example.com/", sent?.headers?.get("Referer"))
            assertEquals("cf_clearance=abc", sent?.headers?.get("Cookie"))
        }

    @Test
    fun `the gateway runs in the context it is given`() =
        runTest {
            val gateway = FakeGateway(Outcome.Success(byteArrayOf()))

            withContext(CoroutineName("caller")) {
                fetchDescrambled(FakeClient(response()), request, gateway, gatewayContext = CoroutineName("gateway"))
            }

            assertEquals("gateway", gateway.contextName)
        }

    @Test
    fun `a status outside 200 to 299 is an http failure and the gateway is not asked`() =
        runTest {
            val gateway = FakeGateway(Outcome.Success(byteArrayOf()))
            val failure = assertFailsWith<HttpException> { fetchDescrambled(FakeClient(response(code = 403)), request, gateway) }
            assertEquals(403, failure.response.code)
            assertEquals(0, gateway.calls)
        }

    @Test
    fun `a response with no body fails and the gateway is not asked`() =
        runTest {
            val gateway = FakeGateway(Outcome.Success(byteArrayOf()))
            assertFailsWith<DescrambleException> { fetchDescrambled(FakeClient(response(body = null)), request, gateway) }
            assertEquals(0, gateway.calls)
        }

    @Test
    fun `a failure of the gateway carries its message`() =
        runTest {
            val gateway = FakeGateway(Outcome.Failure(AppError.Parse("The tiles do not fit.")))
            val failure = assertFailsWith<DescrambleException> { fetchDescrambled(FakeClient(response()), request, gateway) }
            assertEquals("The tiles do not fit.", failure.message)
        }

    @Test
    fun `a body above the limit is refused and the gateway is not asked`() =
        runTest {
            val gateway = FakeGateway(Outcome.Success(byteArrayOf()))
            val client = FakeClient(response(body = ByteArray(10)))
            val failure = assertFailsWith<DescrambleException> { fetchDescrambled(client, request, gateway, maxBytes = 4) }
            assertTrue("limit" in failure.message.orEmpty(), failure.message)
            assertEquals(0, gateway.calls)
        }

    @Test
    fun `a body exactly at the limit is accepted`() =
        runTest {
            val gateway = FakeGateway(Outcome.Success(byteArrayOf(1)))
            val client = FakeClient(response(body = ByteArray(4)))
            assertContentEquals(byteArrayOf(1), fetchDescrambled(client, request, gateway, maxBytes = 4))
        }

    @Test
    fun `the headers for the client keep what the plain path keeps`() {
        val bad = request.copy(headers = mapOf("Referer" to "https://example.com/", "Accept-Encoding" to "gzip", "X-Bad" to "a\nb"))
        val headers = coilHeaders(bad)
        assertEquals("https://example.com/", headers.get("Referer"))
        assertNull(headers.get("Accept-Encoding"))
        assertNull(headers.get("X-Bad"))
    }
}
