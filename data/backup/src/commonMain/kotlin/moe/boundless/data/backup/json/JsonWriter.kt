package moe.boundless.data.backup.json

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okio.BufferedSink

/**
 * Writes compact JSON to [sink] as the caller walks the structure, so nothing larger than one record is ever held.
 * Integers are written as integer literals (Dart's `as int` fails on `120000.0`), a double that is not finite as `null`,
 * and a lone surrogate as an escape so the text stays valid and reads back to the same string.
 */
internal class JsonWriter(
    private val sink: BufferedSink,
) {
    private var depth = 0
    private var notFirst = BooleanArray(INITIAL_DEPTH)
    private var afterName = false

    fun beginObject() {
        prefix()
        sink.writeByte('{'.code)
        push()
    }

    fun endObject() {
        pop()
        sink.writeByte('}'.code)
    }

    fun beginArray() {
        prefix()
        sink.writeByte('['.code)
        push()
    }

    fun endArray() {
        pop()
        sink.writeByte(']'.code)
    }

    /** Writes the name of the next member of the current object. */
    fun name(name: String) {
        check(!afterName) { "A name must be followed by a value." }
        prefix()
        writeQuoted(name)
        sink.writeByte(':'.code)
        afterName = true
    }

    fun value(text: String) {
        prefix()
        writeQuoted(text)
    }

    fun value(number: Long) {
        prefix()
        sink.writeDecimalLong(number)
    }

    fun value(number: Int) = value(number.toLong())

    fun value(flag: Boolean) {
        prefix()
        sink.writeUtf8(if (flag) "true" else "false")
    }

    /** A double as its shortest round trip text, or `null` for NaN and the infinities, which JSON cannot hold. */
    fun value(number: Double) {
        if (number.isFinite()) {
            prefix()
            sink.writeUtf8(number.toString())
        } else {
            nullValue()
        }
    }

    fun nullValue() {
        prefix()
        sink.writeUtf8("null")
    }

    /** A number kept as the text it was read as. */
    fun numberText(text: String) {
        prefix()
        sink.writeUtf8(text)
    }

    fun valueOrNull(text: String?) {
        if (text == null) nullValue() else value(text)
    }

    /** Writes a whole tree, member order kept. */
    fun element(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                beginObject()
                for ((key, member) in element) {
                    name(key)
                    element(member)
                }
                endObject()
            }

            is JsonArray -> {
                beginArray()
                for (item in element) element(item)
                endArray()
            }

            is JsonNull -> {
                nullValue()
            }

            is JsonPrimitive -> {
                if (element.isString) value(element.content) else numberText(element.content)
            }
        }
    }

    private fun prefix() {
        if (afterName) {
            afterName = false
            return
        }
        if (depth > 0) {
            if (notFirst[depth]) sink.writeByte(','.code)
            notFirst[depth] = true
        }
    }

    private fun push() {
        depth++
        if (depth >= notFirst.size) notFirst = notFirst.copyOf(notFirst.size * 2)
        notFirst[depth] = false
    }

    private fun pop() {
        check(depth > 0 && !afterName) { "Nothing to close." }
        depth--
    }

    private fun writeQuoted(text: String) {
        sink.writeByte('"'.code)
        var run = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val escape: String? =
                when {
                    c == '"' -> "\\\""
                    c == '\\' -> "\\\\"
                    c == '\n' -> "\\n"
                    c == '\r' -> "\\r"
                    c == '\t' -> "\\t"
                    c == '\b' -> "\\b"
                    c == '\u000C' -> "\\f"
                    c < ' ' -> unicodeEscape(c)
                    c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate() -> null
                    c.isSurrogate() -> unicodeEscape(c)
                    else -> null
                }
            if (escape == null) {
                // A valid pair is two chars of one run.
                i += if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) 2 else 1
            } else {
                if (i > run) sink.writeUtf8(text, run, i)
                sink.writeUtf8(escape)
                i++
                run = i
            }
        }
        if (text.length > run) sink.writeUtf8(text, run, text.length)
        sink.writeByte('"'.code)
    }

    private fun unicodeEscape(c: Char): String {
        val hex = c.code.toString(HEX_BASE).padStart(HEX_DIGITS, '0')
        return "\\u$hex"
    }

    private companion object {
        const val INITIAL_DEPTH = 16
        const val HEX_BASE = 16
        const val HEX_DIGITS = 4
    }
}
