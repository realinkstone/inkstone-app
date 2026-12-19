package moe.boundless.data.tts

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import moe.boundless.core.model.tts.EngineCapabilities
import moe.boundless.core.model.tts.HyphenStyle
import moe.boundless.core.model.tts.IpaSpan
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import platform.Foundation.NSFileManager

/** Kokoro as a [PcmEngine]: Swift makes the sound with sherpa-onnx and hands it over as a file, so the app can shape it like any other. */
@OptIn(ExperimentalForeignApi::class)
internal class NeuralPcmEngine(
    private val platform: NeuralVoicePlatform,
) : PcmEngine {
    override val engineId: String = "neural"
    override val tier: TtsTier = TtsTier.High
    override val capabilities: EngineCapabilities = EngineCapabilities(supportsIpa = false, hyphen = HyphenStyle.Keep)

    override suspend fun voices(): List<VoiceInfo> {
        val d = platform.delegate ?: return emptyList()
        return NeuralPacks.all { d.isInstalled(it) }.flatMap { it.voices }
    }

    override suspend fun synthesize(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ): Pcm {
        val delegate = platform.delegate ?: return Pcm(FloatArray(0), 24_000)
        val (pack, sid) = NeuralPacks.locate(voice) ?: return Pcm(FloatArray(0), 24_000)
        return withContext(Dispatchers.Default) {
            val path = PcmFiles.tempPath()
            val rate = delegate.synthesize(text, pack, sid, voice.name, speed, path)
            val samples = if (rate > 0) PcmFiles.read(path) else FloatArray(0)
            NSFileManager.defaultManager.removeItemAtPath(path, null)
            Pcm(samples, if (rate > 0) rate else 24_000)
        }
    }
}

/** Plays shaped sound through Swift's audio engine. */
@OptIn(ExperimentalForeignApi::class)
internal class ApplePcmPlayer(
    private val platform: NeuralVoicePlatform,
) : PcmPlayer {
    override suspend fun play(
        pcm: Pcm,
        volume: Float,
    ) {
        val delegate = platform.delegate ?: return
        if (pcm.samples.isEmpty()) return
        val path = PcmFiles.tempPath()
        PcmFiles.write(pcm.samples, path)
        try {
            delegate.playFile(path, pcm.sampleRate, volume.toDouble())
            while (delegate.isPlayingFile()) delay(40)
        } catch (e: CancellationException) {
            delegate.stopFile()
            throw e
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }
}
