package moe.boundless.kmp.tts

import android.content.Context
import moe.boundless.core.model.tts.SentenceSplitter
import moe.boundless.core.model.tts.ShapingDsp
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.core.model.tts.VoiceShaping
import moe.boundless.data.tts.ListenEngines
import moe.boundless.data.tts.NeuralPacks
import moe.boundless.data.tts.Pcm
import moe.boundless.data.tts.PcmPlayer
import moe.boundless.data.tts.TtsEngine
import moe.boundless.data.tts.VoiceInfo
import moe.boundless.data.tts.VoicePack
import moe.boundless.data.tts.VoicePlayground
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module
import java.util.Locale

/** The phone's voices and the neural ones for the listen controller. */
internal class AndroidListenEngines(
    private val system: AndroidSystemVoiceEngine,
    private val neural: AndroidNeuralPcmEngine,
) : ListenEngines {
    override fun engineFor(voice: VoiceId?): TtsEngine = if (voice != null && NeuralPacks.locate(voice) != null) neural else system

    override val player: PcmPlayer = AudioTrackPcmPlayer()
}

/** The voice list and the preview of the Text to Speech page: the neural voices ahead of the phone's, the reader's language first. */
internal class AndroidVoicePlayground(
    private val system: AndroidSystemVoiceEngine,
    private val neural: AndroidNeuralVoices,
    private val pcm: AndroidNeuralPcmEngine,
) : VoicePlayground {
    private val player = AudioTrackPcmPlayer()

    override suspend fun voices(): List<VoiceInfo> {
        val mine = Locale.getDefault().language
        val packs = NeuralPacks.all { neural.isInstalled(it) }
        packs.firstOrNull { neural.isInstalled(it.id) }?.let { neural.warmUp(it.id) }
        val neuralVoices = packs.flatMap { it.voices }.sortedBy { if (it.tier == TtsTier.High) 0 else 1 }
        // A stable sort keeps the quality order the rules gave within one language.
        return (neuralVoices + system.voices()).sortedBy { if (it.language.substringBefore('-').equals(mine, ignoreCase = true)) 0 else 1 }
    }

    override suspend fun packs(): List<VoicePack> =
        NeuralPacks
            .all {
                neural.isInstalled(it)
            }.map { VoicePack(it.id, it.name, it.description, it.bytes, neural.isInstalled(it.id), it.voices.size, it.engine) }

    override suspend fun download(
        id: String,
        onProgress: (Double) -> Unit,
    ): String? {
        if (NeuralPacks.all { false }.none { it.id == id }) return "Unknown voice pack."
        return neural.download(id, onProgress)
    }

    override suspend fun remove(id: String) {
        neural.remove(id)
    }

    override suspend fun speak(
        text: String,
        voice: VoiceId?,
        speed: Double,
        shaping: VoiceShaping,
    ) {
        if (voice != null && NeuralPacks.locate(voice) != null) {
            // Sentence by sentence, so the first is heard while the rest are made; each is shaped by the reader's settings.
            val sentences = SentenceSplitter.sentences(text).filter { it.isNotBlank() }
            for (sentence in sentences.ifEmpty { listOf(text) }) {
                val raw = pcm.synthesize(sentence, voice, speed, emptyList())
                val shaped = ShapingDsp.shape(raw.samples, raw.sampleRate, shaping, applySpeed = false)
                player.play(Pcm(shaped, raw.sampleRate), 1f)
            }
            return
        }
        val id = voice ?: system.voices().firstOrNull()?.id ?: return
        system.speak(text, id, speed, emptyList())
    }
}

/** Reading aloud on Android, through the system voices. */
internal val androidTtsModule: Module =
    module {
        single { AndroidSystemVoiceEngine(androidContext() as Context) }
        single { AndroidNeuralVoices(androidContext() as Context) }
        single { AndroidNeuralPcmEngine(get()) }
        single<ListenEngines> { AndroidListenEngines(get(), get()) }
        single<VoicePlayground> { AndroidVoicePlayground(get(), get(), get()) }
    }
