package moe.boundless.core.network

import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KtorHttpTransportFailureTest {
    private fun Outcome<TransportResponse>.response(): TransportResponse = assertIs<Outcome.Success<TransportResponse>>(this).value

    private fun Outcome<TransportResponse>.error(): AppError = assertIs<Outcome.Failure>(this).error

    @Test
    fun `a GET with a body fails instead of losing the body`() =
        runTest {
            var calls = 0
            val transport =
                transportOver(
                    mockEngine {
                        calls++
                        respond("ok")
                    },
                )

            val get = transport.execute(TransportRequest("GET", "https://example.com/a", body = "{\"q\":1}")).error()
            val head = transport.execute(TransportRequest("HEAD", "https://example.com/a", body = "x")).error()

            assertEquals(AppError.Network("A GET or HEAD request cannot carry a body."), get)
            assertEquals(AppError.Network("A GET or HEAD request cannot carry a body."), head)
            assertEquals(0, calls)
        }

    @Test
    fun `a bad header fails without echoing its text`() =
        runTest {
            val transport = transportOver(mockEngine { respond("ok") })

            val value = transport.execute(TransportRequest("GET", "https://example.com/a", mapOf("X-A" to "Bearer secret\nline"))).error()
            val name = transport.execute(TransportRequest("GET", "https://example.com/a", mapOf("Bad Name" to "x"))).error()

            assertEquals(AppError.Network("A request header is not valid."), value)
            assertEquals(AppError.Network("A request header is not valid."), name)
        }

    @Test
    fun `a failure to get any response is a network error`() =
        runTest {
            val transport = transportOver(mockEngine { error("connection reset") })

            val error = transport.execute(TransportRequest("GET", "https://example.com/a")).error()

            assertIs<AppError.Network>(error)
        }

    @Test
    fun `an Apple failure says its own sentence and not the whole error object`() =
        runTest {
            val offline =
                "Exception in http request: Error Domain=NSURLErrorDomain Code=-1009 \"The Internet connection appears to be offline.\" " +
                    "UserInfo={_kCFStreamErrorCodeKey=50, NSUnderlyingError=0x12f6 {Error Domain=kCFErrorDomainCFNetwork Code=-1009 \"(null)\"}}"
            val transport = transportOver(mockEngine { error(offline) })

            val error = transport.execute(TransportRequest("GET", "https://example.com/a")).error()

            assertEquals(AppError.Network("The Internet connection appears to be offline."), error)
        }

    @Test
    fun `a failure with plain words keeps them and one with no sentence keeps what names it`() {
        assertEquals("connection reset", readableFailure("connection reset"))
        assertEquals("Error Domain=NSPOSIXErrorDomain Code=54", readableFailure("Error Domain=NSPOSIXErrorDomain Code=54 UserInfo={a=b}"))
        assertEquals(null, readableFailure("  "))
        assertEquals(null, readableFailure(null))
    }

    @Test
    fun `a request that never answers fails after its own timeout`() =
        runTest {
            val transport = transportOver(mockEngine { awaitCancellation() })

            val outcome = transport.execute(TransportRequest("GET", "https://example.com/a", timeoutMillis = 1_000))

            assertEquals(AppError.Network("The request timed out."), outcome.error())
            assertEquals(1_000, testScheduler.currentTime)
        }

    @Test
    fun `every request carries its own timeout`() =
        runTest {
            var seen: io.ktor.client.plugins.HttpTimeoutConfig? = null
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen = request.getCapabilityOrNull(io.ktor.client.plugins.HttpTimeoutCapability)
                        respond("ok")
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/a", timeoutMillis = 45_000))

            assertEquals(
                io.ktor.client.plugins
                    .HttpTimeoutConfig(45_000, 45_000, 45_000),
                seen,
            )
        }

    @Test
    fun `the default timeout is 45 seconds`() {
        assertEquals(45_000L, TransportRequest("GET", "https://example.com/a").timeoutMillis)
    }

    @Test
    fun `cancelling the caller cancels the exchange`() =
        runTest {
            var started = false
            val transport =
                transportOver(
                    mockEngine {
                        started = true
                        awaitCancellation()
                    },
                )
            val call = launch { transport.execute(TransportRequest("GET", "https://example.com/a")) }
            runCurrent()
            assertTrue(started)

            call.cancel()
            runCurrent()

            assertTrue(call.isCancelled)
            assertFalse(call.isActive)
        }
}
