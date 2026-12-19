package moe.boundless.core.network

import kotlin.test.Test
import kotlin.test.assertEquals

/** The OkHttp dispatcher queues what is past a host's limit, so a request does not spend its timeout waiting inside the engine. */
class OkHttpDispatcherTest {
    @Test
    fun `the dispatcher allows six requests a host and 128 in all`() {
        val dispatcher = transportDispatcher()

        assertEquals(TRANSPORT_MAX_REQUESTS_PER_HOST, dispatcher.maxRequestsPerHost)
        assertEquals(6, dispatcher.maxRequestsPerHost)
        assertEquals(128, dispatcher.maxRequests)
    }
}
