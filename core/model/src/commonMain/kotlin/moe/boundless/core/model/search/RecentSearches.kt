package moe.boundless.core.model.search

/**
 * The queries the Search tab ran, newest first, as plain list rules (the Flutter `SearchHistoryStore`). Device local: a backup
 * or a snapshot never carries them.
 */
public object RecentSearches {
    /** The most queries kept. */
    public const val MAX: Int = 16

    /**
     * [recent] with [query] put first, dropping an earlier copy that differs only in case and the oldest query past [MAX]. A blank
     * query changes nothing, and so does the newest entry typed again exactly. With [typing], a newest entry that [query] merely
     * extends is replaced by it, so a word typed slowly leaves one entry and not one per pause.
     */
    public fun remember(
        recent: List<String>,
        query: String,
        typing: Boolean = false,
    ): List<String> {
        val text = query.trim()
        if (text.isEmpty()) return recent
        val newest = recent.firstOrNull()
        if (newest == text) return recent
        val lower = text.lowercase()
        val kept = if (typing && newest != null && lower.startsWith(newest.lowercase())) recent.drop(1) else recent
        return (listOf(text) + kept.filter { it.lowercase() != lower }).take(MAX)
    }

    /** [recent] without [query]. */
    public fun remove(
        recent: List<String>,
        query: String,
    ): List<String> = recent.filter { it != query }

    /** Stored text read back as a list: trimmed, blanks and copies that differ only in case dropped, cut to [MAX]. */
    public fun normalized(stored: List<String>?): List<String> {
        val seen = HashSet<String>()
        val result = ArrayList<String>(MAX)
        for (entry in stored.orEmpty()) {
            val text = entry.trim()
            if (text.isEmpty() || !seen.add(text.lowercase())) continue
            result.add(text)
            if (result.size == MAX) break
        }
        return result
    }
}
