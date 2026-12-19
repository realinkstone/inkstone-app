package moe.boundless.kmp.player.logic

import java.util.Locale

/** A track as the default rules see it: its place in the panel's list, what it says about itself, and whether it plays now. */
internal data class TrackInfo(
    val id: Int,
    val language: String?,
    val label: String?,
    val selected: Boolean = false,
)

/** What the viewer chose for a source's subtitles, kept so the next episode starts the same way. */
internal sealed interface SubtitleChoice {
    /** The viewer turned subtitles off. */
    data object Off : SubtitleChoice

    /** The viewer picked this track. */
    data class Track(
        val language: String,
        val label: String,
    ) : SubtitleChoice

    companion object {
        private const val OFF = "off"
        private const val TRACK = "track"
        private const val SEPARATOR = '\u001F'
        private const val PARTS = 3

        /** The text a choice is kept as. */
        fun encode(choice: SubtitleChoice): String =
            when (choice) {
                Off -> OFF
                is Track -> listOf(TRACK, choice.language, choice.label).joinToString(SEPARATOR.toString())
            }

        /** The choice kept as [text], or null for none and for text this build did not write. */
        fun decode(text: String?): SubtitleChoice? {
            if (text.isNullOrBlank()) return null
            if (text == OFF) return Off
            val parts = text.split(SEPARATOR, limit = PARTS)
            return if (parts.size == PARTS && parts[0] == TRACK) Track(parts[1], parts[2]) else null
        }
    }
}

/** What to do with the subtitle track once the stream's tracks are known. */
internal sealed interface SubtitlePick {
    /** Leave the selection as the stream and the player made it. */
    data object Keep : SubtitlePick

    /** Turn subtitles off. */
    data object Off : SubtitlePick

    /** Turn on the track with this id. */
    data class Select(
        val id: Int,
    ) : SubtitlePick
}

/**
 * What the viewer hears. It decides whether subtitles start on and which remembered choice applies, so a viewer who turned subtitles
 * off for an English dub has not turned them off for the same show in Japanese. [suffix] goes after the source id in the stored key.
 */
internal enum class Spoken(
    val suffix: String,
) {
    English("#en"),
    Other("#other"),
}

/**
 * The subtitle a new episode starts with. The viewer's own choice for the source wins (Off stays off, a chosen track is picked again
 * when the episode has it). Without one, a stream that is not in English plays with its English subtitles on: the stream's own label,
 * its audio track and the source's language say what is spoken, in that order. Pure, so a test pins it.
 */
internal object SubtitleDefault {
    private val NO_DEFAULT_PREFIXES = listOf("en", "multi")
    private val NO_DEFAULT_CODES = setOf("mul", "all", "und", "xx", "zxx")
    private val ENGLISH_CODES = setOf("en", "eng")
    private val WEAK_WORDS = listOf("sign", "song", "forced")

    /** Whether a source in [language] should start with English subtitles. Not for English, for "multi" and "all", and not for none. */
    fun needsEnglish(language: String?): Boolean {
        val code = language?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (code.isEmpty() || code in NO_DEFAULT_CODES) return false
        return NO_DEFAULT_PREFIXES.none { code.startsWith(it) }
    }

    /** Whether a track is English: its language is `en` or `eng` (with or without a region), or its label says English. */
    fun isEnglish(
        language: String?,
        label: String?,
    ): Boolean = primary(language) in ENGLISH_CODES || label?.contains("english", ignoreCase = true) == true

    /**
     * What is spoken: the playing stream's own label first ("Auto, Japanese audio"), then the audio track the player plays (its
     * language, then its name), then the source's language. English when nothing names another language.
     */
    fun spoken(
        streamLabel: String?,
        audio: List<TrackInfo>,
        sourceLanguage: String?,
    ): Spoken {
        streamLabel?.let(AudioVariants::language)?.let { return if (isEnglishName(it)) Spoken.English else Spoken.Other }
        val track = audio.firstOrNull { it.selected } ?: audio.singleOrNull()
        primary(track?.language)?.let { return if (it in ENGLISH_CODES) Spoken.English else Spoken.Other }
        val name = track?.label?.trim().orEmpty()
        if (name.contains("english", ignoreCase = true)) return Spoken.English
        if (name.isNotEmpty() && AudioVariants.language(name) != null) return Spoken.Other
        return if (needsEnglish(sourceLanguage)) Spoken.Other else Spoken.English
    }

    private fun isEnglishName(name: String): Boolean = name.contains("english", ignoreCase = true) || primary(name) in ENGLISH_CODES

    /**
     * The choice the viewer made for what is [spoken], else the one kept before choices were told apart by what is spoken (under the
     * source id alone), so an update does not forget what viewers chose. [read] looks a stored key up.
     */
    fun remembered(
        sourceId: String,
        spoken: Spoken,
        read: (String) -> SubtitleChoice?,
    ): SubtitleChoice? = read(sourceId + spoken.suffix) ?: read(sourceId)

    /** The pick for an episode whose tracks are [text] (subtitles). [remembered] is the viewer's own choice for what is [spoken]. */
    fun pick(
        spoken: Spoken,
        remembered: SubtitleChoice?,
        text: List<TrackInfo>,
    ): SubtitlePick {
        when (remembered) {
            SubtitleChoice.Off -> return if (text.any { it.selected }) SubtitlePick.Off else SubtitlePick.Keep
            is SubtitleChoice.Track -> matching(remembered, text)?.let { return select(it) }
            null -> Unit
        }
        if (spoken == Spoken.English) return SubtitlePick.Keep
        val english = text.filter { isEnglish(it.language, it.label) }
        val chosen = english.firstOrNull { !isWeak(it) } ?: english.firstOrNull() ?: return SubtitlePick.Keep
        return select(chosen)
    }

    /** The pick when the stream does not name its language (a plain quality label): the audio track and the source say what is spoken. */
    fun pick(
        sourceLanguage: String?,
        remembered: SubtitleChoice?,
        text: List<TrackInfo>,
        audio: List<TrackInfo>,
        streamLabel: String? = null,
    ): SubtitlePick = pick(spoken(streamLabel, audio, sourceLanguage), remembered, text)

    // The track the viewer chose before: the same label and language, then the same label, then the same language.
    private fun matching(
        choice: SubtitleChoice.Track,
        text: List<TrackInfo>,
    ): TrackInfo? {
        val label = choice.label.trim()
        val language = primary(choice.language)
        val sameLabel = if (label.isEmpty()) emptyList() else text.filter { it.label?.trim().equals(label, ignoreCase = true) }
        val sameLanguage = if (language == null) emptyList() else text.filter { primary(it.language) == language }
        return sameLabel.firstOrNull { primary(it.language) == language }
            ?: sameLabel.firstOrNull()
            ?: sameLanguage.firstOrNull { !isWeak(it) }
            ?: sameLanguage.firstOrNull()
    }

    // Signs and songs or forced lines only: not the track a viewer wants all the way through.
    private fun isWeak(track: TrackInfo): Boolean =
        track.label?.let { label -> WEAK_WORDS.any { label.contains(it, ignoreCase = true) } } == true

    private fun select(track: TrackInfo): SubtitlePick = if (track.selected) SubtitlePick.Keep else SubtitlePick.Select(track.id)

    // "en-US" and "en_GB" are "en"; blank and "und" are no language.
    private fun primary(code: String?): String? {
        val text =
            code
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?.replace('_', '-')
                ?.substringBefore('-')
                .orEmpty()
        return text.takeIf { it.isNotEmpty() && it != "und" }
    }
}
