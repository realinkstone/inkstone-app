package moe.boundless.core.model.reader.novel

/**
 * How a novel chapter's text becomes paragraphs and which paragraphs are headings (ported from `prose_pagination.dart` and
 * `prose_indent.dart`). Pure code over characters with no regular expressions, so it behaves the same on the JVM, Android and
 * Kotlin/Native (a platform regex reads `\s` differently).
 */
public object ProseText {
    /** The Dart `\s` set: ASCII whitespace plus the Unicode spaces. */
    public fun isSpace(c: Char): Boolean =
        c == ' ' || c in '\t'..'\r' || c == '\u00A0' || c == '\u1680' || c in '\u2000'..'\u200A' || c == '\u2028' ||
            c == '\u2029' || c == '\u202F' || c == '\u205F' || c == '\u3000' || c == '\uFEFF'

    /** The longest first line that is dropped when the second repeats it. */
    private const val TITLE_ECHO_MAX = 200

    /**
     * Splits a chapter body into paragraphs. A run of whitespace holding two or more line breaks ends a paragraph, a run
     * holding one becomes a single space, and a first line that merely repeats the second (a title shown twice) is dropped.
     */
    public fun paragraphs(text: String): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (!isSpace(c)) {
                current.append(c)
                i++
                continue
            }
            var j = i
            var newlines = 0
            while (j < text.length && isSpace(text[j])) {
                if (text[j] == '\n') newlines++
                j++
            }
            when {
                newlines >= 2 -> {
                    out.add(current.toString().trim(::isSpace))
                    current.clear()
                }

                newlines == 1 -> {
                    current.append(' ')
                }

                else -> {
                    current.append(text, i, j)
                }
            }
            i = j
        }
        out.add(current.toString().trim(::isSpace))
        val paragraphs = out.filter { it.isNotEmpty() }.toMutableList()
        if (paragraphs.size > 1 && paragraphs[0].length <= TITLE_ECHO_MAX && paragraphs[0].lowercase() == paragraphs[1].lowercase()) {
            paragraphs.removeAt(1)
        }
        return paragraphs
    }

    /** Collapses every whitespace run to one space and trims, the form quotes and titles are compared in. */
    public fun normalizeQuote(text: String): String {
        val sb = StringBuilder(text.length)
        var gap = false
        for (c in text) {
            if (isSpace(c)) {
                gap = true
            } else {
                if (gap && sb.isNotEmpty()) sb.append(' ')
                gap = false
                sb.append(c)
            }
        }
        return sb.toString()
    }

    private const val HEADING_MAX = 60
    private const val SCENE_BREAK_MAX = 24
    private const val EM_INDENT = "  "
    private const val IDEOGRAPHIC_INDENT = "\u3000\u3000"

    private val terminal: Set<Int> =
        setOf(
            0x2E,
            0x21,
            0x3F,
            0x3A,
            0x3B,
            0x2C,
            0x2026,
            0x2025,
            0x2014,
            0x2015,
            0x3002,
            0xFF01,
            0xFF1F,
            0xFF0E,
            0xFF1A,
            0xFF1B,
            0xFF0C,
            0x3001,
            0x22,
            0x27,
            0x201D,
            0x2019,
            0xBB,
            0x203A,
            0xFF09,
            0xFF3D,
            0xFF5D,
            0x300D,
            0x300F,
            0x3011,
            0x3009,
            0x300B,
            0x3015,
            0x3017,
            0x301F,
        )

    private val opening: Set<Int> =
        setOf(
            0x22,
            0x27,
            0x201C,
            0x2018,
            0xAB,
            0x2039,
            0x28,
            0x5B,
            0xFF08,
            0xFF3B,
            0x300C,
            0x300E,
            0x3010,
            0x3008,
            0x300A,
            0x3014,
            0x3016,
            0x301D,
            0x2014,
            0x2015,
        )

    private fun codePoints(text: String): List<Int> {
        val out = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                out.add(0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00))
                i += 2
            } else {
                out.add(c.code)
                i++
            }
        }
        return out
    }

    private fun isCjk(r: Int): Boolean =
        r in 0x1100..0x11FF || r in 0x2E80..0x33FF || r in 0x3400..0x4DBF || r in 0x4E00..0x9FFF || r in 0xA960..0xA97F ||
            r in 0xAC00..0xD7FF || r in 0xF900..0xFAFF || r in 0xFE30..0xFE4F || r in 0xFF00..0xFFEF || r in 0x20000..0x2FA1F

    private fun isPlainMark(r: Int): Boolean =
        r <= 0x20 || r in 0x21..0x2F || r in 0x3A..0x40 || r in 0x5B..0x60 || r in 0x7B..0x7F || r in 0x2000..0x206F

    private fun hasLetterOrDigit(text: String): Boolean = text.any { it.isLetterOrDigit() }

    private fun startsCjk(text: String): Boolean {
        for (r in codePoints(text)) {
            if (isPlainMark(r)) continue
            return isCjk(r)
        }
        return false
    }

    private fun sameTitle(
        line: String,
        title: String,
    ): Boolean = title.isNotBlank() && normalizeQuote(line).lowercase() == normalizeQuote(title).lowercase()

    /**
     * Whether a paragraph is a heading, a scene break or a title line, which keep their place flush left. A line that repeats
     * the chapter title, a line of marks only up to 24 characters, or a short line (60 or fewer) that neither opens like speech
     * nor ends like a sentence.
     */
    public fun isHeading(
        paragraph: String,
        chapterTitle: String = "",
    ): Boolean {
        val text = paragraph.trim(::isSpace)
        if (text.isEmpty()) return true
        if (sameTitle(text, chapterTitle)) return true
        val runes = codePoints(text)
        if (!hasLetterOrDigit(text)) return runes.size <= SCENE_BREAK_MAX
        if (runes.size > HEADING_MAX) return false
        if (runes.first() in opening) return false
        return runes.last() !in terminal
    }

    /**
     * The paragraphs with the first line indented the way a printed book is: two spaces for a Latin paragraph, two ideographic
     * spaces when the paragraph starts in CJK. A heading and a paragraph that is already indented are left alone.
     */
    public fun indentParagraphs(
        paragraphs: List<String>,
        chapterTitle: String,
    ): List<String> =
        paragraphs.map { p ->
            if (p.startsWith(' ') || p.startsWith('\u3000') || isHeading(p, chapterTitle)) {
                p
            } else {
                (if (startsCjk(p)) IDEOGRAPHIC_INDENT else EM_INDENT) + p
            }
        }
}
