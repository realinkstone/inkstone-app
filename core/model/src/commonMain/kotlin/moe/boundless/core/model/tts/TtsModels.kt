package moe.boundless.core.model.tts

/** How good a voice is and what it costs: the groups the Voices page shows. */
public enum class TtsTier {
    /** The phone's own voices: no download. */
    Basic,

    /** A fast neural voice that runs well on any recent phone. */
    Standard,

    /** A deeper, more expressive neural voice that needs sentence streaming on a phone. */
    High,

    /** A large cloning model for a computer or the newest phones. */
    Studio,
}

/** One voice: the engine that makes it and its name inside that engine, such as `kokoro` and `bm_george`. */
public data class VoiceId(
    val engine: String,
    val name: String,
) {
    /** The text a voice is kept under in the settings, `engine:name`. */
    public val key: String get() = "$engine:$name"

    /** The voice id's engine and name. */
    public companion object {
        /** The voice [key] names, or null when it is not `engine:name`. */
        public fun parse(key: String?): VoiceId? {
            val text = key ?: return null
            val at = text.indexOf(':')
            if (at <= 0 || at == text.length - 1) return null
            return VoiceId(text.substring(0, at), text.substring(at + 1))
        }
    }
}

/** How much a compressor evens out loud and quiet words. */
public enum class Dynamics {
    Off,
    Light,
    Medium,
    Strong,
}

/**
 * What is done to the sound of a voice after it is made, whatever engine made it. [depthSemitones] is the gravitas control: it
 * lowers pitch and formants together, so the speaker sounds larger. Every value is held to its range by [clamped].
 */
public data class VoiceShaping(
    /** -6 to +6 semitones, pitch and formants together. Negative is deeper. */
    val depthSemitones: Double = 0.0,
    /** -6 to +9 dB of chest resonance (a low shelf at 110 Hz). */
    val warmthDb: Double = 0.0,
    /** -4 to +4 dB of consonant clarity (a peak at 3 kHz). */
    val presenceDb: Double = 0.0,
    /** -6 to +6 dB of air (a high shelf at 6 kHz). */
    val brightnessDb: Double = 0.0,
    val dynamics: Dynamics = Dynamics.Off,
    /** 0 to 100 percent of a short room reverb. */
    val roomPercent: Int = 0,
    /** 0.5 to 3 times, pitch kept. */
    val speed: Double = 1.0,
    /** 0 to 10 percent of small changes in speed from one sentence to the next. More makes the voice sound like several readers. */
    val paceVariancePercent: Int = 0,
) {
    /** The same shaping with every value inside its range. */
    public fun clamped(): VoiceShaping =
        copy(
            depthSemitones = depthSemitones.coerceIn(-6.0, 6.0),
            warmthDb = warmthDb.coerceIn(-6.0, 9.0),
            presenceDb = presenceDb.coerceIn(-4.0, 4.0),
            brightnessDb = brightnessDb.coerceIn(-6.0, 6.0),
            roomPercent = roomPercent.coerceIn(0, 100),
            speed = speed.coerceIn(0.5, 3.0),
            paceVariancePercent = paceVariancePercent.coerceIn(0, MAX_PACE_VARIANCE),
        )

    /** True when nothing but the speed changes the sound, so the DSP chain can be skipped. */
    public val isNeutral: Boolean
        get() =
            depthSemitones == 0.0 && warmthDb == 0.0 && presenceDb == 0.0 && brightnessDb == 0.0 &&
                dynamics == Dynamics.Off && roomPercent == 0
}

/** The most the pace may vary between sentences: beyond this the voice stops sounding like one reader. */
public const val MAX_PACE_VARIANCE: Int = 10

/** A named [VoiceShaping] the reader can pick, built in or saved by them. */
public data class ShapingPreset(
    val id: String,
    val name: String,
    val shaping: VoiceShaping,
    val builtIn: Boolean = true,
)

/** The presets that come with the app. */
public object ShapingPresets {
    public val Natural: ShapingPreset = ShapingPreset("natural", "Natural", VoiceShaping())
    public val GravitasSubtle: ShapingPreset =
        ShapingPreset("gravitas-subtle", "Gravitas Subtle", VoiceShaping(depthSemitones = -1.0, warmthDb = 3.0))
    public val GravitasDeep: ShapingPreset =
        ShapingPreset(
            "gravitas-deep",
            "Gravitas Deep",
            VoiceShaping(depthSemitones = -2.0, warmthDb = 5.0, dynamics = Dynamics.Medium, speed = 0.95),
        )
    public val GravitasEpic: ShapingPreset =
        ShapingPreset(
            "gravitas-epic",
            "Gravitas Epic",
            VoiceShaping(depthSemitones = -3.0, warmthDb = 6.0, dynamics = Dynamics.Medium, roomPercent = 20, speed = 0.9),
        )
    public val Audiobook: ShapingPreset =
        ShapingPreset(
            "audiobook",
            "Audiobook",
            VoiceShaping(warmthDb = 2.0, presenceDb = 1.0, dynamics = Dynamics.Light),
        )
    public val Bedtime: ShapingPreset =
        ShapingPreset(
            "bedtime",
            "Bedtime",
            VoiceShaping(depthSemitones = -1.0, warmthDb = 4.0, brightnessDb = -3.0, dynamics = Dynamics.Light, speed = 0.85),
        )
    public val Podcast: ShapingPreset =
        ShapingPreset(
            "podcast",
            "Podcast",
            VoiceShaping(warmthDb = 3.0, presenceDb = 2.0, dynamics = Dynamics.Strong, speed = 1.05),
        )

    /** A close, warm studio narrator: a little low end, a touch of air and a hint of room. */
    public val WarmNarrator: ShapingPreset =
        ShapingPreset(
            "warm-narrator",
            "Warm Narrator",
            VoiceShaping(depthSemitones = -0.5, warmthDb = 4.0, presenceDb = 1.0, dynamics = Dynamics.Light, roomPercent = 6, speed = 0.98),
        )
    public val Airy: ShapingPreset =
        ShapingPreset("airy", "Airy", VoiceShaping(depthSemitones = 0.5, brightnessDb = 3.0, presenceDb = 1.0, roomPercent = 10))
    public val Mellow: ShapingPreset =
        ShapingPreset(
            "mellow",
            "Mellow",
            VoiceShaping(warmthDb = 3.0, brightnessDb = -2.0, dynamics = Dynamics.Light, speed = 0.94),
        )
    public val Crisp: ShapingPreset =
        ShapingPreset("crisp", "Crisp", VoiceShaping(presenceDb = 3.0, brightnessDb = 1.5, dynamics = Dynamics.Medium))
    public val Round: ShapingPreset =
        ShapingPreset(
            "round",
            "Round",
            VoiceShaping(depthSemitones = -0.5, warmthDb = 5.0, brightnessDb = -1.0, dynamics = Dynamics.Light, roomPercent = 4),
        )

    /** Every built in preset, in the order the picker shows them. */
    public val all: List<ShapingPreset> =
        listOf(Natural, WarmNarrator, Airy, Mellow, Crisp, Round, GravitasSubtle, GravitasDeep, GravitasEpic, Audiobook, Bedtime, Podcast)
}

/** How long the voice stops after each kind of break, in milliseconds. Each is held to 0 to 2000 by [clamped]. */
public data class PauseSettings(
    val commaMs: Int = 180,
    val sentenceMs: Int = 350,
    val paragraphMs: Int = 700,
    val sceneBreakMs: Int = 1_200,
    val titleMs: Int = 900,
    /** After an ellipsis ("..." or the single character): the voice trails off and waits. */
    val ellipsisMs: Int = 550,
    /** After a dash that breaks a sentence ("I thought-" and then what came next). */
    val dashMs: Int = 260,
) {
    /** The same pauses with every value inside 0 to 2000. */
    public fun clamped(): PauseSettings =
        PauseSettings(
            commaMs.coerceIn(0, MAX_MS),
            sentenceMs.coerceIn(0, MAX_MS),
            paragraphMs.coerceIn(0, MAX_MS),
            sceneBreakMs.coerceIn(0, MAX_MS),
            titleMs.coerceIn(0, MAX_MS),
            ellipsisMs.coerceIn(0, MAX_MS),
            dashMs.coerceIn(0, MAX_MS),
        )

    private companion object {
        const val MAX_MS = 2_000
    }
}

/** What is left out when a chapter is read aloud. Each switch is a rule and [custom] adds the reader's own patterns. */
public data class SkipRules(
    val authorNotes: Boolean = true,
    val links: Boolean = true,
    val headings: Boolean = false,
    /** Square brackets and asterisk emphasis, often sound effects and notes. */
    val brackets: Boolean = false,
    /** Regular expressions; a line or phrase that matches is dropped. A pattern that is not valid is ignored. */
    val custom: List<String> = emptyList(),
)

/** What a listener chose: the voice, how it sounds, how it breaks, and what is left out. The pronunciation dictionary is kept on its own. */
public data class TtsSettings(
    val tier: TtsTier = TtsTier.Basic,
    val narrationVoice: VoiceId? = null,
    /** A second voice for what characters say, or null to use the narration voice for everything. */
    val dialogueVoice: VoiceId? = null,
    val shaping: VoiceShaping = VoiceShaping(),
    val pauses: PauseSettings = PauseSettings(),
    val skip: SkipRules = SkipRules(),
    /** Go on to the next chapter by itself. */
    val autoAdvance: Boolean = true,
    /** The reader's auto scroll button reads the chapter aloud instead of scrolling it. */
    val autoButtonReadsAloud: Boolean = false,
    /** Laughs, hums and the like ("hehehe", "fufufu", "hmmmm") are said as sounds and not spelled out. */
    val vocalSounds: Boolean = true,
    /** Characters the reader named, each with the voice that says their lines. */
    val characters: List<CharacterVoice> = emptyList(),
)

/** A character the reader named and the voice that says what they say; a null voice uses the dialogue voice. */
public data class CharacterVoice(
    val name: String,
    val voice: VoiceId? = null,
)
