package moe.boundless.kmp.player.logic

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef

/**
 * The id a saved episode goes by: `sourceId|mangaId|episodeId`, the three parts of a [ChapterRef]. A part that holds the separator
 * or the escape character is escaped, so the key always splits back into the same three parts.
 */
internal object DownloadKey {
    private const val SEPARATOR = '|'
    private const val ESCAPE = '%'

    fun of(
        sourceId: String,
        mangaId: String,
        episodeId: String,
    ): String = listOf(sourceId, mangaId, episodeId).joinToString(SEPARATOR.toString()) { escape(it) }

    fun of(episode: ChapterRef): String = of(episode.series.sourceId, episode.series.mangaId, episode.chapterId)

    /** The episode a key names, or null for a key this object did not make. */
    fun parse(key: String): ChapterRef? {
        val parts = key.split(SEPARATOR)
        if (parts.size != PARTS) return null
        val (source, manga, episode) = parts.map { unescape(it) ?: return null }
        return ChapterRef(series = SeriesRef(sourceId = source, mangaId = manga), chapterId = episode)
    }

    private fun escape(part: String): String =
        buildString {
            for (c in part) {
                when (c) {
                    ESCAPE -> append("%25")
                    SEPARATOR -> append("%7C")
                    else -> append(c)
                }
            }
        }

    private fun unescape(part: String): String? {
        val out = StringBuilder()
        var i = 0
        while (i < part.length) {
            val c = part[i]
            if (c != ESCAPE) {
                out.append(c)
                i++
                continue
            }
            val code = part.substring(i + 1, minOf(part.length, i + ESCAPE_LENGTH))
            out.append(
                when (code) {
                    "25" -> ESCAPE
                    "7C" -> SEPARATOR
                    else -> return null
                },
            )
            i += ESCAPE_LENGTH
        }
        return out.toString()
    }

    private const val PARTS = 3
    private const val ESCAPE_LENGTH = 3
}
