package moe.boundless.data.tts

import moe.boundless.core.model.tts.VoiceId

/** The engines and the player a platform offers the listen controller. */
public interface ListenEngines {
    /** The engine that makes [voice], or the platform's default engine for null, or null when there is none. */
    public fun engineFor(voice: VoiceId?): TtsEngine?

    public val player: PcmPlayer
}

/** A platform with no engines: reading aloud is not offered. */
public object NoListenEngines : ListenEngines {
    override fun engineFor(voice: VoiceId?): TtsEngine? = null

    override val player: PcmPlayer =
        object : PcmPlayer {
            override suspend fun play(
                pcm: Pcm,
                volume: Float,
            ) {}
        }
}
