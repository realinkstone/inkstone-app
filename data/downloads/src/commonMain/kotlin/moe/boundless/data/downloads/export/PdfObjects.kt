package moe.boundless.data.downloads.export

/** One value of a PDF file, kept as the file wrote it so that what is not changed goes back byte for byte. */
internal sealed interface PdfValue

/** A name, without its slash and with its `#xx` escapes as written. */
internal data class PdfName(
    val name: String,
) : PdfValue

/** A number as written. */
internal data class PdfNumber(
    val raw: String,
) : PdfValue {
    val int: Int? get() = raw.toIntOrNull()
}

/** A string as written, parentheses or angle brackets included. */
internal data class PdfString(
    val raw: String,
) : PdfValue

/** `true`, `false` or `null`. */
internal data class PdfKeyword(
    val text: String,
) : PdfValue

internal data class PdfRef(
    val number: Int,
    val generation: Int = 0,
) : PdfValue

internal data class PdfArray(
    val items: List<PdfValue>,
) : PdfValue

internal data class PdfDict(
    val entries: Map<String, PdfValue>,
) : PdfValue {
    operator fun get(key: String): PdfValue? = entries[key]

    fun name(key: String): String? = (entries[key] as? PdfName)?.name

    fun ref(key: String): PdfRef? = entries[key] as? PdfRef

    /** A copy with [key] set to [value]. */
    fun with(
        key: String,
        value: PdfValue,
    ): PdfDict = PdfDict(LinkedHashMap(entries).also { it[key] = value })
}

/** Reads the values of a PDF from [data], a byte at a time as the character of the same number, so nothing is lost to an encoding. */
internal class PdfReader(
    private val data: ByteArray,
    var position: Int = 0,
) {
    val size: Int get() = data.size

    private fun at(index: Int): Int = if (index in data.indices) data[index].toInt() and 0xFF else -1

    fun skipBlank() {
        while (position < data.size) {
            val c = at(position)
            if (isWhite(c)) {
                position++
            } else if (c == PERCENT) {
                while (position < data.size && at(position) != LF && at(position) != CR) position++
            } else {
                return
            }
        }
    }

    /** The next token as text when it is a bare word (a keyword or number), without moving past it when [peek]. */
    fun word(peek: Boolean = false): String? {
        skipBlank()
        val start = position
        var end = start
        while (end < data.size && !isWhite(at(end)) && !isDelimiter(at(end))) end++
        if (end == start) return null
        if (!peek) position = end
        return data.decodeLatin1(start, end)
    }

    fun readValue(depth: Int = 0): PdfValue? {
        if (depth > MAX_DEPTH) return null
        skipBlank()
        val c = at(position)
        return when {
            c < 0 -> null
            c == SLASH -> readName()
            c == LEFT_PAREN -> readLiteralString()
            c == LESS && at(position + 1) == LESS -> readDict(depth)
            c == LESS -> readHexString()
            c == LEFT_BRACKET -> readArray(depth)
            else -> readWord()
        }
    }

    private fun readName(): PdfValue {
        position++
        val start = position
        while (position < data.size && !isWhite(at(position)) && !isDelimiter(at(position))) position++
        return PdfName(data.decodeLatin1(start, position))
    }

    private fun readLiteralString(): PdfValue? {
        val start = position
        var nesting = 0
        while (position < data.size) {
            when (at(position)) {
                BACKSLASH -> {
                    position++
                }

                LEFT_PAREN -> {
                    nesting++
                }

                RIGHT_PAREN -> {
                    nesting--
                    if (nesting == 0) {
                        position++
                        return PdfString(data.decodeLatin1(start, position))
                    }
                }
            }
            position++
        }
        return null
    }

    private fun readHexString(): PdfValue? {
        val start = position
        while (position < data.size && at(position) != GREATER) position++
        if (position >= data.size) return null
        position++
        return PdfString(data.decodeLatin1(start, position))
    }

    private fun readArray(depth: Int): PdfValue? {
        position++
        val items = ArrayList<PdfValue>()
        while (true) {
            skipBlank()
            if (at(position) == RIGHT_BRACKET) {
                position++
                return PdfArray(items)
            }
            items += readValue(depth + 1) ?: return null
        }
    }

    private fun readDict(depth: Int): PdfValue? {
        position += 2
        val entries = LinkedHashMap<String, PdfValue>()
        while (true) {
            skipBlank()
            if (at(position) == GREATER && at(position + 1) == GREATER) {
                position += 2
                return PdfDict(entries)
            }
            if (at(position) != SLASH) return null
            val key = (readName() as PdfName).name
            entries[key] = readValue(depth + 1) ?: return null
        }
    }

    // A number, a reference (`12 0 R`), or true, false and null.
    private fun readWord(): PdfValue? {
        val first = word() ?: return null
        val number = first.toIntOrNull()
        if (number != null && number >= 0) {
            val mark = position
            val second = word()?.toIntOrNull()
            if (second != null && second >= 0 && word() == "R") return PdfRef(number, second)
            position = mark
        }
        if (first == "true" || first == "false" || first == "null") return PdfKeyword(first)
        if (first.isNotEmpty() && (first[0].isDigit() || first[0] == '+' || first[0] == '-' || first[0] == '.')) return PdfNumber(first)
        return null
    }

    companion object {
        private const val MAX_DEPTH = 64
        private const val PERCENT = '%'.code
        private const val SLASH = '/'.code
        private const val LEFT_PAREN = '('.code
        private const val RIGHT_PAREN = ')'.code
        private const val LESS = '<'.code
        private const val GREATER = '>'.code
        private const val LEFT_BRACKET = '['.code
        private const val RIGHT_BRACKET = ']'.code
        private const val BACKSLASH = '\\'.code
        private const val LF = 10
        private const val CR = 13

        fun isWhite(c: Int): Boolean = c == 0 || c == 9 || c == LF || c == 12 || c == CR || c == 32

        fun isDelimiter(c: Int): Boolean =
            c == '('.code || c == ')'.code || c == '<'.code || c == '>'.code || c == '['.code ||
                c == ']'.code || c == '{'.code || c == '}'.code || c == '/'.code || c == '%'.code
    }
}

/** The bytes between [start] and [end] as one character each. */
internal fun ByteArray.decodeLatin1(
    start: Int,
    end: Int,
): String {
    val chars = CharArray(end - start)
    for (i in chars.indices) chars[i] = (this[start + i].toInt() and 0xFF).toChar()
    return chars.concatToString()
}

/** The characters as bytes, one each: the way a value read by [PdfReader] goes back to the file. */
internal fun String.encodeLatin1(): ByteArray = ByteArray(length) { this[it].code.toByte() }

/** Writes [value] in the form a PDF reads. */
internal fun PdfValue.write(out: StringBuilder) {
    when (this) {
        is PdfName -> {
            out.append('/').append(name)
        }

        is PdfNumber -> {
            out.append(raw)
        }

        is PdfString -> {
            out.append(raw)
        }

        is PdfKeyword -> {
            out.append(text)
        }

        is PdfRef -> {
            out
                .append(number)
                .append(' ')
                .append(generation)
                .append(" R")
        }

        is PdfArray -> {
            out.append('[')
            for ((i, item) in items.withIndex()) {
                if (i > 0) out.append(' ')
                item.write(out)
            }
            out.append(']')
        }

        is PdfDict -> {
            out.append("<<")
            for ((key, value) in entries) {
                out.append('/').append(key).append(' ')
                value.write(out)
                out.append(' ')
            }
            out.append(">>")
        }
    }
}

internal fun PdfValue.text(): String = StringBuilder().also { write(it) }.toString()

/** How a PDF writes text that may not be ASCII: plain parentheses when it is, else UTF-16 with a byte order mark, as hex. */
internal object PdfText {
    fun of(value: String): String {
        if (value.all { it.code in PRINTABLE_FIRST..PRINTABLE_LAST }) {
            return "(" + value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)") + ")"
        }
        val out = StringBuilder("<FEFF")
        for (c in value) {
            out.append(
                c.code
                    .toString(HEX_RADIX)
                    .padStart(UNIT_DIGITS, '0')
                    .uppercase(),
            )
        }
        return out.append(">").toString()
    }

    private const val PRINTABLE_FIRST = 0x20
    private const val PRINTABLE_LAST = 0x7E
    private const val HEX_RADIX = 16
    private const val UNIT_DIGITS = 4
}
