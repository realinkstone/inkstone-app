package moe.boundless.data.tts

import moe.boundless.core.model.tts.EngineCapabilities
import moe.boundless.core.model.tts.IpaSpan
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId

/** Whether a voice sounds male, female or neither, for the Voices page filter. */
public enum class VoiceGender {
    Female,
    Male,
    Neutral,
}

/** One voice an engine offers. */
public data class VoiceInfo(
    val id: VoiceId,
    val displayName: String,
    /** A BCP 47 tag such as `en-US` or `zh-CN`. */
    val language: String,
    val gender: VoiceGender = VoiceGender.Neutral,
    val tier: TtsTier,
    /** False for a voice that is listed but not downloaded yet. */
    val installed: Boolean = true,
    /** What the download takes, or null when there is none or it is not known. */
    val downloadBytes: Long? = null,
)

/** Mono sound as floats in [-1, 1]. */
public class Pcm(
    public val samples: FloatArray,
    public val sampleRate: Int,
) {
    /** How long it plays, in milliseconds. */
    public val durationMs: Long get() = if (sampleRate <= 0) 0L else samples.size * 1_000L / sampleRate
}

/** A way of turning text into speech: a set of voices and what the engine can take. */
public interface TtsEngine {
    /** The first half of a [VoiceId]: `system`, `kokoro`, `supertonic`. */
    public val engineId: String

    public val tier: TtsTier

    public val capabilities: EngineCapabilities

    /** The voices now, installed or not. */
    public suspend fun voices(): List<VoiceInfo>
}

/**
 * An engine that makes sound the app plays itself (the neural voices). Making a sentence takes time and can run ahead of the one
 * playing, and the sound is shaped by the app after it is made.
 */
public interface PcmEngine : TtsEngine {
    /** False when [synthesize] ignores `speed`, so the app stretches the sound instead. */
    public val supportsNativeSpeed: Boolean get() = true

    /** The sound of [text] in [voice] at [speed] times (1 is natural). [spans] carry phonemes where the engine takes them. */
    public suspend fun synthesize(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ): Pcm
}

/** An engine that speaks by itself through the system (the phone's own voices) and cannot give the sound back to be shaped. */
public interface DirectEngine : TtsEngine {
    /** Speaks [text] and returns when it has finished. Cancelling the caller stops the speech. */
    public suspend fun speak(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    )
}

/** Plays sound made by a [PcmEngine]. */
public interface PcmPlayer {
    /** Plays [pcm] at [volume] (0 to 1) and returns when it has finished. Cancelling the caller stops the sound at once. */
    public suspend fun play(
        pcm: Pcm,
        volume: Float,
    )
}
