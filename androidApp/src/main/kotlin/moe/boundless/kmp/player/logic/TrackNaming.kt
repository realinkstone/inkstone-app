package moe.boundless.kmp.player.logic

import java.util.Locale

/** The names of the audio and subtitle tracks in the list, from what the stream says about each. */
internal object TrackNaming {
    /**
     * A row title: the stream's own label when it has one, else the language written out, else "Track N". An audio track with more
     * than two channels says so (5.1, 7.1), and a label that already holds the language is not given it twice.
     */
    fun title(
        label: String?,
        language: String?,
        channels: Int,
        index: Int,
        fallback: (Int) -> String,
    ): String {
        val languageName = languageName(language)
        val base =
            when {
                !label.isNullOrBlank() && languageName != null &&
                    !label.contains(
                        languageName,
                        ignoreCase = true,
                    )
                -> "${label.trim()} ($languageName)"

                !label.isNullOrBlank() -> label.trim()

                languageName != null -> languageName

                else -> fallback(index + 1)
            }
        val layout = channelLayout(channels)
        return if (layout != null) "$base, $layout" else base
    }

    /** "5.1" for six channels, "7.1" for eight, null for mono, stereo and anything unknown. */
    fun channelLayout(channels: Int): String? =
        when (channels) {
            SIX_CHANNELS -> "5.1"
            EIGHT_CHANNELS -> "7.1"
            else -> null
        }

    /** The language written out in the app's language, or null for none, "und" and a code Java does not know. */
    fun languageName(code: String?): String? {
        if (code.isNullOrBlank() || code == "und" || code == "zxx") return null
        val locale = Locale.forLanguageTag(code)
        val name = locale.getDisplayLanguage(Locale.getDefault())
        return name
            .takeIf {
                it.isNotBlank() &&
                    !it.equals(
                        code,
                        ignoreCase = true,
                    )
            }?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    private const val SIX_CHANNELS = 6
    private const val EIGHT_CHANNELS = 8
}
