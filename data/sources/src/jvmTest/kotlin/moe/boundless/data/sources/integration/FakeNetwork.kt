package moe.boundless.data.sources.integration

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpFetcher
import moe.boundless.core.network.HttpTextResponse
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The whole network of an integration test. It stands behind both seams the app has, the source transport and the plain
 * fetcher the catalog reads, so one list holds every request in the order it arrived. Handlers run on real threads, so
 * the lists are thread safe, which the shared `FakeHttpTransport` is not.
 */
internal class FakeNetwork :
    HttpTransport,
    HttpFetcher {
    private class Route(
        val prefix: String,
        val respond: suspend (TransportRequest) -> Outcome<TransportResponse>,
    )

    private val routes = CopyOnWriteArrayList<Route>()

    /** Every request that reached the network, in arrival order. */
    val requests = CopyOnWriteArrayList<TransportRequest>()

    /** Answers requests whose address starts with [prefix]. A route added later wins over an earlier one. */
    fun route(
        prefix: String,
        respond: suspend (TransportRequest) -> Outcome<TransportResponse>,
    ) {
        routes.add(0, Route(prefix, respond))
    }

    /** Answers requests whose address starts with [prefix] with a fixed text. */
    fun serve(
        prefix: String,
        body: String,
        status: Int = 200,
        headers: Map<String, String> = emptyMap(),
    ) = route(prefix) { FakeHttpTransport.ok(body, status, headers) }

    /** The requests whose address starts with [prefix]. */
    fun requestsTo(prefix: String): List<TransportRequest> = requests.filter { it.url.startsWith(prefix) }

    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
        requests += request
        val route = routes.firstOrNull { request.url.startsWith(it.prefix) }
        return route?.respond?.invoke(request) ?: FakeHttpTransport.ok("not found", status = 404)
    }

    override fun recycleConnections() = Unit

    override suspend fun getText(url: String): Outcome<HttpTextResponse> =
        when (val result = execute(TransportRequest(method = "GET", url = url))) {
            is Outcome.Success -> Outcome.Success(HttpTextResponse(result.value.status, result.value.body.decodeToString()))
            is Outcome.Failure -> result
        }
}

/** An [ErrorLog] that is safe to write from the engine's threads and to read from the test's. */
internal class ThreadSafeErrorLog : ErrorLog {
    data class Entry(
        val message: String,
        val level: LogLevel,
        val source: String? = null,
    )

    val entries = CopyOnWriteArrayList<Entry>()

    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
        entries += Entry(message, level, source)
    }

    /** The entries of one level, as their messages. */
    fun messages(level: LogLevel): List<String> = entries.filter { it.level == level }.map { it.message }
}
