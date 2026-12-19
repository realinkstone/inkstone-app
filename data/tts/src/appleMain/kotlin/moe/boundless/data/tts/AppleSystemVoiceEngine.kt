package moe.boundless.data.tts

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.boundless.core.model.tts.EngineCapabilities
import moe.boundless.core.model.tts.HyphenStyle
import moe.boundless.core.model.tts.IpaSpan
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisIPANotationAttribute
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesisVoiceGender
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.AVSpeechUtteranceDefaultSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMaximumSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMinimumSpeechRate
import platform.Foundation.NSAttributedString
import platform.Foundation.NSMakeRange
import platform.Foundation.NSMutableAttributedString
import platform.Foundation.addAttribute
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * The Apple voices through `AVSpeechSynthesizer`: every voice the phone lists, Premium and Enhanced first, with the novelty ones
 * hidden. It speaks directly (the system gives no sound back to shape), takes IPA phonemes through the attributed string, and stops at
 * once when the caller is cancelled.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
public class AppleSystemVoiceEngine : DirectEngine {
    override val engineId: String = ENGINE_ID
    override val tier: TtsTier = TtsTier.Basic
    override val capabilities: EngineCapabilities = EngineCapabilities(supportsIpa = true, hyphen = HyphenStyle.Keep)

    // AVSpeechSynthesizer only delivers its callbacks when it is made and used on the main thread, so all of it happens there.
    private val synthesizer: AVSpeechSynthesizer by lazy { AVSpeechSynthesizer() }

    // One utterance at a time; the delegate is held here because the synthesizer keeps only a weak reference.
    private var delegate: Finisher? = null

    override suspend fun voices(): List<VoiceInfo> =
        SystemVoiceRules.arrange(rawVoices()).map { raw ->
            val label = SystemVoiceRules.qualityLabel(raw.quality)
            VoiceInfo(
                id = VoiceId(ENGINE_ID, raw.identifier),
                displayName = if (label.isEmpty()) raw.name else "${raw.name} ($label)",
                language = raw.language,
                gender = raw.gender,
                tier = TtsTier.Basic,
            )
        }

    /** The voices exactly as the system lists them, hidden ones included. */
    public fun rawVoices(): List<RawSystemVoice> =
        AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>().map { v ->
            RawSystemVoice(
                identifier = v.identifier,
                name = v.name,
                language = v.language,
                quality = v.quality.toInt(),
                gender =
                    when (v.gender) {
                        AVSpeechSynthesisVoiceGender.AVSpeechSynthesisVoiceGenderFemale -> VoiceGender.Female
                        AVSpeechSynthesisVoiceGender.AVSpeechSynthesisVoiceGenderMale -> VoiceGender.Male
                        else -> VoiceGender.Neutral
                    },
            )
        }

    override suspend fun speak(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ) {
        if (text.isBlank()) return
        withContext(Dispatchers.Main) { speakOnMain(text, voice, speed, spans) }
    }

    private suspend fun speakOnMain(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ) {
        activateAudio()
        suspendCancellableCoroutine { continuation ->
            val utterance = utteranceFor(text, spans)
            utterance.voice = AVSpeechSynthesisVoice.voiceWithIdentifier(voice.name)
            utterance.rate = rateFor(speed)
            val finisher = Finisher { if (continuation.isActive) continuation.resume(Unit) }
            delegate = finisher
            synthesizer.delegate = finisher
            continuation.invokeOnCancellation { synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate) }
            synthesizer.speakUtterance(utterance)
        }
    }

    // Speech plays through the playback category so the silent switch and a locked screen do not mute it.
    private fun activateAudio() {
        AppleAudioSession.activate()
    }

    // Phonemes go on as an attribute over the words they replace; plain text is a plain utterance.
    private fun utteranceFor(
        text: String,
        spans: List<IpaSpan>,
    ): AVSpeechUtterance {
        if (spans.isEmpty()) return AVSpeechUtterance(string = text)
        val attributed = NSMutableAttributedString()
        attributed.replaceCharactersInRange(NSMakeRange(0u, 0u), withString = text)
        for (span in spans) {
            val length = (span.end - span.start).coerceAtLeast(0)
            if (span.start < 0 || span.start + length > text.length || length == 0) continue
            attributed.addAttribute(AVSpeechSynthesisIPANotationAttribute, span.ipa, NSMakeRange(span.start.toULong(), length.toULong()))
        }
        return AVSpeechUtterance(attributedString = attributed)
    }

    // 1 is the system's own pace; faster and slower move the rate on its 0 to 1 scale, which is not linear, so this is close and not exact.
    private fun rateFor(speed: Double): Float {
        val default = AVSpeechUtteranceDefaultSpeechRate
        val max = AVSpeechUtteranceMaximumSpeechRate
        val min = AVSpeechUtteranceMinimumSpeechRate
        val rate = if (speed >= 1.0) default + (speed - 1.0).toFloat() * (max - default) / 2f else default * speed.toFloat()
        return rate.coerceIn(min, max)
    }

    private class Finisher(
        private val done: () -> Unit,
    ) : NSObject(),
        AVSpeechSynthesizerDelegateProtocol {
        @ObjCSignatureOverride
        override fun speechSynthesizer(
            synthesizer: AVSpeechSynthesizer,
            didFinishSpeechUtterance: AVSpeechUtterance,
        ) = done()

        @ObjCSignatureOverride
        override fun speechSynthesizer(
            synthesizer: AVSpeechSynthesizer,
            didCancelSpeechUtterance: AVSpeechUtterance,
        ) = done()
    }

    /** The engine's id in a [VoiceId]. */
    public companion object {
        public const val ENGINE_ID: String = "system"
    }
}

/**
 * What the Apple app does before it speaks: on iPhone and iPad Swift sets the playback audio session, which Kotlin cannot name on the Mac
 * (there is no audio session there), so the call goes out through this hook and does nothing until Swift fills it.
 */
public object AppleAudioSession {
    public var activate: () -> Unit = {}
}
