package moe.boundless.data.tts

import moe.boundless.core.model.tts.VoiceId

/** The phone's voices and Kokoro for the listen controller. */
public class AppleListenEngines(
    platform: NeuralVoicePlatform,
) : ListenEngines {
    private val system = AppleSystemVoiceEngine()
    private val neural = NeuralPcmEngine(platform)

    override fun engineFor(voice: VoiceId?): TtsEngine = if (voice != null && NeuralPacks.locate(voice) != null) neural else system

    override val player: PcmPlayer = ApplePcmPlayer(platform)
}
