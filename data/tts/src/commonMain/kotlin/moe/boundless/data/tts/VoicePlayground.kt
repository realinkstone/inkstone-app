package moe.boundless.data.tts

import moe.boundless.core.model.tts.VoiceId

/** A downloadable group of voices, such as Kokoro. */
public data class VoicePack(
    val id: String,
    val name: String,
    val description: String,
    val bytes: Long,
    val installed: Boolean,
    val voiceCount: Int = 0,
    /** The engine id of the pack, which groups Piper's many packs together. */
    val engine: String = "",
)

/** What the settings page needs from the engines: the voices to list and a way to hear one. A platform without engines yet lists none. */
public interface VoicePlayground {
    /** The voices to offer, the reader's own language first and the best quality first. */
    public suspend fun voices(): List<VoiceInfo>

    /** The downloadable voice packs and whether each is on the device. Empty for a platform with none. */
    public suspend fun packs(): List<VoicePack> = emptyList()

    /** Downloads pack [id], reporting 0 to 1 through [onProgress]. Returns null on success or a message on failure. */
    public suspend fun download(
        id: String,
        onProgress: (Double) -> Unit,
    ): String? = "This voice pack is not available here."

    /** Deletes the files of pack [id]. */
    public suspend fun remove(id: String) {}

    /** Says [text] in [voice] at [speed] times and returns when it ends. Cancelling the caller stops it. */
    public suspend fun speak(
        text: String,
        voice: VoiceId?,
        speed: Double,
        shaping: moe.boundless.core.model.tts.VoiceShaping,
    )
}

/** The playground of a platform that has no engine yet. */
public object NoVoicePlayground : VoicePlayground {
    override suspend fun voices(): List<VoiceInfo> = emptyList()

    override suspend fun speak(
        text: String,
        voice: VoiceId?,
        speed: Double,
        shaping: moe.boundless.core.model.tts.VoiceShaping,
    ): Unit = Unit
}
