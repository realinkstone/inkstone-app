package moe.boundless.data.metadata

/**
 * Whether a typed name is close enough to one of a work's names to be that work: the way a reader types it, not the way a database
 * spells it. "Re:Zero Ex", "rezero kara hajimeru" and "frieren beyond" all find their work. Pure, so each rule is pinned by a test.
 */
internal object FuzzyTitles {
    /** A name must have this many letters and digits before it can stand for a work: shorter ones match everything. */
    const val MIN_LENGTH = 4

    /** A word this long may be one letter off (a typo, "freiren"). */
    private const val TYPO_FROM = 5

    /** A word of this length may stand for the start of a longer one ("hajime" for "hajimeru"). */
    private const val PREFIX_FROM = 3

    /** The words of [text]: lower case runs of letters and digits. */
    fun words(text: String): List<String> {
        val out = ArrayList<String>()
        val word = StringBuilder()
        for (char in text.lowercase()) {
            if (char.isLetterOrDigit()) {
                word.append(char)
            } else if (word.isNotEmpty()) {
                out += word.toString()
                word.clear()
            }
        }
        if (word.isNotEmpty()) out += word.toString()
        return out
    }

    /** [text] as one run of letters and digits. */
    fun compact(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

    /** Whether [query] names a work that goes by [titles]. */
    fun matches(
        query: String,
        titles: List<String>,
    ): Boolean {
        val whole = compact(query)
        if (whole.length < MIN_LENGTH) return false
        val asked = words(query)
        return titles.any { title -> compact(title).contains(whole) || coversEveryWord(asked, words(title)) }
    }

    /**
     * Every word asked for is a word of the title, the start of one, one letter off one, or the title's words run together
     * ("rezero" for "Re:Zero"). The words asked may also run together ("re zero" for "Rezero").
     */
    private fun coversEveryWord(
        asked: List<String>,
        title: List<String>,
    ): Boolean {
        if (asked.isEmpty()) return false
        val tokens = tokensOf(title)
        return variants(asked).any { variant -> variant.all { word -> tokens.any { sameWord(word, it) } } }
    }

    /** The words of a title, and every two or three that follow one another run together. */
    private fun tokensOf(words: List<String>): List<String> {
        val out = ArrayList(words)
        for (size in 2..3) {
            for (start in 0..words.size - size) out += words.subList(start, start + size).joinToString("")
        }
        return out
    }

    /** The words asked, and each way of running two that follow one another together. */
    private fun variants(words: List<String>): List<List<String>> {
        val out = ArrayList<List<String>>()
        out += words
        for (at in 0 until words.size - 1) {
            out += words.take(at) + (words[at] + words[at + 1]) + words.drop(at + 2)
        }
        return out
    }

    private fun sameWord(
        asked: String,
        title: String,
    ): Boolean =
        asked == title ||
            (asked.length >= PREFIX_FROM && title.startsWith(asked)) ||
            (asked.length >= TYPO_FROM && title.length >= TYPO_FROM && withinOne(asked, title))

    /** Whether [a] and [b] are one letter apart: one changed, one added, one left out or two next to each other swapped. */
    fun withinOne(
        a: String,
        b: String,
    ): Boolean {
        if (a == b) return true
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        if (a.length == b.length) {
            if (a.substring(i + 1) == b.substring(i + 1)) return true
            return i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
        }
        val (long, short) = if (a.length > b.length) a to b else b to a
        return long.substring(i + 1) == short.substring(i)
    }
}
