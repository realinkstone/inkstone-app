package moe.boundless.desktop.platform.discord

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.presence.DiscordActivity
import moe.boundless.feature.shell.presence.DiscordIpc
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** The waits of the client, all short in a test. */
internal data class DiscordTiming(
    /** How long one frame of the handshake may take to arrive. */
    val stepMillis: Long = 2_000,
    /** How often a connected client looks for a ping or a close. */
    val pollMillis: Long = 250,
    /** How often a client with an activity to show tries to find a Discord that was not running. */
    val retryMillis: Long = 15_000,
    /** The sleep between two looks at a pipe that has nothing to read yet. */
    val stepPollMillis: Long = 10,
)

/**
 * A client for Discord's local Rich Presence pipe, written against Discord's published wire format (a handshake and length prefixed
 * JSON frames over `\\.\pipe\discord-ipc-N`, `docs.discord.com/developers/topics/rpc`) and the same in behaviour as the Mac client.
 * Nothing leaves the PC but what Discord's own app receives on this machine.
 *
 * Everything runs in one worker, so there is one place that touches the connection, and a caller returns at once: a slow handshake
 * never holds up the reader. A connect that finds no pipe, a dropped pipe or a write that fails leaves the client disconnected and
 * the next call connects again. Unlike the Mac client, a client that has an activity to show and found no Discord looks again about
 * every [DiscordTiming.retryMillis], so the card appears when Discord starts later, and it sends the latest activity again after
 * every reconnect.
 */
internal class DiscordIpcClient(
    private val connector: PipeConnector,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit = {},
    private val pipeNames: List<String> = DiscordWire.pipeNames(),
    private val processId: Long = ProcessHandle.current().pid(),
    private val timing: DiscordTiming = DiscordTiming(),
    private val nanoTime: () -> Long = System::nanoTime,
) : DiscordIpc {
    private sealed interface Command {
        data class Show(
            val activity: DiscordActivity,
        ) : Command

        data object Clear : Command

        data object Tick : Command

        class Shutdown(
            val done: CompletableDeferred<Unit>,
        ) : Command
    }

    private class Frame(
        val opcode: Int,
        val body: ByteArray,
    ) {
        val json: JsonObject? get() = runCatching { Json.parseToJsonElement(body.decodeToString()) as? JsonObject }.getOrNull()
    }

    private val commands = Channel<Command>(Channel.UNLIMITED)
    private val tickQueued = AtomicBoolean(false)

    // Everything below belongs to the worker.
    private var connection: PipeConnection? = null
    private var wanted: DiscordActivity? = null
    private var retryAt = nanoTime()
    private var ticker: Job? = null
    private var lastRejection: String? = null

    init {
        scope.launch { work() }
    }

    override suspend fun setActivity(activity: DiscordActivity) {
        commands.trySend(Command.Show(activity))
    }

    override suspend fun clearActivity() {
        commands.trySend(Command.Clear)
    }

    /** Takes the activity away and closes the pipe, within [timeoutMillis]: the app is ending and must not be slowed. */
    suspend fun shutdown(timeoutMillis: Long) {
        val done = CompletableDeferred<Unit>()
        if (commands.trySend(Command.Shutdown(done)).isFailure) return
        withTimeoutOrNull(timeoutMillis) { done.await() }
    }

    private suspend fun work() {
        try {
            for (command in commands) {
                if (command is Command.Shutdown) {
                    shutDown(command.done)
                    return
                }
                // A failure of the platform call leaves the client disconnected; the worker itself never ends on one.
                runDetached(onFailure = { disconnect() }) {
                    when (command) {
                        is Command.Show -> show(command.activity)
                        Command.Clear -> clear()
                        else -> tick()
                    }
                }
                updateTicker()
            }
        } finally {
            // The worker also ends when its scope is cancelled: the pipe handle never outlives it.
            disconnect()
        }
    }

    private suspend fun show(activity: DiscordActivity) {
        wanted = activity
        // A close that is already waiting is noticed before the write, so the write goes to a live pipe.
        drain()
        publish()
    }

    private fun clear() {
        wanted = null
        if (connection != null) send(null)
    }

    private suspend fun tick() {
        tickQueued.set(false)
        if (connection != null) {
            drain()
            return
        }
        // A difference, not a comparison: the nano clock has an arbitrary origin.
        if (wanted == null || nanoTime() - retryAt < 0) return
        if (pipeNames.any(connector::exists)) publish()
        retryAt = nanoTime() + timing.retryMillis * NANOS_PER_MILLI
    }

    private fun shutDown(done: CompletableDeferred<Unit>) {
        wanted = null
        if (connection != null) send(null)
        disconnect()
        ticker?.cancel()
        commands.close()
        done.complete(Unit)
    }

    // Sends the activity that is wanted, connecting first. A write that fails is tried once more on a fresh connection, because
    // Discord may have been restarted since the last look at the pipe.
    private suspend fun publish() {
        val activity = wanted ?: return
        val json = DiscordWire.activity(activity)
        repeat(ATTEMPTS) {
            if (!ensureConnected()) {
                retryAt = nanoTime() + timing.retryMillis * NANOS_PER_MILLI
                return
            }
            if (send(json)) return
        }
    }

    // The ticker runs only while there is something to watch: a pipe to listen to or an activity waiting for a Discord.
    private fun updateTicker() {
        val needed = connection != null || wanted != null
        if (needed && ticker == null) {
            ticker =
                scope.launch {
                    while (true) {
                        delay(timing.pollMillis)
                        if (tickQueued.compareAndSet(false, true)) commands.trySend(Command.Tick)
                    }
                }
        } else if (!needed) {
            ticker?.cancel()
            ticker = null
        }
    }

    // MARK: connecting

    private suspend fun ensureConnected(): Boolean {
        if (connection != null) return true
        for (name in pipeNames) {
            val pipe = connector.open(name) ?: continue
            var adopted = false
            try {
                if (handshake(pipe)) {
                    connection = pipe
                    adopted = true
                    return true
                }
            } finally {
                // A handshake that fails, throws or is cancelled leaves no handle behind.
                if (!adopted) closeQuietly(pipe)
            }
        }
        return false
    }

    // The handshake frame, then frames until Discord's READY arrives or a wait gives up.
    private suspend fun handshake(pipe: PipeConnection): Boolean {
        if (!pipe.write(DiscordWire.frame(DiscordWire.Opcode.HANDSHAKE, DiscordWire.handshake(APPLICATION_ID)))) return false
        repeat(MAX_HANDSHAKE_FRAMES) {
            val frame = readFrame(pipe, timing.stepMillis) ?: return false
            if (frame.opcode == DiscordWire.Opcode.CLOSE) return false
            val json = frame.json ?: return@repeat
            if (DiscordWire.text(json, "cmd") == "DISPATCH" && DiscordWire.text(json, "evt") == "READY") return true
        }
        return false
    }

    // MARK: frames

    // After READY the pipe is only read to answer a ping, to notice that Discord closed it and to hear a command refused.
    private suspend fun drain() {
        val pipe = connection ?: return
        while (true) {
            val waiting = pipe.available()
            if (waiting < 0) return disconnect()
            if (waiting == 0) return
            val frame = readFrame(pipe, timing.stepMillis) ?: return disconnect()
            handle(pipe, frame)
            if (connection == null) return
        }
    }

    private fun handle(
        pipe: PipeConnection,
        frame: Frame,
    ) {
        when (frame.opcode) {
            DiscordWire.Opcode.CLOSE -> {
                disconnect()
            }

            DiscordWire.Opcode.PING -> {
                if (!pipe.write(DiscordWire.frame(DiscordWire.Opcode.PONG, frame.body))) disconnect()
            }

            else -> {
                val json = frame.json ?: return
                if (DiscordWire.text(json, "evt") != "ERROR") return
                val data = json["data"] as? JsonObject
                reject(DiscordWire.text(json, "cmd") ?: "?", data?.let { DiscordWire.text(it, "message") } ?: "unknown")
            }
        }
    }

    // A refusal is kept in the error journal once, so a card Discord keeps refusing does not fill it.
    private fun reject(
        command: String,
        message: String,
    ) {
        val line = "Discord presence: $command rejected: $message"
        if (line == lastRejection) return
        lastRejection = line
        log(line)
    }

    private fun send(activity: JsonObject?): Boolean {
        val pipe = connection ?: return false
        val payload = DiscordWire.setActivity(processId, activity, UUID.randomUUID().toString())
        if (pipe.write(DiscordWire.frame(DiscordWire.Opcode.FRAME, payload))) return true
        disconnect()
        return false
    }

    private fun disconnect() {
        val pipe = connection
        connection = null
        if (pipe != null) closeQuietly(pipe)
    }

    // A handle that will not close is dropped all the same: the client must not keep a dead pipe as its connection.
    private fun closeQuietly(pipe: PipeConnection) {
        runCatching { pipe.close() }
    }

    private suspend fun readFrame(
        pipe: PipeConnection,
        timeoutMillis: Long,
    ): Frame? {
        val head = readBytes(pipe, DiscordWire.HEADER_BYTES, timeoutMillis) ?: return null
        val header = DiscordWire.header(head) ?: return null
        if (header.length > MAX_FRAME_BYTES) return null
        val body = if (header.length == 0) ByteArray(0) else readBytes(pipe, header.length, timeoutMillis) ?: return null
        return Frame(header.opcode, body)
    }

    // Waits for [count] bytes by looking at the pipe every few milliseconds, never by a read that would block the pipe's writes.
    private suspend fun readBytes(
        pipe: PipeConnection,
        count: Int,
        timeoutMillis: Long,
    ): ByteArray? {
        val deadline = nanoTime() + timeoutMillis * NANOS_PER_MILLI
        while (true) {
            val waiting = pipe.available()
            if (waiting < 0) return null
            if (waiting >= count) return pipe.read(count)
            if (nanoTime() - deadline >= 0) return null
            delay(timing.stepPollMillis)
        }
    }

    companion object {
        /** The application id of "Boundless Reader" in the Discord Developer Portal. */
        const val APPLICATION_ID = "1541847098884886691"

        private const val MAX_HANDSHAKE_FRAMES = 8
        private const val MAX_FRAME_BYTES = 1 shl 20
        private const val ATTEMPTS = 2
        private const val NANOS_PER_MILLI = 1_000_000L
    }
}
