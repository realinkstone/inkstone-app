package moe.boundless.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.request.HttpRequestData
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope

/**
 * A mock engine that runs on the test scheduler, so a request that never answers is cut off by virtual time and not by a
 * wall clock the test would have to wait for.
 */
internal fun TestScope.mockEngine(handler: MockRequestHandler): MockEngine {
    val config =
        MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(testScheduler)
            reuseHandlers = true
            addHandler(handler)
        }
    return MockEngine(config)
}

/** A transport over [engine] whose retired clients are closed on this test's clock. */
internal fun TestScope.transportOver(engine: MockEngine): KtorHttpTransport =
    KtorHttpTransport(createClient = { createTransportClient(engine) }, scope = backgroundScope)

/** The text a request carried, or null when it had no text body. */
internal val HttpRequestData.bodyText: String? get() = (body as? TextContent)?.text

/** True when the request carried no body at all. */
internal val HttpRequestData.hasNoBody: Boolean get() = body is OutgoingContent.NoContent
