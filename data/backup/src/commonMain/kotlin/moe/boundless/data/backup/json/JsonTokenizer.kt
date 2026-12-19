package moe.boundless.data.backup.json

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import okio.BufferedSource
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8

/**
 * A pull tokenizer over [source], in common code, because the payload is an object of arrays and the Okio stream helper
 * of kotlinx.serialization only streams a top level array. The caller drives the structure (`beginObject`, `hasNext`,
 * `nextName`, a value read, `endObject`); a value is either read ([nextString], [nextElement]) or consumed unseen
 * ([skipValue]). Only the element being read is ever held, so a pass costs the size of one record.
 *
 * Strict where Dart's `jsonDecode` is strict (commas, leading zeros, escapes, trailing text) and lenient about raw control
 * characters inside strings and invalid UTF-8, which are replaced. Numbers stay text until the caller asks. Not thread
 * safe. Throws [JsonSyntaxException] and [JsonLimitException]; the stream's own failures pass through as `IOException`.
 */
internal class JsonTokenizer(
    private val source: BufferedSource,
    private val limits: JsonLimits = JsonLimits(),
) {
    private var depth = 0
    private val inArray = BooleanArray(limits.maxDepth + 1)
    private val first = BooleanArray(limits.maxDepth + 1)
    private val counts = IntArray(limits.maxDepth + 1)

    // True between peekKind (which has consumed the comma before an element) and the read of that value.
    private var prepared = false

    /** How many [JsonElement] nodes [nextElement] has built, which tests use as the memory proxy of a pass. */
    var nodesBuilt: Long = 0
        private set

    init {
        if (source.rangeEquals(0, BOM)) source.skip(BOM.size.toLong())
    }

    /** The kind of the next value, without reading it. Consumes the whitespace and the comma before it. */
    fun peekKind(): JsonKind {
        prepareValue()
        return when (val b = peekByte()) {
            BRACE_OPEN -> JsonKind.Object
            BRACKET_OPEN -> JsonKind.Array
            QUOTE -> JsonKind.String
            LOWER_T, LOWER_F -> JsonKind.Boolean
            LOWER_N -> JsonKind.Null
            MINUS, in DIGIT_0..DIGIT_9 -> JsonKind.Number
            END_OF_FILE -> throw JsonSyntaxException("The text ends before a value.")
            else -> throw JsonSyntaxException("Unexpected character ${b.toChar()}.")
        }
    }

    /** Enters the object that is next. */
    fun beginObject() {
        startValue()
        expect(BRACE_OPEN)
        push(array = false)
    }

    /** Enters the array that is next. */
    fun beginArray() {
        startValue()
        expect(BRACKET_OPEN)
        push(array = true)
    }

    /** Whether the current object or array has another member or element. Safe to call again before reading it. */
    fun hasNext(): Boolean {
        check(depth > 0) { "Not inside an object or an array." }
        skipWhitespace()
        val b = peekByte()
        return b != BRACE_CLOSE && b != BRACKET_CLOSE
    }

    /** Reads the name of the next member of the current object, with the colon after it. */
    fun nextName(): String {
        startName()
        val name = readString(build = true).orEmpty()
        finishName()
        return name
    }

    /** Consumes the name of the next member unseen. */
    fun skipName() {
        startName()
        readString(build = false)
        finishName()
    }

    /** Leaves the current object. */
    fun endObject() {
        check(depth > 0 && !inArray[depth]) { "Not inside an object." }
        skipWhitespace()
        expect(BRACE_CLOSE)
        depth--
    }

    /** Leaves the current array. */
    fun endArray() {
        check(depth > 0 && inArray[depth]) { "Not inside an array." }
        skipWhitespace()
        expect(BRACKET_CLOSE)
        depth--
    }

    /** Reads a string value. */
    fun nextString(): String {
        startValue()
        expect(QUOTE)
        return readString(build = true).orEmpty()
    }

    /** Reads a number value as the text the file holds, validated against the JSON grammar. */
    fun nextNumberText(): String {
        startValue()
        return readNumberText()
    }

    /** Reads `true` or `false`. */
    fun nextBoolean(): Boolean {
        startValue()
        return when (peekByte()) {
            LOWER_T -> true.also { expectLiteral(TRUE) }
            LOWER_F -> false.also { expectLiteral(FALSE) }
            else -> throw JsonSyntaxException("Expected true or false.")
        }
    }

    /** Reads `null`. */
    fun nextNull() {
        startValue()
        expectLiteral(NULL)
    }

    /** Consumes the next value of any kind without building it. The caps apply as they do when reading. */
    fun skipValue() {
        when (peekKind()) {
            JsonKind.Object -> {
                beginObject()
                while (hasNext()) {
                    skipName()
                    skipValue()
                }
                endObject()
            }

            JsonKind.Array -> {
                beginArray()
                while (hasNext()) skipValue()
                endArray()
            }

            JsonKind.String -> {
                startValue()
                expect(QUOTE)
                readString(build = false)
            }

            JsonKind.Number -> {
                nextNumberText()
            }

            JsonKind.Boolean -> {
                nextBoolean()
            }

            JsonKind.Null -> {
                nextNull()
            }
        }
    }

    /** Reads the next value of any kind into a tree. */
    fun nextElement(): JsonElement =
        when (peekKind()) {
            JsonKind.Object -> {
                beginObject()
                val members = LinkedHashMap<String, JsonElement>()
                while (hasNext()) {
                    val name = nextName()
                    members[name] = nextElement()
                }
                endObject()
                nodesBuilt++
                JsonObject(members)
            }

            JsonKind.Array -> {
                beginArray()
                val elements = ArrayList<JsonElement>()
                while (hasNext()) elements.add(nextElement())
                endArray()
                nodesBuilt++
                JsonArray(elements)
            }

            JsonKind.String -> {
                nodesBuilt++
                JsonPrimitive(nextString())
            }

            JsonKind.Number -> {
                nodesBuilt++
                numberLiteral(nextNumberText())
            }

            JsonKind.Boolean -> {
                nodesBuilt++
                JsonPrimitive(nextBoolean())
            }

            JsonKind.Null -> {
                nextNull()
                nodesBuilt++
                JsonNull
            }
        }

    /**
     * Yields one tree per element of the array that is next, entering it first and leaving it when the last element has
     * been taken. Each element is built when asked for and not kept.
     */
    fun arrayElements(): Iterator<JsonElement> {
        beginArray()
        return object : Iterator<JsonElement> {
            private var finished = false

            override fun hasNext(): Boolean {
                if (finished) return false
                if (this@JsonTokenizer.hasNext()) return true
                endArray()
                finished = true
                return false
            }

            override fun next(): JsonElement {
                if (!hasNext()) throw NoSuchElementException()
                return nextElement()
            }
        }
    }

    /** Checks that nothing but whitespace follows the value just read. */
    fun endDocument() {
        skipWhitespace()
        if (source.request(1)) throw JsonSyntaxException("There is text after the JSON value.")
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun numberLiteral(text: String): JsonElement = JsonUnquotedLiteral(text)

    private fun push(array: Boolean) {
        if (depth + 1 > limits.maxDepth) throw JsonLimitException("The JSON is nested more than ${limits.maxDepth} levels deep.")
        depth++
        inArray[depth] = array
        first[depth] = true
        counts[depth] = 0
    }

    // Reads the whitespace and, inside an array, the comma before the next element, once per value.
    private fun prepareValue() {
        if (prepared) return
        skipWhitespace()
        if (depth > 0 && inArray[depth]) {
            if (!first[depth]) {
                expect(COMMA)
                skipWhitespace()
            }
            first[depth] = false
            if (++counts[depth] > limits.maxElements) throw JsonLimitException("An array has more than ${limits.maxElements} elements.")
        }
        prepared = true
    }

    private fun startValue() {
        prepareValue()
        prepared = false
    }

    private fun startName() {
        check(depth > 0 && !inArray[depth]) { "Not inside an object." }
        skipWhitespace()
        if (!first[depth]) {
            expect(COMMA)
            skipWhitespace()
        }
        first[depth] = false
        if (++counts[depth] > limits.maxElements) throw JsonLimitException("An object has more than ${limits.maxElements} members.")
        expect(QUOTE)
    }

    private fun finishName() {
        skipWhitespace()
        expect(COLON)
    }

    private fun peekByte(): Int = if (source.request(1)) source.buffer[0].toInt() and BYTE_MASK else END_OF_FILE

    private fun skipWhitespace() {
        while (source.request(1)) {
            val b = source.buffer[0].toInt()
            if (b == SPACE || b == TAB || b == LINE_FEED || b == CARRIAGE_RETURN) source.skip(1) else return
        }
    }

    private fun expect(expected: Int) {
        val found = peekByte()
        if (found != expected) {
            val saw = if (found == END_OF_FILE) "the end of the text" else "${found.toChar()}"
            throw JsonSyntaxException("Expected ${expected.toChar()} but found $saw.")
        }
        source.skip(1)
    }

    private fun expectLiteral(literal: ByteString) {
        if (!source.rangeEquals(0, literal)) throw JsonSyntaxException("Expected ${literal.utf8()}.")
        source.skip(literal.size.toLong())
    }

    /**
     * Reads the body of a string whose opening quote is consumed, up to and including the closing quote. With [build] false
     * the same checks run and nothing is kept, so a skipping pass fails on exactly the files a reading pass fails on.
     */
    private fun readString(build: Boolean): String? {
        var out: StringBuilder? = null
        var total = 0L
        while (true) {
            val stop = indexOfQuoteOrBackslash(limits.maxStringBytes - total)
            total += stop
            if (total > limits.maxStringBytes) throw JsonLimitException("A string is longer than ${limits.maxStringBytes} bytes.")
            val special = source.buffer[stop].toInt()
            val literal: String? =
                if (build) {
                    source.readUtf8(stop)
                } else {
                    source.skip(stop)
                    null
                }
            source.skip(1)
            if (special == QUOTE) {
                if (!build) return null
                return if (out == null) literal.orEmpty() else out.append(literal).toString()
            }
            if (build && out == null) out = StringBuilder()
            if (build) out?.append(literal)
            total += BACKSLASH_BYTES + readEscape(out)
            if (total > limits.maxStringBytes) throw JsonLimitException("A string is longer than ${limits.maxStringBytes} bytes.")
        }
    }

    // Finds the next quote or backslash among the bytes already buffered, pulling more one segment at a time and giving
    // up past the cap, so a string that never ends cannot make the tokenizer buffer the rest of the file.
    private fun indexOfQuoteOrBackslash(room: Long): Long {
        var from = 0L
        while (true) {
            val found = source.buffer.indexOfElement(QUOTE_OR_BACKSLASH, from)
            if (found >= 0) return found
            from = source.buffer.size
            if (from > room) throw JsonLimitException("A string is longer than ${limits.maxStringBytes} bytes.")
            if (!source.request(from + 1)) throw JsonSyntaxException("A string is not closed.")
        }
    }

    // The backslash is consumed. Appends the character the escape stands for to [out], or only checks it when [out] is null.
    // Returns the bytes the escape took after the backslash.
    private fun readEscape(out: StringBuilder?): Long {
        if (!source.request(1)) throw JsonSyntaxException("A string ends inside an escape.")
        val c = source.readByte().toInt() and BYTE_MASK
        val decoded: Char =
            when (c) {
                QUOTE, BACKSLASH, SLASH -> c.toChar()
                LOWER_B -> '\b'
                LOWER_F -> '\u000C'
                LOWER_N -> '\n'
                LOWER_R -> '\r'
                LOWER_T -> '\t'
                LOWER_U -> readHex4()
                else -> throw JsonSyntaxException("Unknown escape \\${c.toChar()}.")
            }
        out?.append(decoded)
        return if (c == LOWER_U) 1L + HEX_DIGITS else 1L
    }

    private fun readHex4(): Char {
        if (!source.request(HEX_DIGITS.toLong())) throw JsonSyntaxException("A string ends inside an escape.")
        var value = 0
        repeat(HEX_DIGITS) {
            val digit = hexValue(source.readByte().toInt() and BYTE_MASK)
            if (digit < 0) throw JsonSyntaxException("An escape has a character that is not a hex digit.")
            value = value * HEX_BASE + digit
        }
        return value.toChar()
    }

    private fun hexValue(c: Int): Int =
        when (c) {
            in DIGIT_0..DIGIT_9 -> c - DIGIT_0
            in LOWER_A..LOWER_F -> c - LOWER_A + HEX_LETTER_OFFSET
            in UPPER_A..UPPER_F -> c - UPPER_A + HEX_LETTER_OFFSET
            else -> -1
        }

    private fun readNumberText(): String {
        var length = 0L
        while (source.request(length + 1)) {
            if (!isNumberByte(source.buffer[length].toInt() and BYTE_MASK)) break
            length++
            if (length >
                JsonLimits.MAX_NUMBER_CHARS
            ) {
                throw JsonLimitException("A number is longer than ${JsonLimits.MAX_NUMBER_CHARS} characters.")
            }
        }
        val text = source.readUtf8(length)
        if (!isValidNumber(text)) throw JsonSyntaxException("Not a valid number.")
        return text
    }

    private fun isNumberByte(b: Int): Boolean = b in DIGIT_0..DIGIT_9 || b == MINUS || b == PLUS || b == DOT || b == LOWER_E || b == UPPER_E

    // -? (0 | [1-9][0-9]*) (. [0-9]+)? ([eE] [+-]? [0-9]+)?
    private fun isValidNumber(text: String): Boolean {
        var i = 0
        val n = text.length

        fun digitsFrom(start: Int): Int {
            var end = start
            while (end < n && text[end] in '0'..'9') end++
            return end
        }
        if (i < n && text[i] == '-') i++
        if (i >= n) return false
        if (text[i] == '0') {
            i++
        } else {
            val end = digitsFrom(i)
            if (end == i) return false
            i = end
        }
        if (i < n && text[i] == '.') {
            val end = digitsFrom(i + 1)
            if (end == i + 1) return false
            i = end
        }
        if (i < n && (text[i] == 'e' || text[i] == 'E')) {
            i++
            if (i < n && (text[i] == '+' || text[i] == '-')) i++
            val end = digitsFrom(i)
            if (end == i) return false
            i = end
        }
        return i == n
    }

    private companion object {
        const val END_OF_FILE = -1
        const val BYTE_MASK = 0xFF
        const val SPACE = 0x20
        const val TAB = 0x09
        const val LINE_FEED = 0x0A
        const val CARRIAGE_RETURN = 0x0D
        const val QUOTE = 0x22
        const val BACKSLASH = 0x5C
        const val SLASH = 0x2F
        const val COMMA = 0x2C
        const val COLON = 0x3A
        const val BRACE_OPEN = 0x7B
        const val BRACE_CLOSE = 0x7D
        const val BRACKET_OPEN = 0x5B
        const val BRACKET_CLOSE = 0x5D
        const val MINUS = 0x2D
        const val PLUS = 0x2B
        const val DOT = 0x2E
        const val DIGIT_0 = 0x30
        const val DIGIT_9 = 0x39
        const val LOWER_A = 0x61
        const val LOWER_B = 0x62
        const val LOWER_E = 0x65
        const val LOWER_F = 0x66
        const val LOWER_N = 0x6E
        const val LOWER_R = 0x72
        const val LOWER_T = 0x74
        const val LOWER_U = 0x75
        const val UPPER_A = 0x41
        const val UPPER_E = 0x45
        const val UPPER_F = 0x46
        const val HEX_DIGITS = 4
        const val HEX_BASE = 16
        const val HEX_LETTER_OFFSET = 10

        // The backslash of an escape, counted against the string cap with the rest of the escape as written.
        const val BACKSLASH_BYTES = 1L

        val QUOTE_OR_BACKSLASH: ByteString = "\"\\".encodeUtf8()
        val BOM: ByteString = ByteString.of(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val TRUE: ByteString = "true".encodeUtf8()
        val FALSE: ByteString = "false".encodeUtf8()
        val NULL: ByteString = "null".encodeUtf8()
    }
}
