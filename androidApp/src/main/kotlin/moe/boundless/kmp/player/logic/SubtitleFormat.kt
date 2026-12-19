package moe.boundless.kmp.player.logic

import androidx.media3.common.MimeTypes

/** The text subtitle formats a source or a viewer supplies. ExoPlayer reads all of them; `.ass` and `.ssa` are one type to it. */
internal enum class SubtitleFormat(
    val mimeType: String,
    val extension: String,
    private val extensions: Set<String> = setOf(extension),
) {
    WebVtt(MimeTypes.TEXT_VTT, "vtt"),
    SubRip(MimeTypes.APPLICATION_SUBRIP, "srt"),
    Ssa(MimeTypes.TEXT_SSA, "ass", setOf("ass", "ssa")),
    ;

    companion object {
        private val ARROW_WITH_COMMA = Regex("""\d{1,2}:\d{2}:\d{2},\d{3}\s*-->""")

        /**
         * The format of a file, from the start of its [text] when it is known and from [name] (a file name or an address) when it
         * is not. The text wins: a file named .srt that starts with WEBVTT is WebVTT. Null when neither says; a caller then
         * assumes WebVTT, which also reads a file of timed lines with periods.
         */
        fun detect(
            name: String?,
            text: String?,
        ): SubtitleFormat? {
            val head = text?.removePrefix("﻿")?.trimStart()
            if (head != null) {
                if (head.startsWith("WEBVTT")) return WebVtt
                if (head.startsWith("[Script Info]", ignoreCase = true)) return Ssa
                if (ARROW_WITH_COMMA.containsMatchIn(head.take(SNIFF_LIMIT))) return SubRip
            }
            return fromName(name)
        }

        /** The format a name or an address ends in, ignoring a query string or a fragment. */
        fun fromName(name: String?): SubtitleFormat? {
            val clean = name?.substringBefore('#')?.substringBefore('?')?.lowercase() ?: return null
            return entries.firstOrNull { format -> format.extensions.any { clean.endsWith(".$it") } }
        }

        /** The format a source declares for a track (`vtt`, `srt`, `ass` or `ssa`), or null for anything else: the address decides then. */
        fun fromDeclared(format: String?): SubtitleFormat? {
            val declared = format?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { declared in it.extensions }
        }

        /** True for a name the file picker may offer as a subtitle. */
        fun isSubtitleName(name: String?): Boolean = fromName(name) != null

        private const val SNIFF_LIMIT = 400
    }
}
