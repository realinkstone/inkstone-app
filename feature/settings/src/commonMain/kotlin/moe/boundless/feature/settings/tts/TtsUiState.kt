package moe.boundless.feature.settings.tts

import moe.boundless.core.model.tts.Dynamics
import moe.boundless.core.model.tts.PronunciationEntry
import moe.boundless.core.model.tts.ShapingPreset
import moe.boundless.core.model.tts.TtsSettings

/** A voice on the Voices page. */
public data class VoiceRow(
    val key: String,
    val name: String,
    val language: String,
    /** The group the voice belongs to: High, Premium, Enhanced or Basic. */
    val tier: String,
    /** True for the voices the phone itself makes: they are the robotic ones next to the neural voices. */
    val builtIn: Boolean,
    /** The engine that speaks it, such as Kokoro or Piper; empty for the phone's own voices. */
    val engine: String = "",
    /** Female, Male or empty when the voice does not say. */
    val gender: String = "",
    val selected: Boolean,
    val previewing: Boolean,
)

/** A downloadable voice pack on the Voices page. [progress] is 0 to 1 while [downloading]. */
public data class PackRow(
    val id: String,
    val name: String,
    val summary: String,
    val bytes: Long,
    val installed: Boolean,
    val downloading: Boolean,
    val progress: Double,
    val error: String?,
    val voiceCount: Int = 0,
    /** The label of the engine the pack belongs to, the same text a voice of it carries. */
    val engine: String = "",
)

/** Everything the Text to Speech page shows. */
public data class TtsUiState(
    val isLoaded: Boolean = false,
    val settings: TtsSettings = TtsSettings(),
    val voices: List<VoiceRow> = emptyList(),
    val voicesLoaded: Boolean = false,
    val presets: List<ShapingPreset> = emptyList(),
    /** The preset whose values match the settings now, or null for a custom mix. */
    val presetId: String? = null,
    val words: List<PronunciationEntry> = emptyList(),
    /** A respelling suggested for the word being added, or null. */
    val suggestion: String? = null,
    val sampling: Boolean = false,
    val packs: List<PackRow> = emptyList(),
)

/** The pauses the page edits. */
public enum class PauseKind { Comma, Sentence, Paragraph, Scene, Title, Ellipsis, Dash }

/** The skip switches the page edits. */
public enum class SkipKind { AuthorNotes, Links, Headings, Brackets }

/** What the reader can do on the Text to Speech page. */
public sealed interface TtsEvent {
    public data class SetNarration(
        val key: String?,
    ) : TtsEvent

    public data class SetDialogue(
        val key: String?,
    ) : TtsEvent

    public data class Preview(
        val key: String,
    ) : TtsEvent

    public data object Sample : TtsEvent

    public data object StopSound : TtsEvent

    public data class DownloadPack(
        val id: String,
    ) : TtsEvent

    public data class RemovePack(
        val id: String,
    ) : TtsEvent

    public data class SetSpeed(
        val value: Double,
    ) : TtsEvent

    public data class SetDepth(
        val value: Double,
    ) : TtsEvent

    public data class SetWarmth(
        val value: Double,
    ) : TtsEvent

    public data class SetPresence(
        val value: Double,
    ) : TtsEvent

    public data class SetBrightness(
        val value: Double,
    ) : TtsEvent

    public data class SetRoom(
        val percent: Int,
    ) : TtsEvent

    public data class SetPace(
        val percent: Int,
    ) : TtsEvent

    public data class SetDynamics(
        val value: Dynamics,
    ) : TtsEvent

    public data class ApplyPreset(
        val id: String,
    ) : TtsEvent

    public data class SetPause(
        val kind: PauseKind,
        val ms: Int,
    ) : TtsEvent

    public data class SetSkip(
        val kind: SkipKind,
        val on: Boolean,
    ) : TtsEvent

    public data class SetAutoAdvance(
        val on: Boolean,
    ) : TtsEvent

    public data class Suggest(
        val word: String,
    ) : TtsEvent

    public data class AddWord(
        val match: String,
        val say: String,
    ) : TtsEvent

    public data class SetVocalSounds(
        val on: Boolean,
    ) : TtsEvent

    public data class AddCharacter(
        val name: String,
    ) : TtsEvent

    public data class SetCharacterVoice(
        val name: String,
        val key: String?,
    ) : TtsEvent

    public data class RemoveCharacter(
        val name: String,
    ) : TtsEvent

    public data class RemoveWord(
        val id: String,
    ) : TtsEvent
}
