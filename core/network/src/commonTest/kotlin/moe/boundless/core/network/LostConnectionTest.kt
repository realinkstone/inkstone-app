package moe.boundless.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Stands in for the platform's "the connection I reused had died". */
private class Lost : Exception("The network connection was lost.")

private fun wasLost(failure: Throwable): Boolean = generateSequence(failure) { it.cause }.any { it is Lost }

@OptIn(ExperimentalCoroutinesApi::class)
class LostConnectionTest {
    private fun TestScope.transport(engine: MockEngine): KtorHttpTransport =
        KtorHttpTransport(createClient = { createTransportClient(engine) }, scope = backgroundScope, connectionLost = ::wasLost)

    private fun Outcome<TransportResponse>.text(): String = assertIs<Outcome.Success<TransportResponse>>(this).value.body.decodeToString()

    private fun Outcome<TransportResponse>.error(): AppError = assertIs<Outcome.Failure>(this).error

    @Test
    fun `a GET whose connection was lost is sent once more and answers`() =
        runTest {
            var sends = 0
            val transport =
                transport(
                    mockEngine {
                        sends++
                        if (sends == 1) throw Lost()
                        respond("page")
                    },
                )

            val answer = transport.execute(TransportRequest("GET", "https://example.com/a"))

            assertEquals("page", answer.text())
            assertEquals(2, sends)
        }

    @Test
    fun `a POST is not sent twice unless it says it may be`() =
        runTest {
            var sends = 0
            val transport =
                transport(
                    mockEngine {
                        sends++
                        if (sends == 1) throw Lost()
                        respond("made")
                    },
                )

            val answer = transport.execute(TransportRequest("POST", "https://example.com/comments", body = "{}"))

            assertEquals(AppError.Network("The network connection was lost."), answer.error())
            assertEquals(1, sends)
        }

    @Test
    fun `a POST marked repeatable is sent once more with the same body`() =
        runTest {
            val bodies = ArrayList<String?>()
            val transport =
                transport(
                    mockEngine { request ->
                        bodies += request.bodyText
                        if (bodies.size == 1) throw Lost()
                        respond("rows")
                    },
                )

            val answer =
                transport.execute(
                    TransportRequest("POST", "https://example.com/graphql", body = "{\"query\":1}", repeatable = true),
                )

            assertEquals("rows", answer.text())
            assertEquals(listOf<String?>("{\"query\":1}", "{\"query\":1}"), bodies)
        }

    @Test
    fun `a connection lost twice is the failure and there is no third try`() =
        runTest {
            var sends = 0
            val transport =
                transport(
                    mockEngine {
                        sends++
                        throw Lost()
                    },
                )

            val answer = transport.execute(TransportRequest("GET", "https://example.com/a"))

            assertEquals(AppError.Network("The network connection was lost."), answer.error())
            assertEquals(2, sends)
        }

    @Test
    fun `any other failure is not sent again`() =
        runTest {
            var sends = 0
            val transport =
                transport(
                    mockEngine {
                        sends++
                        error("connection refused")
                    },
                )

            val answer = transport.execute(TransportRequest("GET", "https://example.com/a"))

            assertEquals(AppError.Network("connection refused"), answer.error())
            assertEquals(1, sends)
        }

    @Test
    fun `both tries share the request's one time allowance`() =
        runTest {
            var sends = 0
            val transport =
                transport(
                    mockEngine {
                        sends++
                        if (sends == 1) throw Lost()
                        awaitCancellation()
                    },
                )

            val answer = transport.execute(TransportRequest("GET", "https://example.com/a", timeoutMillis = 1_000))

            assertEquals(AppError.Network("The request timed out."), answer.error())
            assertEquals(1_000, testScheduler.currentTime)
            assertEquals(2, sends)
        }

    @Test
    fun `the second try follows the redirect from the start`() =
        runTest {
            val seen = ArrayList<String>()
            val transport =
                transport(
                    mockEngine { request ->
                        seen += request.url.encodedPath
                        when {
                            request.url.encodedPath == "/old" -> {
                                respond(
                                    "",
                                    io.ktor.http.HttpStatusCode.Found,
                                    io.ktor.http.headersOf("Location", "/new"),
                                )
                            }

                            seen.size == 2 -> {
                                throw Lost()
                            }

                            else -> {
                                respond("moved")
                            }
                        }
                    },
                )

            val answer = transport.execute(TransportRequest("GET", "https://example.com/old"))

            assertEquals("moved", answer.text())
            assertEquals(listOf("/old", "/new", "/old", "/new"), seen)
        }

    @Test
    fun `the fetcher reads a page again when its connection was lost`() =
        runTest {
            var sends = 0
            val engine =
                MockEngine {
                    sends++
                    if (sends == 1) throw Lost()
                    respond("list")
                }
            val fetcher = KtorHttpFetcher(createHttpClient(userAgent = "test", engine = engine), ::wasLost)

            assertEquals(Outcome.Success(HttpTextResponse(200, "list")), fetcher.getText("https://example.com/repo.json"))
            assertEquals(2, sends)
        }

    @Test
    fun `the fetcher fails on a connection lost twice`() =
        runTest {
            var sends = 0
            val engine =
                MockEngine {
                    sends++
                    throw Lost()
                }
            val fetcher = KtorHttpFetcher(createHttpClient(userAgent = "test", engine = engine), ::wasLost)

            assertEquals(
                Outcome.Failure(AppError.Network("The network connection was lost.")),
                fetcher.getText("https://example.com/repo.json"),
            )
            assertEquals(2, sends)
        }

    @Test
    fun `this platform's own answer is no for a failure that is not a lost connection`() {
        assertEquals(false, connectionWasLost(IllegalStateException("connection reset")))
    }
}
