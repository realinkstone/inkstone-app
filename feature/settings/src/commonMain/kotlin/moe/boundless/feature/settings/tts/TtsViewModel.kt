package moe.boundless.feature.settings.tts

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.tts.PinyinRespeller
import moe.boundless.core.model.tts.PronunciationEntry
import moe.boundless.core.model.tts.ShapingPresets
import moe.boundless.core.model.tts.TtsSettings
import moe.boundless.core.model.tts.VoiceId
import moe.boundless.core.preferences.reader.PronunciationDictionary
import moe.boundless.core.preferences.reader.TtsSettingsStore
import moe.boundless.data.tts.SystemVoiceRules
import moe.boundless.data.tts.VoiceInfo
import moe.boundless.data.tts.VoicePlayground

/**
 * State holder of the Text to Speech page: the stored settings, the voices the engines list with a way to hear each, the
 * shaping presets and the pronunciation dictionary. A change is written at once and the page follows the store.
 */
public class TtsViewModel internal constructor(
    private val store: TtsSettingsStore,
    private val dictionary: PronunciationDictionary,
    private val playground: VoicePlayground,
) : ScreenViewModel<TtsUiState, TtsEvent>() {
    private val mutableState = MutableStateFlow(TtsUiState(presets = ShapingPresets.all))
    override val state: StateFlow<TtsUiState> = mutableState.asStateFlow()

    private var voiceList: List<VoiceInfo> = emptyList()
    private var sound: Job? = null
    private var playingKey: String? = null

    init {
        viewModelScope.launch {
            store.settings.collect { settings ->
                mutableState.update { it.copy(isLoaded = true, settings = settings, presetId = presetOf(settings)).withRows() }
            }
        }
        viewModelScope.launch { dictionary.entries.collect { words -> mutableState.update { it.copy(words = words) } } }
        viewModelScope.launch { reloadVoices() }
    }

    private suspend fun reloadVoices() {
        voiceList = runCatching { playground.voices() }.getOrDefault(emptyList())
        val packs = runCatching { playground.packs() }.getOrDefault(emptyList())
        mutableState.update { state ->
            val rows =
                packs.map { p ->
                    val old = state.packs.firstOrNull { it.id == p.id }
                    PackRow(
                        p.id,
                        p.name,
                        p.description,
                        p.bytes,
                        p.installed,
                        old?.downloading == true,
                        old?.progress ?: 0.0,
                        null,
                        p.voiceCount,
                        engineName(p.engine),
                    )
                }
            state.copy(voicesLoaded = true, packs = rows).withRows()
        }
    }

    private fun downloadPack(id: String) {
        if (mutableState.value.packs
                .firstOrNull { it.id == id }
                ?.downloading == true
        ) {
            return
        }
        patchPack(id) { it.copy(downloading = true, progress = 0.0, error = null) }
        viewModelScope.launch {
            val error =
                runCatching {
                    playground.download(
                        id,
                    ) { fraction -> patchPack(id) { it.copy(progress = fraction) } }
                }.getOrElse { it.message }
            reloadVoices()
            patchPack(id) { it.copy(downloading = false, error = error) }
        }
    }

    private fun patchPack(
        id: String,
        change: (PackRow) -> PackRow,
    ) {
        mutableState.update { s -> s.copy(packs = s.packs.map { if (it.id == id) change(it) else it }) }
    }

    private fun presetOf(settings: TtsSettings): String? = ShapingPresets.all.firstOrNull { it.shaping == settings.shaping.clamped() }?.id

    private fun TtsUiState.withRows(): TtsUiState =
        copy(
            voices =
                voiceList.filter { it.installed }.map { v ->
                    VoiceRow(
                        key = v.id.key,
                        name = v.displayName,
                        language = v.language,
                        tier = tierOf(v),
                        builtIn = v.tier == moe.boundless.core.model.tts.TtsTier.Basic,
                        engine = engineLabel(v),
                        gender = genderLabel(v),
                        selected = settings.narrationVoice == v.id,
                        previewing = playingKey == v.id.key,
                    )
                },
        )

    private fun engineLabel(voice: VoiceInfo): String =
        if (voice.tier == moe.boundless.core.model.tts.TtsTier.Basic) "" else engineName(voice.id.engine)

    private fun engineName(engine: String): String =
        when {
            engine.startsWith("pocket") -> "Pocket TTS"
            engine.startsWith("supertonic") -> "Supertonic"
            else -> engine.replaceFirstChar { it.uppercase() }
        }

    private fun genderLabel(voice: VoiceInfo): String =
        when (voice.gender) {
            moe.boundless.data.tts.VoiceGender.Female -> "Female"
            moe.boundless.data.tts.VoiceGender.Male -> "Male"
            else -> ""
        }

    // A neural voice is High; the phone's own voices carry their Premium or Enhanced label in the display name, else they are Basic.
    private fun tierOf(voice: VoiceInfo): String =
        when {
            voice.tier == moe.boundless.core.model.tts.TtsTier.High -> "High"
            voice.tier == moe.boundless.core.model.tts.TtsTier.Standard -> "Standard"
            voice.displayName.contains(SystemVoiceRules.qualityLabel(3)) -> "Premium"
            voice.displayName.contains(SystemVoiceRules.qualityLabel(2)) -> "Enhanced"
            else -> "Basic"
        }

    override fun onEvent(event: TtsEvent) {
        when (event) {
            is TtsEvent.SetNarration -> {
                edit { it.copy(narrationVoice = VoiceId.parse(event.key)) }
            }

            is TtsEvent.SetDialogue -> {
                edit { it.copy(dialogueVoice = VoiceId.parse(event.key)) }
            }

            is TtsEvent.SetSpeed -> {
                shape { it.copy(speed = event.value) }
            }

            is TtsEvent.SetDepth -> {
                shape { it.copy(depthSemitones = event.value) }
            }

            is TtsEvent.SetWarmth -> {
                shape { it.copy(warmthDb = event.value) }
            }

            is TtsEvent.SetPresence -> {
                shape { it.copy(presenceDb = event.value) }
            }

            is TtsEvent.SetBrightness -> {
                shape { it.copy(brightnessDb = event.value) }
            }

            is TtsEvent.SetRoom -> {
                shape { it.copy(roomPercent = event.percent) }
            }

            is TtsEvent.SetPace -> {
                shape { it.copy(paceVariancePercent = event.percent) }
            }

            is TtsEvent.SetDynamics -> {
                shape { it.copy(dynamics = event.value) }
            }

            is TtsEvent.ApplyPreset -> {
                ShapingPresets.all.firstOrNull { it.id == event.id }?.let { p -> edit { it.copy(shaping = p.shaping) } }
            }

            is TtsEvent.SetPause -> {
                edit { s ->
                    val p = s.pauses
                    s.copy(
                        pauses =
                            when (event.kind) {
                                PauseKind.Comma -> p.copy(commaMs = event.ms)
                                PauseKind.Sentence -> p.copy(sentenceMs = event.ms)
                                PauseKind.Paragraph -> p.copy(paragraphMs = event.ms)
                                PauseKind.Scene -> p.copy(sceneBreakMs = event.ms)
                                PauseKind.Title -> p.copy(titleMs = event.ms)
                                PauseKind.Ellipsis -> p.copy(ellipsisMs = event.ms)
                                PauseKind.Dash -> p.copy(dashMs = event.ms)
                            }.clamped(),
                    )
                }
            }

            is TtsEvent.SetSkip -> {
                edit { s ->
                    val k = s.skip
                    s.copy(
                        skip =
                            when (event.kind) {
                                SkipKind.AuthorNotes -> k.copy(authorNotes = event.on)
                                SkipKind.Links -> k.copy(links = event.on)
                                SkipKind.Headings -> k.copy(headings = event.on)
                                SkipKind.Brackets -> k.copy(brackets = event.on)
                            },
                    )
                }
            }

            is TtsEvent.SetAutoAdvance -> {
                edit { it.copy(autoAdvance = event.on) }
            }

            is TtsEvent.Preview -> {
                play(event.key, "Hello. This is how I sound when I read your chapters aloud.")
            }

            TtsEvent.Sample -> {
                play(
                    mutableState.value.settings.narrationVoice
                        ?.key,
                    "Chapter one. The rain had not stopped for three days.",
                )
            }

            TtsEvent.StopSound -> {
                stopSound()
            }

            is TtsEvent.DownloadPack -> {
                downloadPack(event.id)
            }

            is TtsEvent.RemovePack -> {
                viewModelScope.launch {
                    playground.remove(event.id)
                    reloadVoices()
                }
            }

            is TtsEvent.Suggest -> {
                mutableState.update { it.copy(suggestion = PinyinRespeller.suggest(event.word)) }
            }

            is TtsEvent.AddWord -> {
                val match = event.match.trim()
                val say = event.say.trim()
                if (match.isNotEmpty() && say.isNotEmpty()) {
                    viewModelScope.launch { dictionary.upsert(PronunciationEntry(id = "w-${match.lowercase()}", match = match, say = say)) }
                    mutableState.update { it.copy(suggestion = null) }
                }
            }

            is TtsEvent.SetVocalSounds -> {
                edit { it.copy(vocalSounds = event.on) }
            }

            is TtsEvent.AddCharacter -> {
                val name = event.name.trim()
                if (name.isNotEmpty()) {
                    edit { s ->
                        if (s.characters.any { it.name.equals(name, true) }) {
                            s
                        } else {
                            s.copy(
                                characters =
                                    s.characters +
                                        moe.boundless.core.model.tts
                                            .CharacterVoice(name),
                            )
                        }
                    }
                }
            }

            is TtsEvent.SetCharacterVoice -> {
                edit { s ->
                    s.copy(characters = s.characters.map { if (it.name == event.name) it.copy(voice = VoiceId.parse(event.key)) else it })
                }
            }

            is TtsEvent.RemoveCharacter -> {
                edit { s -> s.copy(characters = s.characters.filterNot { it.name == event.name }) }
            }

            is TtsEvent.RemoveWord -> {
                viewModelScope.launch { dictionary.remove(event.id) }
            }
        }
    }

    private fun edit(change: (TtsSettings) -> TtsSettings) {
        viewModelScope.launch { store.update(change) }
    }

    private fun shape(change: (moe.boundless.core.model.tts.VoiceShaping) -> moe.boundless.core.model.tts.VoiceShaping) {
        edit { it.copy(shaping = change(it.shaping).clamped()) }
    }

    private fun stopSound() {
        sound?.cancel()
        sound = null
        playingKey = null
        mutableState.update { it.copy(sampling = false).withRows() }
    }

    private fun play(
        key: String?,
        text: String,
    ) {
        stopSound()
        playingKey = key
        mutableState.update { it.copy(sampling = true).withRows() }
        val shaping = mutableState.value.settings.shaping
        val speed = shaping.speed
        sound =
            viewModelScope.launch {
                try {
                    playground.speak(text, VoiceId.parse(key), speed, shaping)
                } catch (e: CancellationException) {
                    // Stopped or replaced: the next sample owns the state now, so a late wake up must not clear it.
                    throw e
                } catch (_: Exception) {
                    // A voice that cannot speak ends the sample.
                }
                playingKey = null
                mutableState.update { it.copy(sampling = false).withRows() }
            }
    }
}
