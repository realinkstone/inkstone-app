package moe.boundless.data.backup.json

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import kotlin.random.Random

/** Line and paragraph separators, built at run time because the formatter rewrites a unicode escape for them into the raw character. */
internal val LS: Char = 0x2028.toChar()
internal val PS: Char = 0x2029.toChar()

/** The byte order mark as a char. */
internal val BOM_CHAR: Char = 0xFEFF.toChar()

/** A tokenizer over [text]. */
internal fun tokenizerOf(
    text: String,
    limits: JsonLimits = JsonLimits(),
): JsonTokenizer = JsonTokenizer(Buffer().writeUtf8(text), limits)

/** A source that hands out at most [chunk] bytes per read, so the tokenizer's refills are exercised. */
internal fun trickle(
    text: String,
    chunk: Int,
): BufferedSource {
    val data = Buffer().writeUtf8(text)
    return object : Source {
        override fun read(
            sink: Buffer,
            byteCount: Long,
        ): Long = data.read(sink, minOf(byteCount, chunk.toLong()))

        override fun timeout(): Timeout = Timeout.NONE

        override fun close() = Unit
    }.buffer()
}

/** Runs [block] and, when it fails, reports [seed] so the run can be repeated. */
internal fun <T> withSeed(
    seed: Long,
    block: (Random) -> T,
): T =
    try {
        block(Random(seed))
    } catch (e: Throwable) {
        throw AssertionError("seed $seed: ${e.message}", e)
    }

/** Random JSON, with text that uses every escape form. */
internal class RandomJson(
    private val random: Random,
) {
    private val alphabet =
        listOf(
            "a",
            "Z",
            "0",
            " ",
            "é",
            "ß",
            "龍",
            "😀",
            "$LS",
            "$PS",
            "ك",
            "/",
            "'",
            "\u007f",
            "\u0000",
            "\u001f",
            "\n",
            "\t",
            "\"",
            "\\",
        )

    fun string(maxLength: Int = 12): String {
        val length = random.nextInt(maxLength + 1)
        val out = StringBuilder()
        repeat(length) {
            if (random.nextInt(40) == 0) out.append(randomSurrogateOrLone()) else out.append(alphabet[random.nextInt(alphabet.size)])
        }
        return out.toString()
    }

    private fun randomSurrogateOrLone(): String =
        when (random.nextInt(3)) {
            0 -> "\uD83D"
            1 -> "\uDE00"
            else -> "😀"
        }

    @OptIn(ExperimentalSerializationApi::class)
    fun number(): JsonElement {
        val text = StringBuilder()
        if (random.nextBoolean()) text.append('-')
        if (random.nextInt(4) ==
            0
        ) {
            text.append('0')
        } else {
            text.append(random.nextInt(1, 10)).append(random.nextLong(0, 1_000_000_000_000_000_000L))
        }
        if (random.nextInt(3) == 0) text.append('.').append(random.nextInt(0, 1_000_000).toString().padStart(6, '0'))
        if (random.nextInt(4) == 0) {
            text.append(if (random.nextBoolean()) 'e' else 'E')
            when (random.nextInt(3)) {
                0 -> text.append('+')
                1 -> text.append('-')
            }
            text.append(random.nextInt(0, 400))
        }
        return JsonUnquotedLiteral(text.toString())
    }

    fun element(depth: Int = 0): JsonElement {
        val choices = if (depth >= MAX_BUILD_DEPTH) SCALARS else CONTAINERS + SCALARS
        return when (choices[random.nextInt(choices.size)]) {
            OBJECT -> {
                val members = LinkedHashMap<String, JsonElement>()
                repeat(random.nextInt(5)) { members[string(6)] = element(depth + 1) }
                JsonObject(members)
            }

            ARRAY -> {
                JsonArray(List(random.nextInt(5)) { element(depth + 1) })
            }

            STRING -> {
                JsonPrimitive(if (random.nextInt(10) == 0) longString() else string())
            }

            NUMBER -> {
                number()
            }

            BOOL -> {
                JsonPrimitive(random.nextBoolean())
            }

            else -> {
                JsonNull
            }
        }
    }

    /** [inner] wrapped in [levels] containers, to reach the depth cap from either side. */
    fun nested(
        levels: Int,
        inner: JsonElement,
    ): JsonElement {
        var current = inner
        repeat(levels) { level -> current = if (level % 2 == 0) JsonArray(listOf(current)) else JsonObject(mapOf("k" to current)) }
        return current
    }

    private fun longString(): String {
        val unit = string(40)
        return unit.repeat(random.nextInt(200, 1500))
    }

    /** [element] as text, with random whitespace and random escape styles. */
    fun text(element: JsonElement): String = StringBuilder().also { write(it, element) }.toString()

    private fun write(
        out: StringBuilder,
        element: JsonElement,
    ) {
        when (element) {
            is JsonObject -> {
                out.append('{')
                var first = true
                for ((key, value) in element) {
                    if (!first) out.append(',')
                    first = false
                    space(out)
                    quoted(out, key)
                    space(out)
                    out.append(':')
                    space(out)
                    write(out, value)
                    space(out)
                }
                out.append('}')
            }

            is JsonArray -> {
                out.append('[')
                var first = true
                for (item in element) {
                    if (!first) out.append(',')
                    first = false
                    space(out)
                    write(out, item)
                    space(out)
                }
                out.append(']')
            }

            is JsonNull -> {
                out.append("null")
            }

            is JsonPrimitive -> {
                if (element.isString) quoted(out, element.content) else out.append(element.content)
            }
        }
    }

    private fun space(out: StringBuilder) {
        if (random.nextInt(4) == 0) out.append(listOf(" ", "\n", "\t", "\r\n", "  ")[random.nextInt(5)])
    }

    private fun quoted(
        out: StringBuilder,
        text: String,
    ) {
        out.append('"')
        for (c in text) {
            when {
                c == '"' -> {
                    out.append(if (random.nextBoolean()) "\\\"" else "\\u0022")
                }

                c == '\\' -> {
                    out.append(if (random.nextBoolean()) "\\\\" else "\\u005c")
                }

                c == '/' && random.nextInt(3) == 0 -> {
                    out.append("\\/")
                }

                c == '\n' -> {
                    out.append(if (random.nextBoolean()) "\\n" else "\\u000A")
                }

                c == '\t' -> {
                    out.append("\\t")
                }

                c == '\b' -> {
                    out.append("\\b")
                }

                c == '\u000C' -> {
                    out.append("\\f")
                }

                c == '\r' -> {
                    out.append("\\r")
                }

                c < ' ' -> {
                    out.append("\\u" + c.code.toString(16).padStart(4, '0'))
                }

                c.isSurrogate() -> {
                    out.append(
                        "\\u" +
                            c.code
                                .toString(16)
                                .padStart(4, '0')
                                .uppercase(),
                    )
                }

                random.nextInt(12) == 0 -> {
                    out.append("\\u" + c.code.toString(16).padStart(4, '0'))
                }

                else -> {
                    out.append(c)
                }
            }
        }
        out.append('"')
    }

    private companion object {
        const val MAX_BUILD_DEPTH = 6
        const val OBJECT = 0
        const val ARRAY = 1
        const val STRING = 2
        const val NUMBER = 3
        const val BOOL = 4
        const val NULL = 5
        val CONTAINERS = listOf(OBJECT, ARRAY, OBJECT, ARRAY)
        val SCALARS = listOf(STRING, NUMBER, BOOL, NULL, STRING)
    }
}
