package moe.boundless.core.model.migration

import kotlin.math.roundToInt

/**
 * Library Migration's matching: whether a title on another source is "probably the same work" (the Flutter `title_similarity`,
 * `deep_search_queries`, `source_match` and `chapter_number_key`). Two sources romanize and punctuate one title slightly
 * differently all the time, so a score from 0 to 1 stands in for a yes or no.
 */
public object MigrationMatching {
    /** A score at or above this is confident enough to move without the reader looking at the match. */
    public const val FOUND_THRESHOLD: Double = 0.82

    /** Below this a result is not worth reviewing; the title counts as not found. */
    public const val REVIEW_THRESHOLD: Double = 0.4

    private val notAlphanumeric = Regex("[^a-z0-9\\s]")
    private val whitespaceRun = Regex("\\s+")
    private val headDelimiter = Regex("[:\\uFF1A(\\[\\u2013\\u2014]|\\s-\\s")
    private val notLetterOrDigit = Regex("[^a-z0-9]+")

    /** Lowercase, everything but letters, digits and spaces dropped, spaces collapsed: "Solo-Leveling!" and "SOLO LEVELING" agree. */
    public fun normalizeTitle(title: String): String =
        title
            .lowercase()
            .replace(notAlphanumeric, " ")
            .replace(whitespaceRun, " ")
            .trim()

    /** The Sorensen-Dice coefficient over character bigrams of the normalized titles, 0 to 1. */
    public fun titleSimilarity(
        a: String,
        b: String,
    ): Double {
        val left = normalizeTitle(a)
        val right = normalizeTitle(b)
        if (left == right) return 1.0
        if (left.isEmpty() || right.isEmpty()) return 0.0
        val leftGrams = bigrams(left)
        val rightGrams = bigrams(right)
        val shared = leftGrams.count { it in rightGrams }
        return (2.0 * shared) / (leftGrams.size + rightGrams.size)
    }

    /** Whether a score lands in Found, Review or Not Found. */
    public fun statusOf(score: Double): MigrationStatus =
        when {
            score >= FOUND_THRESHOLD -> MigrationStatus.Found
            score >= REVIEW_THRESHOLD -> MigrationStatus.Review
            else -> MigrationStatus.NotFound
        }

    /** The score as a whole percent, for "93% match". */
    public fun percent(score: Double): Int = (score * PERCENT).roundToInt()

    /**
     * Search phrases for finding [title] on a source that does not list it under the exact same name, most specific first: the
     * full title, the part before a colon, spaced dash or opening bracket, then that text with trailing words dropped one at a
     * time down to two words. Never repeats a phrase.
     */
    public fun deepSearchQueries(
        title: String,
        limit: Int? = null,
    ): List<String> {
        val full = collapse(title)
        if (full.isEmpty()) return emptyList()
        val queries = arrayListOf(full)
        val seen = hashSetOf(full.lowercase())

        fun add(query: String) {
            if (query.isNotEmpty() && seen.add(query.lowercase())) queries += query
        }
        var base = full
        val cut = headDelimiter.find(full)
        if (cut != null) {
            val head = collapse(full.substring(0, cut.range.first))
            if (head.length >= MIN_HEAD_LENGTH) {
                add(head)
                base = head
            }
        }
        val words = base.split(' ').toMutableList()
        while (words.size > MIN_WORDS) {
            words.removeAt(words.lastIndex)
            add(words.joinToString(" "))
        }
        return if (limit == null) queries else queries.take(limit)
    }

    /** A source's name or id with everything but letters and digits dropped: "Asura Scans" and "asurascans" are one key. */
    public fun sourceNameKey(text: String): String = text.lowercase().replace(notLetterOrDigit, "")

    /** Whether the installed source ([id] and [name]) goes by the name [label]. False for a label with no letters or digits. */
    public fun sourceMatchesLabel(
        id: String,
        name: String,
        label: String,
    ): Boolean {
        val key = sourceNameKey(label)
        if (key.isEmpty()) return false
        return sourceNameKey(id) == key || sourceNameKey(name) == key
    }

    /**
     * A chapter number as a comparable key, thousandths, or null for a chapter with no real number. A source that sends none leaves
     * the number at 0, which would match every other unnumbered chapter, so 0 and below never map. 12.5 and 12.50 are one key.
     */
    public fun chapterNumberKey(number: Double?): Int? {
        if (number == null || number.isNaN() || number.isInfinite() || number <= 0.0) return null
        return (number * THOUSAND).roundToInt()
    }

    private fun bigrams(text: String): Set<String> =
        if (text.length <
            2
        ) {
            setOf(text)
        } else {
            (0 until text.length - 1).mapTo(HashSet()) { text.substring(it, it + 2) }
        }

    private fun collapse(text: String): String = text.replace(whitespaceRun, " ").trim()

    private const val MIN_HEAD_LENGTH = 3
    private const val MIN_WORDS = 2
    private const val PERCENT = 100.0
    private const val THOUSAND = 1000.0
}

/** Where a searched title landed. */
public enum class MigrationStatus {
    Searching,
    Found,
    Review,
    NotFound,
}
