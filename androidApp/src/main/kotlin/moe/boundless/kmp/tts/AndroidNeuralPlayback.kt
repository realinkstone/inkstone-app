package moe.boundless.kmp.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import moe.boundless.core.model.tts.EngineCapabilities
import moe.boundless.core.model.tts.HyphenStyle
import moe.boundless.core.model.tts.IpaSpan
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.data.tts.NeuralPacks
import moe.boundless.data.tts.Pcm
import moe.boundless.data.tts.PcmEngine
import moe.boundless.data.tts.PcmPlayer
import moe.boundless.data.tts.VoiceInfo

/** The neural voices as a [PcmEngine]: the sound is made here and handed back, so the app shapes it like any other. */
internal class AndroidNeuralPcmEngine(
    private val neural: AndroidNeuralVoices,
) : PcmEngine {
    override val engineId: String = "neural"
    override val tier: TtsTier = TtsTier.High
    override val capabilities: EngineCapabilities = EngineCapabilities(supportsIpa = false, hyphen = HyphenStyle.Keep)

    override suspend fun voices(): List<VoiceInfo> = NeuralPacks.all { neural.isInstalled(it) }.flatMap { it.voices }

    override suspend fun synthesize(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ): Pcm {
        val (pack, sid) = NeuralPacks.locate(voice) ?: return Pcm(FloatArray(0), 24_000)
        return withContext(Dispatchers.Default) { neural.synthesize(text, pack, sid, voice.name, speed.toFloat()) }
    }
}

/** Plays shaped sound through an [AudioTrack] and returns when it has been heard. Cancelling stops it at once. */
internal class AudioTrackPcmPlayer : PcmPlayer {
    override suspend fun play(
        pcm: Pcm,
        volume: Float,
    ) {
        if (pcm.samples.isEmpty() || pcm.sampleRate <= 0) return
        val frames = pcm.samples.size
        val track =
            AudioTrack
                .Builder()
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                ).setAudioFormat(
                    AudioFormat
                        .Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(pcm.sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                ).setBufferSizeInBytes(frames * 4)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        try {
            track.setVolume(volume.coerceIn(0f, 1f))
            val scaled = pcm.samples
            withContext(Dispatchers.IO) { track.write(scaled, 0, frames, AudioTrack.WRITE_BLOCKING) }
            track.play()
            // A static track reports how far it has played; the sound is over when it has played every frame.
            while (track.playbackHeadPosition < frames && track.playState == AudioTrack.PLAYSTATE_PLAYING) delay(20)
        } catch (e: CancellationException) {
            runCatching { track.pause() }
            throw e
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }
}
