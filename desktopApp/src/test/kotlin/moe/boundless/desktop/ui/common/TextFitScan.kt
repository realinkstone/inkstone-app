package moe.boundless.desktop.ui.common

/**
 * The scan behind the key text rule. A `Text` or `BasicText` that sets `TextOverflow.Clip`, or that is held to one line
 * (`maxLines = 1`, `softWrap = false`) without `TextOverflow.Ellipsis`, cuts a word silently, as the sidebar did with "Librar".
 * Use [FitLabel] or an ellipsis. Where a cut is right (a counter, a code like field, one letter in a fixed mark) the call carries
 * the marker `// text-fit: ok` followed by the reason.
 */
internal object TextFitScan {
    /** One place that breaks the rule: [line] is 1 based and [what] is the setting that does it. */
    data class Hit(
        val line: Int,
        val what: String,
    )

    private val SETTING = Regex("""TextOverflow\.Clip\b|maxLines\s*=\s*1\b|softWrap\s*=\s*false\b""")
    private val MARKER = Regex("""text-fit:\s*ok\s+\S+""")
    private val TEXT_CALLS = setOf("Text", "BasicText")
    private const val ELLIPSIS = "TextOverflow.Ellipsis"

    /** Every place in [source] (Kotlin) that cuts a text without saying so and has no marker. */
    fun violations(source: String): List<Hit> {
        val masked = mask(source)
        val hits = mutableListOf<Hit>()
        for (match in SETTING.findAll(masked)) {
            val start = openOfEnclosingCall(masked, match.range.first)
            val callee = if (start >= 0) calleeBefore(masked, start) else ""
            val end = if (start >= 0) closeOfCall(masked, start) else match.range.last
            val isClip = match.value.endsWith("Clip")
            if (!isClip && callee !in TEXT_CALLS) continue
            val region = if (start >= 0) start..end else match.range
            if (!isClip && ELLIPSIS in masked.substring(region.first, region.last + 1)) continue
            if (MARKER.containsMatchIn(source.substring(region.first, region.last + 1))) continue
            if (MARKER.containsMatchIn(lineAt(source, match.range.first))) continue
            hits += Hit(source.substring(0, match.range.first).count { it == '\n' } + 1, match.value)
        }
        return hits
    }

    private fun lineAt(
        source: String,
        index: Int,
    ): String {
        val from = source.lastIndexOf('\n', index - 1) + 1
        val to = source.indexOf('\n', index).let { if (it < 0) source.length else it }
        return source.substring(from, to)
    }

    private fun openOfEnclosingCall(
        masked: String,
        from: Int,
    ): Int {
        var depth = 0
        var i = from
        while (i >= 0) {
            when (masked[i]) {
                ')' -> depth++
                '(' -> if (depth == 0) return i else depth--
            }
            i--
        }
        return -1
    }

    private fun closeOfCall(
        masked: String,
        open: Int,
    ): Int {
        var depth = 0
        var i = open
        while (i < masked.length) {
            when (masked[i]) {
                '(' -> {
                    depth++
                }

                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return masked.length - 1
    }

    private fun calleeBefore(
        masked: String,
        open: Int,
    ): String {
        var i = open
        while (i > 0 && (masked[i - 1].isLetterOrDigit() || masked[i - 1] == '_')) i--
        return masked.substring(i, open)
    }

    /** [source] with the inside of comments, strings and characters blanked out, same length, so a scan sees only code. */
    internal fun mask(source: String): String {
        val out = StringBuilder(source)
        var i = 0

        fun blank(
            from: Int,
            to: Int,
        ) {
            for (k in from until to) if (out[k] != '\n') out[k] = ' '
        }
        while (i < source.length) {
            val c = source[i]
            when {
                source.startsWith("//", i) -> {
                    val end = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                    blank(i, end)
                    i = end
                }

                source.startsWith("/*", i) -> {
                    var depth = 1
                    var j = i + 2
                    while (j < source.length && depth > 0) {
                        when {
                            source.startsWith("/*", j) -> {
                                depth++
                                j += 2
                            }

                            source.startsWith("*/", j) -> {
                                depth--
                                j += 2
                            }

                            else -> {
                                j++
                            }
                        }
                    }
                    blank(i, j)
                    i = j
                }

                source.startsWith("\"\"\"", i) -> {
                    val end = source.indexOf("\"\"\"", i + 3).let { if (it < 0) source.length else it + 3 }
                    blank(i + 1, end - 1)
                    i = end
                }

                c == '"' -> {
                    var j = i + 1
                    while (j < source.length && source[j] != '"' && source[j] != '\n') j += if (source[j] == '\\') 2 else 1
                    blank(i + 1, minOf(j, source.length))
                    i = j + 1
                }

                c == '\'' -> {
                    var j = i + 1
                    while (j < source.length && source[j] != '\'' && source[j] != '\n') j += if (source[j] == '\\') 2 else 1
                    blank(i + 1, minOf(j, source.length))
                    i = j + 1
                }

                else -> {
                    i++
                }
            }
        }
        return out.toString()
    }
}
