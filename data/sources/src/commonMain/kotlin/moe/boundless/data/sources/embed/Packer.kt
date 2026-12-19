package moe.boundless.data.sources.embed

/**
 * Reads a script packed with Dean Edwards' P.A.C.K.E.R (`eval(function(p,a,c,k,e,d){...}('payload',base,count,'words'.split('|')))`)
 * by string work alone. Nothing is evaluated: the payload's tokens are swapped for the dictionary words, which is all the
 * packer's own function does. Sizes are capped, so a hostile page cannot make this slow or large.
 */
internal object Packer {
    private const val MAX_PAYLOAD = 1_000_000
    private const val MAX_OUTPUT = 4_000_000
    private const val MAX_WORDS = 100_000
    private const val MIN_BASE = 2
    private const val MAX_BASE = 62
    private const val DIGITS = 36
    private const val UPPER_CASE_SHIFT = 29

    private const val HEAD = "eval(function(p,a,c,k,e,"
    private const val BODY_MAX = 1200
    private const val MAX_LITERAL = 4_000_000
    private const val SPLIT = ".split("
    private val word = Regex("\\w+")

    // The call is read by hand: the regex engine recurses once per escape of a literal, which overflows a worker thread's small stack.
    private class Call(
        val payload: String,
        val base: Int,
        val count: Int,
        val words: String,
        val end: Int,
    )

    private class Literal(
        val text: String,
        val end: Int,
    )

    /** The unpacked text of every packed script in [page], in order. A script that cannot be read is left out. */
    fun unpackAll(page: String): List<String> {
        val found = ArrayList<String>()
        var from = 0
        while (true) {
            val start = page.indexOf(HEAD, from)
            if (start < 0) break
            from = start + HEAD.length
            val call = parseCall(page, from) ?: continue
            from = call.end
            unpack(call.payload, call.base, call.count, unescape(call.words).split('|'))?.let { found.add(it) }
        }
        return found
    }

    // After `eval(function(p,a,c,k,e,`: `d){` or `r){`, a body of at most BODY_MAX characters, then `}(` and the arguments.
    private fun parseCall(
        page: String,
        at: Int,
    ): Call? {
        if (at >= page.length || (page[at] != 'd' && page[at] != 'r') || !page.startsWith("){", at + 1)) return null
        val bodyFrom = at + 3
        var close = page.indexOf("}(", bodyFrom)
        while (close >= 0 && close - bodyFrom <= BODY_MAX) {
            parseArguments(page, close + 2)?.let { return it }
            close = page.indexOf("}(", close + 1)
        }
        return null
    }

    // `'payload', base, count, 'words'.split('|')` with spaces allowed between the parts.
    @Suppress("ReturnCount")
    private fun parseArguments(
        page: String,
        at: Int,
    ): Call? {
        val payload = readLiteral(page, skipSpace(page, at)) ?: return null
        var i = skipSpace(page, payload.end)
        if (page.getOrNull(i) != ',') return null
        val baseEnd = digitsEnd(page, skipSpace(page, i + 1))
        val base = page.substring(skipSpace(page, i + 1), baseEnd).toIntOrNull() ?: return null
        i = skipSpace(page, baseEnd)
        if (page.getOrNull(i) != ',') return null
        val countStart = skipSpace(page, i + 1)
        val countEnd = digitsEnd(page, countStart)
        val count = page.substring(countStart, countEnd).toIntOrNull() ?: return null
        i = skipSpace(page, countEnd)
        if (page.getOrNull(i) != ',') return null
        val words = readLiteral(page, skipSpace(page, i + 1)) ?: return null
        i = skipSpace(page, words.end)
        if (!page.startsWith(SPLIT, i)) return null
        i = skipSpace(page, i + SPLIT.length)
        if (!page.startsWith("'|'", i)) return null
        i = skipSpace(page, i + 3)
        if (page.getOrNull(i) != ')') return null
        return Call(payload.text, base, count, words.text, i + 1)
    }

    // A single quoted literal at [at], its text as written (escapes kept) and the index after the closing quote.
    private fun readLiteral(
        page: String,
        at: Int,
    ): Literal? {
        if (page.getOrNull(at) != '\'') return null
        var i = at + 1
        while (i < page.length && i - at <= MAX_LITERAL) {
            when (page[i]) {
                '\\' -> i += 2
                '\'' -> return Literal(page.substring(at + 1, i), i + 1)
                else -> i++
            }
        }
        return null
    }

    private fun skipSpace(
        page: String,
        from: Int,
    ): Int {
        var i = from
        while (i < page.length && page[i].isWhitespace()) i++
        return i
    }

    private fun digitsEnd(
        page: String,
        from: Int,
    ): Int {
        var i = from
        while (i < page.length && page[i] in '0'..'9') i++
        return i
    }

    /** [payload] is the string literal's text between its quotes, as written in the page. Null when the numbers are out of range. */
    fun unpack(
        payload: String,
        base: Int,
        count: Int,
        words: List<String>,
    ): String? {
        if (base !in MIN_BASE..MAX_BASE || count !in 0..MAX_WORDS || payload.length > MAX_PAYLOAD) return null
        val dictionary = HashMap<String, String>(count * 2)
        for (index in 0 until count) {
            val replacement = words.getOrNull(index)
            if (!replacement.isNullOrEmpty()) dictionary[token(index, base)] = replacement
        }
        val text = unescape(payload)
        val out = StringBuilder(text.length)
        var last = 0
        for (match in word.findAll(text)) {
            out.appendRange(text, last, match.range.first)
            out.append(dictionary[match.value] ?: match.value)
            last = match.range.last + 1
            if (out.length > MAX_OUTPUT) return null
        }
        out.appendRange(text, last, text.length)
        return out.toString()
    }

    /** The packer's own numbering: digits, lower case letters, then upper case ones, most significant first. */
    internal fun token(
        index: Int,
        base: Int,
    ): String {
        val head = if (index < base) "" else token(index / base, base)
        val digit = index % base
        return head + if (digit >= DIGITS) (digit + UPPER_CASE_SHIFT).toChar().toString() else digit.toString(DIGITS)
    }

    // A JavaScript string literal's escapes. The packer writes only \\ and \' and line breaks, but a copy may carry more.
    private fun unescape(literal: String): String {
        if ('\\' !in literal) return literal
        val out = StringBuilder(literal.length)
        var i = 0
        while (i < literal.length) {
            val c = literal[i]
            if (c != '\\' || i + 1 >= literal.length) {
                out.append(c)
                i++
                continue
            }
            val next = literal[i + 1]
            when (next) {
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                else -> out.append(next)
            }
            i += 2
        }
        return out.toString()
    }
}
