package moe.boundless.desktop.webview

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** What the browser said on a DevTools socket: the answer to a command, or an event. */
internal sealed interface CdpMessage {
    /** The answer to the command numbered [id]: its result, or the reason the browser refused it. */
    class Reply(
        val id: Int,
        val result: JsonObject,
        val error: String?,
    ) : CdpMessage

    /** Something that happened. [session] is empty for an event of the browser itself. */
    class Event(
        val method: String,
        val params: JsonObject,
        val session: String,
    ) : CdpMessage

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Reads one line of the socket, or null when it is neither an answer nor an event. */
        fun parse(line: String): CdpMessage? {
            val root = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return null
            val id = runCatching { root["id"]?.jsonPrimitive?.int }.getOrNull()
            if (id != null) {
                val error =
                    runCatching {
                        root["error"]
                            ?.jsonObject
                            ?.get("message")
                            ?.jsonPrimitive
                            ?.contentOrNull
                    }.getOrNull()
                val result = runCatching { root["result"]?.jsonObject }.getOrNull() ?: JsonObject(emptyMap())
                return Reply(id, result, if (root["error"] != null) error ?: "The browser refused the command." else null)
            }
            val method = runCatching { root["method"]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: return null
            val params = runCatching { root["params"]?.jsonObject }.getOrNull() ?: JsonObject(emptyMap())
            val session = runCatching { root["sessionId"]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
            return Event(method, params, session)
        }
    }
}

/** A command the browser refused, or a socket that went away. */
internal class CdpException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** A socket to a browser as the embed sniffer sees it: calls out, events back. */
internal interface CdpChannel {
    /** Completes when the socket is gone: the browser exited or the socket broke. */
    val closed: CompletableFuture<Unit>

    /** Sends [method] to the browser, or to the page of [session]. The future holds the result object, or fails with a [CdpException]. */
    fun call(
        method: String,
        params: JsonObject? = null,
        session: String? = null,
    ): CompletableFuture<JsonObject>

    /** Hears the events of [session], one handler for each. */
    fun onEvents(
        session: String,
        handler: (String, JsonObject) -> Unit,
    )

    fun forget(session: String)

    /** Hears the events of the browser itself (a page that closed or crashed). Returns the call that stops listening. */
    fun onBrowserEvents(handler: (String, JsonObject) -> Unit): () -> Unit
}

/**
 * One socket to a Chromium browser, shared by every page of it: commands go out as lines of JSON with a number and the answer
 * comes back with the same number, a page is addressed by its session, and the events of a session reach the handler it registered.
 * Handlers run on the socket's thread and only hand work on; they never wait.
 */
internal class CdpConnection private constructor() : CdpChannel {
    private val counter = AtomicInteger()
    private val pending = ConcurrentHashMap<Int, CompletableFuture<JsonObject>>()
    private val handlers = ConcurrentHashMap<String, (String, JsonObject) -> Unit>()
    private val browserHandlers = CopyOnWriteArrayList<(String, JsonObject) -> Unit>()
    private val sendLock = Any()
    private var sendTail: CompletableFuture<*> = CompletableFuture.completedFuture(null)

    @Volatile private var socket: WebSocket? = null

    /** Completes when the socket is gone: the browser exited or the socket broke. */
    override val closed = CompletableFuture<Unit>()

    /** Sends [method]. The future holds the browser's result object, or fails with a [CdpException]. */
    override fun call(
        method: String,
        params: JsonObject?,
        session: String?,
    ): CompletableFuture<JsonObject> {
        val id = counter.incrementAndGet()
        val answer = CompletableFuture<JsonObject>()
        if (closed.isDone) {
            answer.completeExceptionally(CdpException("The browser is gone."))
            return answer
        }
        pending[id] = answer
        answer.whenComplete { _, _ -> pending.remove(id) }
        val line =
            buildString {
                append("{\"id\":").append(id).append(",\"method\":").append(JsonPrimitive(method))
                if (params != null) append(",\"params\":").append(params.toString())
                if (!session.isNullOrEmpty()) append(",\"sessionId\":").append(JsonPrimitive(session))
                append('}')
            }
        send(line, answer)
        return answer
    }

    /** Hears the events of [session], one handler for each. */
    override fun onEvents(
        session: String,
        handler: (String, JsonObject) -> Unit,
    ) {
        handlers[session] = handler
    }

    override fun forget(session: String) {
        handlers.remove(session)
    }

    /** Hears the events of the browser itself (a page that closed or crashed). Returns the call that stops listening. */
    override fun onBrowserEvents(handler: (String, JsonObject) -> Unit): () -> Unit {
        browserHandlers += handler
        return { browserHandlers -= handler }
    }

    fun close() {
        runCatching { socket?.abort() }
        fail(CdpException("The connection to the browser was closed."))
    }

    // The socket takes one send at a time, so the sends line up behind each other.
    private fun send(
        line: String,
        answer: CompletableFuture<JsonObject>,
    ) {
        val target = socket
        if (target == null) {
            answer.completeExceptionally(CdpException("The browser is not connected."))
            return
        }
        synchronized(sendLock) {
            sendTail =
                sendTail.handle { _, _ -> null }.thenCompose {
                    target.sendText(line, true).whenComplete { _, error ->
                        if (error != null) answer.completeExceptionally(CdpException("The browser did not take the command.", error))
                    }
                }
        }
    }

    private fun fail(failure: CdpException) {
        pending.values.forEach { it.completeExceptionally(failure) }
        closed.complete(Unit)
    }

    private fun dispatch(line: String) {
        when (val message = CdpMessage.parse(line) ?: return) {
            is CdpMessage.Reply -> {
                val answer = pending[message.id] ?: return
                if (message.error != null) {
                    answer.completeExceptionally(CdpException(message.error))
                } else {
                    answer.complete(message.result)
                }
            }

            is CdpMessage.Event -> {
                if (message.session.isEmpty()) {
                    browserHandlers.forEach { it(message.method, message.params) }
                } else {
                    handlers[message.session]?.invoke(message.method, message.params)
                }
            }
        }
    }

    private inner class Listener : WebSocket.Listener {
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
                // A handler that throws must not stop the socket from reading the next line.
                runCatching { dispatch(line) }
            }
            webSocket.request(1)
            return null
        }

        override fun onClose(
            webSocket: WebSocket,
            statusCode: Int,
            reason: String,
        ): CompletionStage<*>? {
            fail(CdpException("The browser closed the connection."))
            return null
        }

        override fun onError(
            webSocket: WebSocket,
            error: Throwable,
        ) {
            fail(CdpException("The connection to the browser broke.", error))
        }
    }

    companion object {
        private const val CONNECT_SECONDS = 10L
        private val client: HttpClient by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(CONNECT_SECONDS)).build() }

        /** Opens the socket at [url]. Throws [CdpException] when the browser does not accept it. */
        fun connect(url: String): CdpConnection {
            val connection = CdpConnection()
            try {
                connection.socket =
                    client
                        .newWebSocketBuilder()
                        .buildAsync(URI.create(url), connection.Listener())
                        .get(CONNECT_SECONDS, TimeUnit.SECONDS)
            } catch (e: Exception) {
                throw CdpException("The browser did not accept the DevTools socket.", e)
            }
            return connection
        }
    }
}
