package moe.boundless.core.model.tracking

/**
 * The words trackers use for what a title is, read the one way: AniList says `NOVEL`, MyAnimeList `light_novel`, Kitsu `NOVEL`,
 * MangaUpdates `Novel`, Bangumi `小说`. A novel can then be matched with results of its own kind.
 */
public object TrackFormats {
    /**
     * [raw] as a label to show: `light_novel` is Light Novel, `ONE_SHOT` is One-shot, Bangumi's 小说 is Novel and 漫画 is Manga. Null when
     * blank or unknown.
     */
    public fun label(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        when (text) {
            "小说", "小說", "轻小说" -> return "Novel"
            "漫画", "漫畫" -> return "Manga"
        }
        val words =
            text
                .lowercase()
                .replace('_', ' ')
                .replace('-', ' ')
                .trim()
        return when (words) {
            "unknown" -> null
            "oel" -> "OEL"
            "one shot", "oneshot" -> "One-shot"
            else -> words.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        }
    }

    /** Whether a result's [format] names a novel: a light novel, a web novel or Bangumi's 小说. A missing format is not. */
    public fun isNovel(format: String?): Boolean {
        val text = format?.lowercase() ?: return false
        return "novel" in text || "ranobe" in text || "小说" in text || "小說" in text
    }

    /** [results] with the ones of the title's own kind first, each group keeping the order the tracker gave. */
    public fun ordered(
        results: List<TrackSearchResult>,
        novel: Boolean,
    ): List<TrackSearchResult> {
        val (own, other) = results.partition { isNovel(it.format) == novel }
        return own + other
    }
}
