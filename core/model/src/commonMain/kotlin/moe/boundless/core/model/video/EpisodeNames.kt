package moe.boundless.core.model.video

/** What an episode name says the item is, apart from a plain numbered episode. */
public enum class EpisodeKind {
    Episode,
    Special,
    Ova,
    Movie,
}

/**
 * An episode name taken apart. [label] is the number as a viewer reads it ("Episode 3", "Episode 12.5", "Special 1", "OVA 2",
 * "Movie"), empty when the name and the number say nothing. [title] is what is left of the name, or null when nothing is.
 */
public data class EpisodeName(
    val label: String,
    val title: String?,
    val kind: EpisodeKind = EpisodeKind.Episode,
)

/**
 * Splits a source's episode name ("Episode 3: A Dim Light Amid Despair: Humanity's Comeback (1)") into the number label and
 * the episode's own title, so a row can show the number once. Pure.
 */
public object EpisodeNames {
    private const val SEPARATORS = ":\\-\u2013\u2014|.)\\],："

    // "S2E5", "Season 2 Episode 5", "Episode 3", "Ep. 3", "EP03", "E3". The season, when written, is dropped.
    private val episode =
        Regex(
            "^(?:(?:S(?:eason)?\\s*\\d+)\\s*[,.\\-:]?\\s*)?(?:Episode|Ep\\.?|E)\\s*0*(\\d+(?:\\.\\d+)?)(?![A-Za-z0-9])",
            RegexOption.IGNORE_CASE,
        )

    // The Japanese "第3話".
    private val japanese = Regex("^第\\s*(\\d+)\\s*[話话回]")

    // "Special 1", "OVA 2", "Movie", "Recap".
    private val extra =
        Regex(
            "^(Specials?|OVAs?|OADs?|ONAs?|Movies?|Films?|Recaps?|Extras?)(?![A-Za-z0-9])\\.?\\s*(?:0*(\\d+(?:\\.\\d+)?)(?![A-Za-z0-9]))?",
            RegexOption.IGNORE_CASE,
        )

    // "3. Title", "03 - Title", "3) Title".
    private val bare = Regex("^0*(\\d+(?:\\.\\d+)?)\\s*([.)\\-\u2013\u2014:])\\s+(?=\\S)")
    private val onlyNumber = Regex("^0*(\\d+(?:\\.\\d+)?)$")
    private val bracketed = Regex("[\\[(]\\s*(OVA|OAD|ONA|Special|Recap|Movie|Film|Extra)\\s*[\\])]", RegexOption.IGNORE_CASE)

    // The marks between a prefix and the title. A dot or a bracket counts only before a space, so "...And Then" keeps its dots.
    private val leadingSeparators = Regex("^(?:[\\s:\\-\u2013\u2014|\uFF1A,]|[.)\\]](?=\\s))+")

    /** Takes [name] apart. [number] is the chapter's own number, used when the name carries none. */
    public fun parse(
        name: String,
        number: Double = 0.0,
    ): EpisodeName {
        val text = name.replace(' ', ' ').trim()
        val fallback = numberLabel(number)
        if (text.isEmpty()) return EpisodeName(fallback, null)
        extraPrefix(text)?.let { return it }
        episode.find(text)?.let { return afterPrefix(text, it, "Episode ${plain(it.groupValues[1])}") }
        japanese.find(text)?.let { return afterPrefix(text, it, "Episode ${it.groupValues[1].trimStart('0').ifEmpty { "0" }}") }
        onlyNumber.find(text)?.let { return EpisodeName("Episode ${plain(it.groupValues[1])}", null) }
        bare.find(text)?.let { match ->
            val shown = match.groupValues[1].toDoubleOrNull()
            // A dot or a bracket after the number is a list marker. A dash or colon has to repeat the chapter's own number.
            val marker = match.groupValues[2] in listOf(".", ")")
            if (shown != null && (marker || number <= 0.0 || shown == number)) {
                return afterPrefix(text, match, "Episode ${plain(match.groupValues[1])}")
            }
        }
        // A source that names nothing sends the word "Episode" alone.
        if (generic.matches(text)) return EpisodeName(fallback, null)
        return EpisodeName(fallback, text, kindOf(text))
    }

    /** What the name says the item is: the word it starts with, or a bracketed marker such as "(OVA)". A plain name is an episode. */
    public fun kindOf(name: String): EpisodeKind {
        val text = name.trim()
        extraPrefix(text)?.let { return it.kind }
        val marker = bracketed.find(text)?.groupValues?.get(1) ?: return EpisodeKind.Episode
        return kindOfWord(marker)
    }

    private fun extraPrefix(text: String): EpisodeName? {
        val match = extra.find(text) ?: return null
        val rest = text.substring(match.range.last + 1).trimStart()
        val numberText = match.groupValues[2]
        // "Special Training Arc" is an episode's name; "Special 1", "Special: Beach" and "Movie 2 Mugen Train" are not.
        if (numberText.isEmpty() && rest.isNotEmpty() && rest[0] !in SEPARATORS_SET) return null
        val word = match.groupValues[1]
        val kind = kindOfWord(word)
        val head = canonicalWord(word)
        val label = if (numberText.isEmpty()) head else "$head ${plain(numberText)}"
        return EpisodeName(label, cleaned(rest), kind)
    }

    private fun afterPrefix(
        text: String,
        match: MatchResult,
        label: String,
    ): EpisodeName = EpisodeName(label, cleaned(text.substring(match.range.last + 1)), EpisodeKind.Episode)

    // The rest of the name, without the separators that joined it to the prefix. Null when nothing is left or it only repeats the label.
    private fun cleaned(rest: String): String? {
        val title = rest.replace(leadingSeparators, "").trim()
        if (title.isEmpty()) return null
        return title.takeUnless { generic.matches(it) }
    }

    private val generic = Regex("^(?:Episode|Ep\\.?)(?:\\s*\\d+(?:\\.\\d+)?)?$", RegexOption.IGNORE_CASE)

    private val SEPARATORS_SET = SEPARATORS.replace("\\", "").toSet()

    private fun kindOfWord(word: String): EpisodeKind =
        when (word.lowercase().trimEnd('s')) {
            "ova", "oad", "ona" -> EpisodeKind.Ova
            "movie", "film" -> EpisodeKind.Movie
            else -> EpisodeKind.Special
        }

    private fun canonicalWord(word: String): String =
        when (word.lowercase().trimEnd('s')) {
            "ova" -> "OVA"
            "oad" -> "OAD"
            "ona" -> "ONA"
            "movie" -> "Movie"
            "film" -> "Film"
            "recap" -> "Recap"
            "extra" -> "Extra"
            else -> "Special"
        }

    private fun numberLabel(number: Double): String = if (number > 0.0) "Episode ${formatNumber(number)}" else ""

    // "05" and "5.50" read as 5 and 5.5.
    private fun plain(digits: String): String = digits.toDoubleOrNull()?.let(::formatNumber) ?: digits

    /** A number as a viewer writes it: 12, 12.5. */
    public fun formatNumber(number: Double): String =
        if (number.isFinite() && number == number.toLong().toDouble() && kotlin.math.abs(number) < WHOLE_LIMIT) {
            number.toLong().toString()
        } else {
            number.toString()
        }

    private const val WHOLE_LIMIT = 1.0e15
}
