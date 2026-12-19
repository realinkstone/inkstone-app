package moe.boundless.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.commonModule
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionRecycleTest {
    private val HttpClient.isOpen: Boolean get() = coroutineContext[Job]!!.isActive

    private class Factory(
        private val build: () -> HttpClient,
    ) {
        val clients = mutableListOf<HttpClient>()

        fun create(): HttpClient = build().also { clients += it }
    }

    @Test
    fun `recycling builds a fresh client from the same configuration`() =
        runTest {
            val engine = mockEngine { respond("ok") }
            val factory = Factory { createTransportClient(engine) }
            val transport = KtorHttpTransport(factory::create, backgroundScope)
            assertEquals(1, factory.clients.size)

            transport.recycleConnections()

            assertEquals(2, factory.clients.size)
            assertNotSame(factory.clients[0], factory.clients[1])
        }

    @Test
    fun `the retired client stays open for 30 seconds`() =
        runTest {
            val factory = Factory { createTransportClient(mockEngine { respond("ok") }) }
            val transport = KtorHttpTransport(factory::create, backgroundScope)
            transport.recycleConnections()

            advanceTimeBy(29.seconds)
            runCurrent()

            assertTrue(factory.clients[0].isOpen)
            assertTrue(factory.clients[1].isOpen)
        }

    @Test
    fun `the retired client is closed after 30 seconds and the new one is not`() =
        runTest {
            val factory = Factory { createTransportClient(mockEngine { respond("ok") }) }
            val transport = KtorHttpTransport(factory::create, backgroundScope)
            transport.recycleConnections()

            advanceTimeBy(30.seconds)
            runCurrent()

            assertFalse(factory.clients[0].isOpen)
            assertTrue(factory.clients[1].isOpen)
        }

    @Test
    fun `a request already in flight finishes on the old client`() =
        runTest {
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val engine =
                mockEngine {
                    gate.await()
                    respond("late")
                }
            val factory = Factory { createTransportClient(engine) }
            val transport = KtorHttpTransport(factory::create, backgroundScope)
            var outcome: Outcome<TransportResponse>? = null
            launch { outcome = transport.execute(TransportRequest("GET", "https://example.com/a")) }
            runCurrent()

            transport.recycleConnections()
            gate.complete(Unit)
            runCurrent()

            val response = assertIs<Outcome.Success<TransportResponse>>(outcome).value
            assertEquals("late", response.body.decodeToString())
        }

    @Test
    fun `a request after recycling uses the new client`() =
        runTest {
            val used = mutableListOf<Int>()
            var generation = 0
            val factory =
                Factory {
                    val id = ++generation
                    createTransportClient(
                        mockEngine {
                            used += id
                            respond("ok")
                        },
                    )
                }
            val transport = KtorHttpTransport(factory::create, backgroundScope)

            transport.execute(TransportRequest("GET", "https://example.com/a"))
            transport.recycleConnections()
            transport.execute(TransportRequest("GET", "https://example.com/a"))

            assertEquals(listOf(1, 2), used)
        }

    @Test
    fun `recycling twice closes both retired clients`() =
        runTest {
            val factory = Factory { createTransportClient(mockEngine { respond("ok") }) }
            val transport = KtorHttpTransport(factory::create, backgroundScope)

            transport.recycleConnections()
            transport.recycleConnections()
            advanceTimeBy(30.seconds)
            runCurrent()

            assertEquals(3, factory.clients.size)
            assertFalse(factory.clients[0].isOpen)
            assertFalse(factory.clients[1].isOpen)
            assertTrue(factory.clients[2].isOpen)
        }

    @Test
    fun `a request that times out on the old client does not break the new one`() =
        runTest {
            val factory = Factory { createTransportClient(mockEngine { awaitCancellation() }) }
            val transport = KtorHttpTransport(factory::create, backgroundScope)
            transport.recycleConnections()

            val outcome = transport.execute(TransportRequest("GET", "https://example.com/a", timeoutMillis = 500))

            assertEquals(AppError.Network("The request timed out."), assertIs<Outcome.Failure>(outcome).error)
        }

    @Test
    fun `the module gives the fetcher and the transport clients of their own`() {
        val app =
            koinApplication {
                modules(commonModule, networkModule, module { single(UserAgentQualifier) { "Test/1.0" } })
            }
        val koin = app.koin
        val fetcher = koin.get<HttpFetcher>()
        val transport = koin.get<HttpTransport>()
        val fetcherClient = koin.get<HttpClient>()

        transport.recycleConnections()

        assertTrue(fetcherClient.isOpen)
        assertIs<KtorHttpFetcher>(fetcher)
        assertIs<KtorHttpTransport>(transport)
        app.close()
    }
}
