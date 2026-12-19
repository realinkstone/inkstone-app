package moe.boundless.data.tts

/**
 * What the Voices page does with the voices the phone lists: hides the novelty and the very old robotic ones, and puts the best
 * quality first. Pure, so both platforms sort the same way from one test.
 */
public object SystemVoiceRules {
    // Apple's novelty voices and the Macintalk era robots: listed by the system but never what a reader wants for a chapter.
    private val hiddenNames =
        setOf(
            "Bad News",
            "Bahh",
            "Bells",
            "Boing",
            "Bubbles",
            "Cellos",
            "Good News",
            "Jester",
            "Organ",
            "Superstar",
            "Trinoids",
            "Whisper",
            "Wobble",
            "Zarvox",
            "Albert",
            "Fred",
            "Junior",
            "Kathy",
            "Ralph",
            "Princess",
            "Deranged",
            "Hysterical",
            "Pipe Organ",
            "Eddy",
            "Flo",
            "Grandma",
            "Grandpa",
            "Reed",
            "Rocko",
            "Sandy",
            "Shelley",
        )

    /** True for a voice that should not be offered: novelty, robotic, and the "Eloquence" synthesizer voices. */
    public fun isHidden(
        name: String,
        identifier: String,
    ): Boolean = name in hiddenNames || identifier.contains("eloquence", ignoreCase = true)

    /** Higher is better: Premium (3), Enhanced (2), then the rest (1). */
    public fun rank(quality: Int): Int = quality.coerceIn(1, 3)

    /** The label for a quality level, empty for the basic one. */
    public fun qualityLabel(quality: Int): String =
        when (quality) {
            3 -> "Premium"
            2 -> "Enhanced"
            else -> ""
        }

    /** [voices] without the hidden ones, best quality first, then by language and name. */
    public fun arrange(voices: List<RawSystemVoice>): List<RawSystemVoice> =
        voices
            .filterNot { isHidden(it.name, it.identifier) }
            .sortedWith(compareByDescending<RawSystemVoice> { rank(it.quality) }.thenBy { it.language }.thenBy { it.name })
}

/** A voice as the system reports it, before it becomes a [VoiceInfo]. */
public data class RawSystemVoice(
    val identifier: String,
    val name: String,
    val language: String,
    /** 1 default, 2 enhanced, 3 premium. */
    val quality: Int,
    val gender: VoiceGender = VoiceGender.Neutral,
    /** False for a voice that needs the network (Android), which is left out. */
    val offline: Boolean = true,
)
