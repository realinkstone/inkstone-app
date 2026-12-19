package moe.boundless.desktop.platform.discord

import kotlinx.serialization.json.JsonObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * An in-memory pipe for tests that need no Windows: a Discord that answers a handshake with READY, a write that can be made to fail
 * after the handshake or to throw, and a close that can be made to throw. Everything the client wrote is kept, and so is the number of
 * times it was closed.
 */
internal class ScriptedPipe(
    private val failWritesAfterHandshake: Boolean = false,
    private val failClose: Boolean = false,
    private val throwOnWrite: Boolean = false,
) : PipeConnection {
    private var pending = ByteArray(0)
    private val closes = AtomicInteger()

    /** The frames the client wrote, as opcode and text. */
    val written = CopyOnWriteArrayList<Received>()

    /** How many times the client closed this pipe. */
    val closeCount: Int get() = closes.get()

    /** The `activity` of every SET_ACTIVITY the client wrote, as JSON text, `null` for a clear. */
    val activities: List<String>
        get() =
            written
                .filter { it.opcode == DiscordWire.Opcode.FRAME }
                .mapNotNull { it.json }
                .filter { DiscordWire.text(it, "cmd") == "SET_ACTIVITY" }
                .map { ((it["args"] as JsonObject)["activity"]).toString() }

    @Synchronized
    override fun available(): Int = if (closes.get() > 0) -1 else pending.size

    @Synchronized
    override fun read(count: Int): ByteArray? {
        if (pending.size < count) return null
        val out = pending.copyOfRange(0, count)
        pending = pending.copyOfRange(count, pending.size)
        return out
    }

    @Synchronized
    override fun write(bytes: ByteArray): Boolean {
        if (throwOnWrite) error("the pipe broke")
        if (failWritesAfterHandshake && written.isNotEmpty()) return false
        val header = DiscordWire.header(bytes.copyOfRange(0, DiscordWire.HEADER_BYTES)) ?: return false
        written += Received(header.opcode, bytes.copyOfRange(DiscordWire.HEADER_BYTES, bytes.size).decodeToString())
        if (header.opcode == DiscordWire.Opcode.HANDSHAKE) {
            pending +=
                DiscordWire.frame(
                    DiscordWire.Opcode.FRAME,
                    """{"cmd":"DISPATCH","data":{"v":1},"evt":"READY","nonce":null}""".encodeToByteArray(),
                )
        }
        return true
    }

    override fun close() {
        closes.incrementAndGet()
        if (failClose) error("the handle would not close")
    }
}

/** A connector that hands out [pipes] in order, whatever the name, and counts the opens. */
internal class ScriptedPipes(
    private val pipes: List<ScriptedPipe>,
) : PipeConnector {
    private val opened = AtomicInteger()

    /** How many pipes have been opened. */
    val opens: Int get() = opened.get()

    override fun open(name: String): PipeConnection? = pipes.getOrNull(opened.getAndIncrement())

    override fun exists(name: String): Boolean = opened.get() < pipes.size
}
