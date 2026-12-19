package moe.boundless.data.sources.embed

/**
 * Reads the right side of an assignment that is a sum of string literals, each in quotes or in parentheses and followed by any
 * number of `.substring(n)` calls, each dropping the first n characters of the string it follows. Anything else (a call, a name,
 * a second argument, text left over) is not read: the result is null, never a guess. Nothing is run.
 */
internal class StringSum private constructor(
    private val text: String,
    private var pos: Int,
) {
    private var terms = 0

    private fun expression(depth: Int): String? {
        if (depth > MAX_DEPTH) return null
        val out = StringBuilder()
        while (true) {
            out.append(term(depth) ?: return null)
            val end = pos
            skipBlank()
            if (text.getOrNull(pos) != '+') {
                pos = end
                return out.toString()
            }
            pos++
        }
    }

    private fun term(depth: Int): String? {
        if (++terms > MAX_TERMS) return null
        skipBlank()
        var value =
            when (text.getOrNull(pos)) {
                '\'', '"' -> literal()
                '(' -> group(depth)
                else -> null
            } ?: return null
        while (true) {
            val end = pos
            skipBlank()
            if (!text.startsWith(CALL, pos)) {
                pos = end
                return value
            }
            pos += CALL.length
            skipBlank()
            val count = number() ?: return null
            skipBlank()
            if (text.getOrNull(pos) != ')') return null
            pos++
            value = value.drop(count)
        }
    }

    private fun group(depth: Int): String? {
        pos++
        val inner = expression(depth + 1) ?: return null
        skipBlank()
        if (text.getOrNull(pos) != ')') return null
        pos++
        return inner
    }

    private fun number(): Int? {
        val start = pos
        while (pos < text.length && text[pos] in '0'..'9') pos++
        val digits = text.substring(start, pos)
        return if (digits.isEmpty() || digits.length > MAX_DIGITS) null else digits.toInt()
    }

    // A quoted string: a backslash keeps the next character as it is, and a line break ends the read (a script cannot hold one).
    private fun literal(): String? {
        val quote = text[pos]
        val out = StringBuilder()
        var i = pos + 1
        while (i < text.length) {
            val c = text[i]
            when {
                c == quote -> {
                    pos = i + 1
                    return out.toString()
                }

                c == '\n' || c == '\r' -> {
                    return null
                }

                c == '\\' && i + 1 < text.length -> {
                    out.append(text[i + 1])
                    i += 2
                }

                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return null
    }

    private fun skipBlank() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    // The sum must end the statement: a semicolon, a line break, the end of the script or of the text.
    private fun endsStatement(): Boolean {
        while (pos < text.length && (text[pos] == ' ' || text[pos] == '\t')) pos++
        return pos >= text.length || text[pos] in STATEMENT_END
    }

    companion object {
        private const val CALL = ".substring("
        private const val MAX_DEPTH = 8
        private const val MAX_TERMS = 64
        private const val MAX_DIGITS = 4
        private const val STATEMENT_END = ";\n\r<}"

        /** The value of the sum that starts at [start] in [text], or null when it is not one this reads. */
        fun evaluate(
            text: String,
            start: Int,
        ): String? {
            val sum = StringSum(text, start)
            return sum.expression(0)?.takeIf { sum.endsStatement() }
        }
    }
}
