package moe.boundless.data.sources.engine

/**
 * Whether a source's text can reach `cheerio` or `CryptoJS`, so a load evaluates a library only for a source that uses it.
 * A plain name match is not enough for a source that builds names at run time (ASCII escapes, `eval`, `Function`,
 * computed globals), so such a source keeps both libraries.
 */
internal object LibraryNeeds {
    fun cheerio(code: String): Boolean = code.contains("cheerio", ignoreCase = true) || dynamic(code)

    fun cryptoJs(code: String): Boolean = code.contains("cryptojs", ignoreCase = true) || dynamic(code)

    private fun dynamic(code: String): Boolean = DYNAMIC.any { code.contains(it) } || ASCII_ESCAPE.containsMatchIn(code)

    private val DYNAMIC = listOf("eval(", "Function(", "\\x", "globalThis", "window[", "self[", "this[")

    // A unicode escape of a printable ASCII letter or digit could spell a library name; accented letters are not that.
    private val ASCII_ESCAPE = Regex("""\\u00[2-7][0-9a-fA-F]|\\u\{""")
}
