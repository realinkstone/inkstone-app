package moe.boundless.desktop.platform

import kotlinx.coroutines.future.await
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** A page of the browser that can be driven: where its DevTools socket is, and the address it shows. */
internal class DevToolsTarget(
    val socketUrl: String,
    val pageUrl: String,
)

/** Reads the pages of a browser that was started with a DevTools port, from `http://127.0.0.1:port/json/list`. */
internal object DevToolsDiscovery {
    private val json = Json { ignoreUnknownKeys = true }
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()

    /** The pages on [port] that can be driven, or an empty list when the browser is not answering yet. */
    suspend fun pages(port: Int): List<DevToolsTarget> {
        val request =
            HttpRequest
                .newBuilder(URI.create("http://127.0.0.1:$port/json/list"))
                .timeout(Duration.ofSeconds(3))
                .GET()
                .build()
        val text =
            try {
                http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).await().body()
            } catch (e: IOException) {
                return emptyList()
            }
        return pagesOf(text)
    }

    /** The pages in the text of a `/json/list` answer. A target that is not a page, or has no socket, is left out. */
    fun pagesOf(text: String): List<DevToolsTarget> {
        val list = runCatching { json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: return emptyList()
        return list.mapNotNull { element ->
            val target = element as? JsonObject ?: return@mapNotNull null
            if (target["type"]?.jsonPrimitive?.contentOrNull != "page") return@mapNotNull null
            val socket = target["webSocketDebuggerUrl"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            DevToolsTarget(socket, target["url"]?.jsonPrimitive?.contentOrNull.orEmpty())
        }
    }
}

/**
 * One conversation with a page of the browser over the DevTools protocol: a command goes out as a line of JSON with a number, and
 * the answer comes back with the same number. Only what the human check needs is here: run a script in the page and read its value.
 */
internal class DevToolsSession private constructor(
    private val socket: WebSocket,
    private val pending: ConcurrentHashMap<Int, CompletableFuture<JsonObject>>,
) : AutoCloseable {
    private val counter = AtomicInteger()

    /** Sends [method] with [params] and waits for its answer. Throws [IOException] when the page went away or refused the command. */
    suspend fun call(
        method: String,
        params: JsonObject = JsonObject(emptyMap()),
    ): JsonObject {
        val id = counter.incrementAndGet()
        val answer = CompletableFuture<JsonObject>()
        pending[id] = answer
        val message =
            buildJsonObject {
                put("id", id)
                put("method", method)
                put("params", params)
            }
        try {
            socket.sendText(message.toString(), true).await()
            return answer.await()
        } finally {
            pending.remove(id)
        }
    }

    /** Runs [expression] in the page and returns the text it evaluates to. A script that throws is an [IOException]. */
    suspend fun evaluate(expression: String): String {
        val result =
            call(
                "Runtime.evaluate",
                buildJsonObject {
                    put("expression", expression)
                    put("returnByValue", true)
                },
            )
        if (result["exceptionDetails"] != null) {
            throw IOException("The page's script failed: ${describe(result["exceptionDetails"])}")
        }
        val value = result["result"]?.jsonObject?.get("value")
        return (value as? JsonPrimitive)?.contentOrNull.orEmpty()
    }

    override fun close() {
        runCatching { socket.abort() }
    }

    private fun describe(details: JsonElement?): String =
        (details as? JsonObject)
            ?.get("exception")
            ?.jsonObject
            ?.get("description")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: (details as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
            ?: "unknown"

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val client: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

        /** Opens the socket at [url]. Throws [IOException] when the browser refuses it. */
        suspend fun connect(url: String): DevToolsSession {
            val pending = ConcurrentHashMap<Int, CompletableFuture<JsonObject>>()
            val listener = Listener(pending)
            val socket =
                try {
                    client.newWebSocketBuilder().buildAsync(URI.create(url), listener).await()
                } catch (e: java.util.concurrent.CompletionException) {
                    throw IOException("The browser did not accept the DevTools socket.", e)
                }
            return DevToolsSession(socket, pending)
        }

        /** The answer a socket line carries: its number and the whole object, or null for a line that answers nothing (an event). */
        internal fun answerOf(line: String): Pair<Int, JsonObject>? {
            val root = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return null
            val id = root["id"]?.jsonPrimitive?.int ?: return null
            return id to root
        }
    }

    private class Listener(
        private val pending: ConcurrentHashMap<Int, CompletableFuture<JsonObject>>,
    ) : WebSocket.Listener {
        private val text = StringBuilder()

        override fun onOpen(webSocket: WebSocket) {
            webSocket.request(1)
        }

        override fun onText(
            webSocket: WebSocket,
            data: CharSequence,
            last: Boolean,
        ): CompletionStage<*>? {
            text.append(data)
            if (last) {
                val line = text.toString()
                text.setLength(0)
                answerOf(line)?.let { (id, root) ->
                    val error =
                        root["error"]
                            ?.jsonObject
                            ?.get("message")
                            ?.jsonPrimitive
                            ?.contentOrNull
                    val answer = pending[id]
                    if (error != null) {
                        answer?.completeExceptionally(IOException("The browser refused the command: $error"))
                    } else {
                        answer?.complete(root["result"]?.jsonObject ?: JsonObject(emptyMap()))
                    }
                }
            }
            webSocket.request(1)
            return null
        }

        override fun onClose(
            webSocket: WebSocket,
            statusCode: Int,
            reason: String,
        ): CompletionStage<*>? {
            failAll(IOException("The browser window was closed."))
            return null
        }

        override fun onError(
            webSocket: WebSocket,
            error: Throwable,
        ) {
            failAll(IOException("The connection to the browser broke.", error))
        }

        private fun failAll(failure: IOException) {
            pending.values.forEach { it.completeExceptionally(failure) }
        }
    }
}
