package moe.boundless.core.network

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KtorHttpTransportBodyLimitTest {
    private val request = TransportRequest("GET", "https://example.com/a", maxBodyBytes = 10)

    @Test
    fun `a body at the limit is read whole`() =
        runTest {
            val transport = transportOver(mockEngine { respond("0123456789") })

            val answer = assertIs<Outcome.Success<TransportResponse>>(transport.execute(request))

            assertEquals("0123456789", answer.value.body.decodeToString())
        }

    @Test
    fun `a body past the limit is a network error`() =
        runTest {
            val transport = transportOver(mockEngine { respond("0123456789A") })

            val failure = assertIs<Outcome.Failure>(transport.execute(request))

            assertIs<AppError.Network>(failure.error)
            assertTrue(failure.error.message.contains("too large"))
        }

    @Test
    fun `a declared length past the limit fails without reading`() =
        runTest {
            val transport = transportOver(mockEngine { respond("x", headers = headersOf(HttpHeaders.ContentLength, "5000")) })

            assertIs<Outcome.Failure>(transport.execute(request))
        }

    @Test
    fun `no limit reads any size`() =
        runTest {
            val transport = transportOver(mockEngine { respond("0123456789A") })

            val answer = transport.execute(TransportRequest("GET", "https://example.com/a"))

            assertIs<Outcome.Success<TransportResponse>>(answer)
        }
}
