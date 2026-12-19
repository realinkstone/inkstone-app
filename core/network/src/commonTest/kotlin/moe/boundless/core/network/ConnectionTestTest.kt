package moe.boundless.core.network

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConnectionTestTest {
    private class Answering(
        private val outcome: Outcome<TransportResponse>,
    ) : HttpTransport {
        var seen: TransportRequest? = null

        override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
            seen = request
            return outcome
        }

        override fun recycleConnections() = Unit
    }

    private fun answer(status: Int) = Outcome.Success(TransportResponse(status, emptyMap(), ByteArray(0)))

    @Test
    fun `any HTTP answer counts as reachable`() =
        runTest {
            for (status in listOf(200, 301, 404, 503)) {
                val transport = Answering(answer(status))

                val result = TransportConnectionTester(transport, "agent").test()

                assertIs<ConnectionTestResult.Connected>(result)
                assertTrue(result.millis >= 0)
            }
        }

    @Test
    fun `the request names the user agent and has a ten second budget`() =
        runTest {
            val transport = Answering(answer(200))

            TransportConnectionTester(transport, "Boundless/1").test()

            val sent = transport.seen
            assertEquals("GET", sent?.method)
            assertEquals("Boundless/1", sent?.headers?.get("User-Agent"))
            assertEquals(10_000L, sent?.timeoutMillis)
        }

    @Test
    fun `a timeout a refused secure connection and no connection each have their own words`() =
        runTest {
            val timeout = TransportConnectionTester(Answering(Outcome.Failure(AppError.Network("Request timeout has expired"))), "a").test()
            val secure = TransportConnectionTester(Answering(Outcome.Failure(AppError.Network("SSL handshake failed"))), "a").test()
            val none = TransportConnectionTester(Answering(Outcome.Failure(AppError.Network("Unable to resolve host"))), "a").test()

            assertEquals(ConnectionTestResult.Failed("The connection timed out."), timeout)
            assertEquals(ConnectionTestResult.Failed("A secure connection could not be made."), secure)
            assertEquals(ConnectionTestResult.Failed("No connection. Unable to resolve host"), none)
        }
}
