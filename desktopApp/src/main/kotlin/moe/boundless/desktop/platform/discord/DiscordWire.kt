package moe.boundless.desktop.platform.discord

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.presence.DiscordActivity
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The opcode and body length a frame's eight header bytes say. */
internal data class FrameHeader(
    val opcode: Int,
    val length: Int,
)

/**
 * The parts of Discord's Rich Presence wire format that need no pipe, so a test can pin them anywhere (the Swift `DiscordWire`): the
 * `activity` object, the frame header, the opcodes and the places Discord's pipe may be.
 */
internal object DiscordWire {
    /** The opcodes of a frame. */
    object Opcode {
        const val HANDSHAKE = 0
        const val FRAME = 1
        const val CLOSE = 2
        const val PING = 3
        const val PONG = 4
    }

    /** The bytes in front of every body: the opcode and the length of the body, two little endian 32 bit numbers. */
    const val HEADER_BYTES = 8

    /** Discord numbers its pipes 0 to 9 for several installs (Stable, PTB, Canary). */
    const val PIPE_COUNT = 10

    private const val WATCHING = 3

    // What Discord's validation takes: a line of two to 128 characters, at most two buttons of a label up to 32 and an address up to
    // 512 characters. One field over a limit makes Discord refuse the whole card, so a field that cannot be shown is left out instead.
    private const val MIN_LINE = 2
    private const val MAX_LINE = 128
    private const val MAX_BUTTONS = 2
    private const val MAX_BUTTON_LABEL = 32
    private const val MAX_BUTTON_URL = 512

    /** The `activity` object of SET_ACTIVITY. The type is Watching, the closest of the four Discord allows to reading. */
    fun activity(activity: DiscordActivity): JsonObject =
        buildJsonObject {
            put("type", WATCHING)
            line(activity.details)?.let { put("details", it) }
            line(activity.state)?.let { put("state", it) }
            put("instance", false)
            activity.startedAtEpochSeconds?.let { start -> put("timestamps", buildJsonObject { put("start", start) }) }
            val assets =
                buildJsonObject {
                    activity.largeImage?.let { put("large_image", it) }
                    line(activity.largeText)?.let { put("large_text", it) }
                    activity.smallImage?.let { put("small_image", it) }
                    line(activity.smallText)?.let { put("small_text", it) }
                }
            if (assets.isNotEmpty()) put("assets", assets)
            val buttons =
                activity.buttons
                    .filter { it.label.length in 1..MAX_BUTTON_LABEL && it.url.length in 1..MAX_BUTTON_URL }
                    .take(MAX_BUTTONS)
            if (buttons.isNotEmpty()) {
                put(
                    "buttons",
                    JsonArray(
                        buttons.map { button ->
                            buildJsonObject {
                                put("label", button.label)
                                put("url", button.url)
                            }
                        },
                    ),
                )
            }
        }

    // A line that is too short is left out; a long one is cut, and never between the two halves of a surrogate pair.
    private fun line(text: String?): String? =
        text
            ?.takeIf { it.trim().length >= MIN_LINE }
            ?.take(MAX_LINE)
            ?.dropLastWhile { it.isHighSurrogate() }

    /** The handshake Discord answers with READY. */
    fun handshake(applicationId: String): JsonObject =
        buildJsonObject {
            put("v", 1)
            put("client_id", applicationId)
        }

    /** The SET_ACTIVITY command; a null [activity] takes the activity away. */
    fun setActivity(
        processId: Long,
        activity: JsonObject?,
        nonce: String,
    ): JsonObject =
        buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            put(
                "args",
                buildJsonObject {
                    put("pid", processId)
                    put("activity", activity ?: JsonNull)
                },
            )
            put("nonce", nonce)
        }

    /** A frame: the opcode and the length of [body] as two little endian 32 bit numbers, then the body. */
    fun frame(
        opcode: Int,
        body: ByteArray,
    ): ByteArray =
        ByteBuffer
            .allocate(HEADER_BYTES + body.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(opcode)
            .putInt(body.size)
            .put(body)
            .array()

    /** A frame whose body is the text of [json]. */
    fun frame(
        opcode: Int,
        json: JsonElement,
    ): ByteArray = frame(opcode, json.toString().encodeToByteArray())

    /** The opcode and body length [bytes] (the eight header bytes) say, or null for anything else, a length over two gigabytes included. */
    fun header(bytes: ByteArray): FrameHeader? {
        if (bytes.size != HEADER_BYTES) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val opcode = buffer.getInt()
        val length = buffer.getInt()
        return if (opcode < 0 || length < 0) null else FrameHeader(opcode, length)
    }

    /** The pipes Discord may listen on, in the order they are tried: `\\.\pipe\discord-ipc-0` to `discord-ipc-9`. */
    fun pipeNames(): List<String> = List(PIPE_COUNT) { """\\.\pipe\discord-ipc-$it""" }

    /** A text field of [json], or null. */
    fun text(
        json: JsonObject,
        name: String,
    ): String? = (json[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
