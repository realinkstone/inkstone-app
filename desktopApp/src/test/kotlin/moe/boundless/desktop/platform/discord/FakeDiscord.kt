package moe.boundless.desktop.platform.discord

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** One frame the fake Discord received. */
internal class Received(
    val opcode: Int,
    val text: String,
) {
    val json: JsonObject? get() = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
}

/**
 * A Discord for tests: a named pipe server that speaks the Rich Presence protocol. It answers the handshake with READY, records the
 * frames it gets, answers SET_ACTIVITY the way Discord does (or with an ERROR when [refuse] is set), and can send a ping or hang up.
 * The pipe has a name of its own, so a test never meets a Discord that runs on the machine. It reads with the same
 * peek-then-read rule as the client, because a blocking read would hold up its own writes.
 */
internal class FakeDiscord(
    val name: String = """\\.\pipe\boundless-test-discord-${UUID.randomUUID()}""",
) : AutoCloseable {
    val received = CopyOnWriteArrayList<Received>()
    private val outbox = ConcurrentLinkedQueue<ByteArray>()
    private val connectionCount = AtomicInteger()
    private val listening = CountDownLatch(1)

    @Volatile
    private var running = false

    @Volatile
    private var hangUpWith: Boolean? = null

    /** Answers every SET_ACTIVITY with an ERROR event carrying this message, when set. */
    @Volatile
    var refuse: String? = null

    /** Reads every frame and answers none, not even the handshake, as a Discord that is frozen or still starting does. */
    @Volatile
    var silent = false

    /** How many clients have connected. */
    val connections: Int get() = connectionCount.get()

    /** The `activity` of every SET_ACTIVITY received, in order; the JSON null for a clear. */
    val activities: List<kotlinx.serialization.json.JsonElement>
        get() =
            received
                .filter { it.opcode == DiscordWire.Opcode.FRAME }
                .mapNotNull { it.json }
                .filter { DiscordWire.text(it, "cmd") == "SET_ACTIVITY" }
                .map { (it["args"] as JsonObject)["activity"] ?: JsonNull }

    /** Starts listening, and returns once the pipe exists, so a client that looks right away finds it. */
    fun start(): FakeDiscord {
        running = true
        Thread(::serve, "fake-discord").apply { isDaemon = true }.start()
        listening.await(AWAIT_SECONDS.toLong(), TimeUnit.SECONDS)
        return this
    }

    /** Sends Discord's PING with [body]. */
    fun ping(body: String) {
        outbox.add(DiscordWire.frame(DiscordWire.Opcode.PING, body.encodeToByteArray()))
    }

    /** Ends the connection the way Discord does when it quits ([sendClose]) or the way a crash does (not). A new client may follow. */
    fun hangUp(sendClose: Boolean = true) {
        hangUpWith = sendClose
    }

    /** Waits up to [seconds] for [condition], looking every few milliseconds. */
    fun await(
        seconds: Int = AWAIT_SECONDS,
        condition: () -> Boolean,
    ): Boolean {
        val deadline = System.nanoTime() + seconds * NANOS_PER_SECOND
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(POLL_MILLIS)
        }
        return condition()
    }

    override fun close() {
        running = false
        // A server blocked in ConnectNamedPipe is let go by a client that connects and leaves.
        WindowsPipes.open(name)?.close()
    }

    private fun serve() {
        val kernel = Kernel32.INSTANCE
        while (running) {
            val handle = kernel.CreateNamedPipe(name, PIPE_ACCESS_DUPLEX, PIPE_BYTE_WAIT, 1, BUFFER, BUFFER, 0, null)
            if (handle == null || handle == WinBase.INVALID_HANDLE_VALUE) {
                listening.countDown()
                return
            }
            listening.countDown()
            // False with "pipe connected" is a client that came between the two calls, which is a connection all the same.
            kernel.ConnectNamedPipe(handle, null)
            if (!running) {
                kernel.CloseHandle(handle)
                return
            }
            connectionCount.incrementAndGet()
            val pipe = HandlePipe(handle)
            try {
                conversation(pipe)
            } finally {
                kernel.DisconnectNamedPipe(handle)
                pipe.close()
            }
        }
    }

    private fun conversation(pipe: HandlePipe) {
        while (running) {
            hangUpWith?.let { withClose ->
                hangUpWith = null
                if (withClose) {
                    pipe.write(
                        DiscordWire.frame(DiscordWire.Opcode.CLOSE, """{"code":1000,"message":"bye"}""".encodeToByteArray()),
                    )
                }
                return
            }
            var next = outbox.poll()
            while (next != null) {
                if (!pipe.write(next)) return
                next = outbox.poll()
            }
            val waiting = pipe.available()
            if (waiting < 0) return
            if (waiting < DiscordWire.HEADER_BYTES) {
                Thread.sleep(IDLE_MILLIS)
                continue
            }
            val header = DiscordWire.header(pipe.read(DiscordWire.HEADER_BYTES) ?: return) ?: return
            val body = if (header.length == 0) ByteArray(0) else (readBody(pipe, header.length) ?: return)
            answer(pipe, header.opcode, body.decodeToString())
        }
    }

    private fun readBody(
        pipe: HandlePipe,
        length: Int,
    ): ByteArray? {
        val deadline = System.nanoTime() + AWAIT_SECONDS * NANOS_PER_SECOND
        while (System.nanoTime() < deadline) {
            val waiting = pipe.available()
            if (waiting < 0) return null
            if (waiting >= length) return pipe.read(length)
            Thread.sleep(IDLE_MILLIS)
        }
        return null
    }

    private fun answer(
        pipe: HandlePipe,
        opcode: Int,
        text: String,
    ) {
        val frame = Received(opcode, text)
        received += frame
        if (silent) return
        val json = frame.json
        when {
            opcode == DiscordWire.Opcode.HANDSHAKE -> {
                reply(pipe, """{"cmd":"DISPATCH","data":{"v":1,"config":{}},"evt":"READY","nonce":null}""")
            }

            opcode == DiscordWire.Opcode.FRAME && json != null && DiscordWire.text(json, "cmd") == "SET_ACTIVITY" -> {
                val nonce = json["nonce"].toString()
                val message = refuse
                if (message == null) {
                    reply(pipe, """{"cmd":"SET_ACTIVITY","data":{},"evt":null,"nonce":$nonce}""")
                } else {
                    reply(pipe, """{"cmd":"SET_ACTIVITY","data":{"code":4000,"message":"$message"},"evt":"ERROR","nonce":$nonce}""")
                }
            }
        }
    }

    private fun reply(
        pipe: HandlePipe,
        text: String,
    ) {
        pipe.write(DiscordWire.frame(DiscordWire.Opcode.FRAME, text.encodeToByteArray()))
    }

    private companion object {
        const val PIPE_ACCESS_DUPLEX = 3
        const val PIPE_BYTE_WAIT = 0
        const val BUFFER = 8192
        const val AWAIT_SECONDS = 5
        const val NANOS_PER_SECOND = 1_000_000_000L
        const val POLL_MILLIS = 10L
        const val IDLE_MILLIS = 5L
    }
}
