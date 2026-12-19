package moe.boundless.data.tts

import kotlinx.coroutines.delay
import moe.boundless.core.model.tts.ShapingDsp
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.core.model.tts.VoiceShaping
import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

/** The phone's own voices and the neural ones (once Swift has installed its half) for the settings page, the reader's languages first. */
public class AppleVoicePlayground(
    private val platform: NeuralVoicePlatform,
    private val engine: AppleSystemVoiceEngine = AppleSystemVoiceEngine(),
) : VoicePlayground {
    private val neural: NeuralVoiceDelegate? get() = platform.delegate

    override suspend fun voices(): List<VoiceInfo> {
        val wanted = NSLocale.preferredLanguages.filterIsInstance<String>().map { it.substringBefore('-').lowercase() }
        val packs = neural?.let { n -> NeuralPacks.all { n.isInstalled(it) } }.orEmpty()
        packs.firstOrNull { p -> neural?.isInstalled(p.id) == true }?.let { neural?.warmUp(it.id) }
        // The neural voices go ahead of the phone's within a language, and the best tier first among them.
        val neuralVoices = packs.flatMap { it.voices }.sortedBy { if (it.tier == moe.boundless.core.model.tts.TtsTier.High) 0 else 1 }
        return (neuralVoices + engine.voices()).sortedBy { v ->
            val at = wanted.indexOf(v.language.substringBefore('-').lowercase())
            if (at < 0) wanted.size else at
        }
    }

    override suspend fun packs(): List<VoicePack> {
        val n = neural ?: return emptyList()
        return NeuralPacks
            .all {
                n.isInstalled(it)
            }.map { VoicePack(it.id, it.name, it.description, it.bytes, n.isInstalled(it.id), it.voices.size, it.engine) }
    }

    override suspend fun download(
        id: String,
        onProgress: (Double) -> Unit,
    ): String? {
        val n = neural ?: return "Neural voices are not available on this device."
        if (NeuralPacks.all { false }.none { it.id == id }) return "Unknown voice pack."
        n.startDownload(id)
        while (n.isDownloading(id)) {
            onProgress(n.downloadProgress(id))
            delay(300)
        }
        return if (n.isInstalled(id)) null else n.downloadError(id) ?: "The download did not finish."
    }

    override suspend fun remove(id: String) {
        neural?.remove(id)
    }

    private val pcm by lazy { NeuralPcmEngine(platform) }
    private val player by lazy { ApplePcmPlayer(platform) }

    override suspend fun speak(
        text: String,
        voice: VoiceId?,
        speed: Double,
        shaping: VoiceShaping,
    ) {
        if (voice != null && NeuralPacks.locate(voice) != null && neural != null) {
            // Sentence by sentence, so the first is heard while the rest are made; each is shaped by the reader's settings.
            val sentences =
                moe.boundless.core.model.tts.SentenceSplitter
                    .sentences(text)
                    .filter { it.isNotBlank() }
            for (sentence in sentences.ifEmpty { listOf(text) }) {
                val raw = pcm.synthesize(sentence, voice, speed, emptyList())
                val shaped = ShapingDsp.shape(raw.samples, raw.sampleRate, shaping, applySpeed = false)
                player.play(Pcm(shaped, raw.sampleRate), 1f)
            }
            return
        }
        val id = voice ?: engine.voices().firstOrNull()?.id ?: return
        engine.speak(text, id, speed, emptyList())
    }
}
