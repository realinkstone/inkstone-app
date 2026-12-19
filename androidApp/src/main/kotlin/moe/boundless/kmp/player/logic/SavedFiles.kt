package moe.boundless.kmp.player.logic

import java.security.MessageDigest

/** Where the extra files of a saved episode live and what they are called. Pure, so a test pins them. */
internal object SavedFiles {
    private const val NAME_CHARS = 32

    /** The folder the subtitle files of the episode [key] are kept in: a hash, since a key holds characters a path should not. */
    fun folderName(key: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(NAME_CHARS)

    /** The name of the [index]th subtitle file of an episode, in [format]. */
    fun subtitleName(
        index: Int,
        format: SubtitleFormat,
    ): String = "sub-$index.${format.extension}"

    /** The id of the download of the [index]th separate audio file of the episode [key]. */
    fun audioId(
        key: String,
        index: Int,
    ): String = "$key$AUDIO_MARK$index"

    private const val AUDIO_MARK = "#audio-"
}
