package moe.boundless.core.network

import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRedirect
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.cache.HttpCache
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.pluginOrNull
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TransportClientConfigTest {
    @Test
    fun `the client keeps no cookies`() =
        runTest {
            val client = createTransportClient(mockEngine { respond("ok") })

            assertNull(client.pluginOrNull(HttpCookies))
        }

    @Test
    fun `the client has no http cache`() =
        runTest {
            val client = createTransportClient(mockEngine { respond("ok") })

            assertNull(client.pluginOrNull(HttpCache))
        }

    @Test
    fun `the client adds no user agent`() =
        runTest {
            val client = createTransportClient(mockEngine { respond("ok") })

            assertNull(client.pluginOrNull(UserAgent))
        }

    @Test
    fun `the client does not follow redirects by itself`() =
        runTest {
            val client = createTransportClient(mockEngine { respond("ok") })

            assertNull(client.pluginOrNull(HttpRedirect))
        }

    @Test
    fun `the client can take a timeout on each request`() =
        runTest {
            val client = createTransportClient(mockEngine { respond("ok") })

            assertNotNull(client.pluginOrNull(HttpTimeout))
        }
}
