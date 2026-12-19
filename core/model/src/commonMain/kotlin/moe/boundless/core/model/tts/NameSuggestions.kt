package moe.boundless.core.model.tts

/** A word the voice is likely to say badly and how often it appears, for the "Names in this chapter" list. */
public data class NameCandidate(
    val text: String,
    val count: Int,
    /** True for Chinese, Japanese or Korean text. */
    val cjk: Boolean,
    /** A respelling to start from when the name is pinyin, else null. */
    val suggestion: String?,
)

/**
 * Finds the names in a chapter that deserve an entry: capitalized words that never appear in lower case and repeat, and pairs and
 * triples of Han characters that repeat. Words that already have an entry are left out. It is a guess to save the reader the hunt.
 */
public object NameSuggestions {
    private val skip =
        setOf(
            "I",
            "I'm",
            "I'll",
            "I've",
            "I'd",
            "Mr",
            "Mrs",
            "Ms",
            "Dr",
            "Miss",
            "God",
            "Sir",
            "Lord",
            "Lady",
            "The",
            "Then",
            "But",
            "And",
            "He",
            "She",
            "It",
            "They",
            "We",
            "You",
            "This",
            "That",
            "There",
            "These",
            "Those",
            "When",
            "What",
            "Where",
            "Why",
            "How",
            "Who",
            "If",
            "As",
            "At",
            "In",
            "On",
            "For",
            "With",
            "After",
            "Before",
            "While",
            "Now",
            "Maybe",
            "Perhaps",
            "So",
            "Yet",
            "Still",
            "Just",
            "Not",
            "No",
            "Yes",
            "Do",
            "Did",
            "Is",
            "Was",
            "Are",
            "Were",
            "Her",
            "His",
            "My",
            "Our",
            "Your",
            "Their",
            "Its",
            "One",
            "Some",
            "All",
            "Every",
            "Each",
            "Once",
            "Even",
            "Only",
            "Suddenly",
            "Finally",
            "However",
            "Or",
            "Of",
            "To",
            "From",
            "By",
            "Because",
            "Though",
            "Although",
            "Until",
            "Since",
            "Whatever",
            "Whoever",
        )
    private val particles = "的了是在不和有我他她它你这那就也都说吗呢吧啊着过把被让给对从到为与及".toSet()

    /** The candidates in [text], most frequent first, at most [limit], none of which [known] already covers. */
    public fun find(
        text: String,
        known: Set<String> = emptySet(),
        minCount: Int = 2,
        limit: Int = 40,
    ): List<NameCandidate> {
        val knownLower = known.map { it.lowercase() }.toSet()
        val tokens =
            text
                .split(
                    Regex("""[\s,;:"“”()\[\]]+"""),
                ).map { it.trim('.', '!', '?', '…', '\'', '’', '-', '—') }
                .filter { it.isNotEmpty() }
        val lowercaseSeen = tokens.filter { it[0].isLowerCase() }.map { it.lowercase() }.toSet()
        val counts = LinkedHashMap<String, Int>()
        for (word in tokens) {
            if (word.length < 2 || !word[0].isUpperCase() || word in skip || word.any { it.isDigit() }) continue
            if (!word.all { it.isLetter() || it == '\'' || it == '’' || it == '-' }) continue
            if (word.drop(1).all { it.isUpperCase() }) continue
            val key = word.removeSuffix("'s").removeSuffix("’s")
            if (key.length < 2 || key.lowercase() in lowercaseSeen) continue
            counts[key] = (counts[key] ?: 0) + 1
        }
        val out = ArrayList<NameCandidate>()
        for ((word, n) in counts) {
            if (n >= minCount &&
                word.lowercase() !in knownLower
            ) {
                out += NameCandidate(word, n, cjk = false, suggestion = PinyinRespeller.suggest(word))
            }
        }
        out += hanCandidates(text, knownLower, minCount + 1)
        return out.sortedByDescending { it.count }.take(limit)
    }

    // Repeating pairs and triples of Han characters, keeping the longest of those that repeat the same number of times.
    private fun hanCandidates(
        text: String,
        knownLower: Set<String>,
        minCount: Int,
    ): List<NameCandidate> {
        val counts = LinkedHashMap<String, Int>()
        var run = StringBuilder()

        fun flush() {
            for (length in 2..3) {
                for (i in 0..run.length - length) {
                    val piece = run.substring(i, i + length)
                    if (piece.none { it in particles }) counts[piece] = (counts[piece] ?: 0) + 1
                }
            }
            run = StringBuilder()
        }
        for (c in text + ' ') {
            if (c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF') run.append(c) else flush()
        }
        val frequent = counts.filter { it.value >= minCount }
        return frequent
            .filter { (piece, n) -> frequent.none { (other, m) -> other.length > piece.length && other.contains(piece) && m == n } }
            .filter { it.key !in knownLower }
            .map { (piece, n) -> NameCandidate(piece, n, cjk = true, suggestion = null) }
    }
}
