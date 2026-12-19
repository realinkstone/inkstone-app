package moe.boundless.kmp.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import moe.boundless.core.model.tts.EngineCapabilities
import moe.boundless.core.model.tts.HyphenStyle
import moe.boundless.core.model.tts.IpaSpan
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.data.tts.DirectEngine
import moe.boundless.data.tts.RawSystemVoice
import moe.boundless.data.tts.SystemVoiceRules
import moe.boundless.data.tts.VoiceGender
import moe.boundless.data.tts.VoiceInfo
import java.util.UUID
import kotlin.coroutines.resume

/**
 * The phone's own voices through `TextToSpeech`: the ones that work offline, best quality first. It speaks directly, one utterance at a
 * time, and stops at once when the caller is cancelled. The engine starts on first use and is kept.
 */
internal class AndroidSystemVoiceEngine(
    private val context: Context,
) : DirectEngine {
    override val engineId: String = ENGINE_ID
    override val tier: TtsTier = TtsTier.Basic
    override val capabilities: EngineCapabilities = EngineCapabilities(supportsIpa = false, hyphen = HyphenStyle.Keep)

    private var ready: CompletableDeferred<TextToSpeech?>? = null

    private suspend fun engine(): TextToSpeech? {
        val existing = ready
        if (existing != null) return existing.await()
        val made = CompletableDeferred<TextToSpeech?>()
        ready = made
        var tts: TextToSpeech? = null
        tts =
            TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    made.complete(tts)
                } else {
                    // An engine that failed to start (being updated, none installed yet) is asked again next time, not given up
                    // on for the life of the process.
                    tts?.shutdown()
                    if (ready === made) ready = null
                    made.complete(null)
                }
            }
        return made.await()
    }

    override suspend fun voices(): List<VoiceInfo> {
        val tts = engine() ?: return emptyList()
        val raw =
            (tts.voices ?: emptySet())
                .filter {
                    !it.isNetworkConnectionRequired &&
                        !it.features.orEmpty().contains(
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED,
                        )
                }.map { v ->
                    RawSystemVoice(
                        identifier = v.name,
                        name = prettyName(v.name, v.locale.displayName),
                        language = v.locale.toLanguageTag(),
                        quality =
                            when {
                                v.quality >= 500 -> 3
                                v.quality >= 400 -> 2
                                else -> 1
                            },
                        gender = VoiceGender.Neutral,
                    )
                }
        val named =
            SystemVoiceRules.arrange(raw).map { r ->
                val label = SystemVoiceRules.qualityLabel(r.quality)
                val short = r.name.replace("(United Kingdom)", "UK").replace("(United States)", "US")
                r to (if (label.isEmpty()) short else "$short ($label)")
            }
        // Several voices of one language and quality carry the same name; a number tells them apart.
        val seen = HashMap<String, Int>()
        val counts = named.groupingBy { it.second }.eachCount()
        return named.map { (r, name) ->
            val shown = if ((counts[name] ?: 1) > 1) "$name ${seen.merge(name, 1, Int::plus)}" else name
            VoiceInfo(
                id = VoiceId(ENGINE_ID, r.identifier),
                displayName = shown,
                language = r.language,
                gender = r.gender,
                tier = TtsTier.Basic,
            )
        }
    }

    // Android names voices like `en-us-x-sfg#male_1-local`; the language and the number say more than the code does.
    private fun prettyName(
        id: String,
        language: String,
    ): String {
        val number = Regex("""#\w*?(\d+)""").find(id)?.groupValues?.get(1)
        return if (number != null) "$language $number" else language
    }

    override suspend fun speak(
        text: String,
        voice: VoiceId,
        speed: Double,
        spans: List<IpaSpan>,
    ) {
        val tts = engine() ?: return
        tts.voices?.firstOrNull { it.name == voice.name }?.let { tts.voice = it }
        tts.setSpeechRate(speed.toFloat().coerceIn(0.5f, 3f))
        val id = UUID.randomUUID().toString()
        suspendCancellableCoroutine { continuation ->
            tts.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == id && continuation.isActive) continuation.resume(Unit)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == id && continuation.isActive) continuation.resume(Unit)
                    }

                    override fun onStop(
                        utteranceId: String?,
                        interrupted: Boolean,
                    ) {
                        if (utteranceId == id && continuation.isActive) continuation.resume(Unit)
                    }
                },
            )
            continuation.invokeOnCancellation { tts.stop() }
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS &&
                continuation.isActive
            ) {
                continuation.resume(Unit)
            }
        }
    }

    companion object {
        const val ENGINE_ID = "system"
    }
}
