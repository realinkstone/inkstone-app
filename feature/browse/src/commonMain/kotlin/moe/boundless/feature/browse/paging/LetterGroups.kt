package moe.boundless.feature.browse.paging

import moe.boundless.feature.browse.LetterGroup

private const val FIRST_LETTER = 65
private const val LAST_LETTER = 90
private const val DEFAULT_SAMPLE = 16
private const val ORDERED_SHARE = 0.8

/** The letters of an alphabetical Sheet (the Flutter v4 letter spines): which letter a title files under and the bands they make. */
internal object LetterGroups {
    /** The letter a title files under, `#` for a number, a symbol or a script that is not Latin. */
    fun letterOf(title: String): String {
        val trimmed = title.trimStart()
        if (trimmed.isEmpty()) return "#"
        val upper = trimmed[0].uppercase()
        if (upper.length != 1) return "#"
        val code = upper[0].code
        return if (code in FIRST_LETTER..LAST_LETTER) upper else "#"
    }

    /** Whether [titles] really run A to Z (or Z to A), so a letter band is honest. */
    fun alphaOrderConfirmed(
        titles: List<String>,
        reverse: Boolean = false,
        minLetters: Int = 2,
        sample: Int = DEFAULT_SAMPLE,
    ): Boolean {
        val letters = titles.take(sample).map(::letterOf)
        if (letters.filter { it != "#" }.toSet().size < minLetters) return false
        var ordered = 0
        for (i in 1 until letters.size) {
            val before = rank(letters[i - 1])
            val after = rank(letters[i])
            if (if (reverse) after <= before else after >= before) ordered += 1
        }
        return ordered >= ORDERED_SHARE * (letters.size - 1)
    }

    /** The titles in letter bands in order (reversed for Z to A), or null when they do not run in order. Indices point into [titles]. */
    fun of(
        titles: List<String>,
        reverse: Boolean = false,
    ): List<LetterGroup>? {
        if (!alphaOrderConfirmed(titles, reverse = reverse, minLetters = 1, sample = titles.size)) return null
        val byLetter = LinkedHashMap<String, MutableList<Int>>()
        titles.forEachIndexed { index, title -> byLetter.getOrPut(letterOf(title)) { ArrayList() }.add(index) }
        val letters = byLetter.keys.sortedBy { if (reverse) -rank(it) else rank(it) }
        return letters.map { LetterGroup(it, byLetter.getValue(it)) }
    }

    private fun rank(letter: String): Int = if (letter == "#") 0 else letter[0].code - (FIRST_LETTER - 1)
}
