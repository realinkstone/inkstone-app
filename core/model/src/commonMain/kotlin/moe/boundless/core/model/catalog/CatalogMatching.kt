package moe.boundless.core.model.catalog

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.duplicates.MIN_BOOK_TITLE_LENGTH
import moe.boundless.core.model.library.duplicates.normalizeTitle

/**
 * The key two titles share exactly when [moe.boundless.core.model.library.duplicates.sameBook] calls them one book, so the merged
 * catalogue groups with a plain GROUP BY. A title too short to match gets a key of its own and never merges.
 */
public fun catalogGroupKey(
    title: String,
    series: SeriesRef,
): String {
    val name = normalizeTitle(title)
    if (name.isEmpty || codePoints(name.compact) < MIN_BOOK_TITLE_LENGTH) return "solo:${series.sourceId}:${series.mangaId}"
    val sequel = name.sequel ?: 1
    val numbers = name.numbers.joinToString(",")
    val editions = name.editions.sorted().joinToString(",")
    val novel = if (name.novelTag) "n" else ""
    return "${name.compact}|$sequel|$numbers|$editions|$novel"
}

/** The folded title used for A to Z. */
public fun catalogSortKey(title: String): String = normalizeTitle(title).key.ifEmpty { title.lowercase() }

private fun codePoints(text: String): Int {
    var count = 0
    var index = 0
    while (index < text.length) {
        index += if (text[index].isHighSurrogate() && index + 1 < text.length) 2 else 1
        count++
    }
    return count
}

/** One source's copy of a title, as the catalogue stores it. */
public data class CatalogCopy(
    val series: SeriesRef,
    val title: String,
    val image: String?,
    val headers: Map<String, String>?,
    /** Comics or Novel; null when the source holds both and the title did not say. */
    val medium: SourceMedium?,
    val chapterCount: Int?,
    val status: String?,
    val contentRating: ContentRating?,
    val tags: List<String>,
    val groupKey: String,
    val seenAtEpochMillis: Long,
    /** Place in the source's latest feed when last fetched, 0 first. */
    val latestRank: Int? = null,
    /** Place in the source's lead feed when last fetched, 0 first. */
    val popularRank: Int? = null,
)

/** One work in the merged catalogue: the copy shown, and every source that holds it. */
public data class CatalogEntry(
    val groupKey: String,
    /** The copy whose cover, title and kind are shown. */
    val face: CatalogCopy,
    /** Every copy, [face] first, then in source order. */
    val copies: List<CatalogCopy>,
    /** The same name also stands as the other kind (a comic next to its novel), kept as its own entry, so the card says which it is. */
    val otherKind: Boolean = false,
) {
    /** The largest chapter count any copy gave, or null when none did. */
    public val chapterCount: Int? get() = copies.mapNotNull { it.chapterCount }.maxOrNull()

    /** A key unique per entry: a group split into a comic and a novel gives two. */
    public val id: String get() = "${face.series.sourceId}:${face.series.mangaId}"

    public val sourceCount: Int get() = copies.distinctBy { it.series.sourceId }.size
}

/** Turns stored copies into entries: one per work, a comic and a novel of the same name apart. */
public object CatalogFolding {
    /**
     * Groups [copies] by [CatalogCopy.groupKey]. [sourceOrder] is the reader's order of sources (unknown ones last); [saved] holds
     * `sourceId:mangaId` keys of titles in the library, whose copy is preferred as the face. Groups keep the order of their first
     * copy in [copies], so a caller that sorted the copies gets entries in that order.
     */
    public fun fold(
        copies: List<CatalogCopy>,
        sourceOrder: List<String>,
        saved: Set<String> = emptySet(),
    ): List<CatalogEntry> {
        val rank = HashMap<String, Int>(sourceOrder.size)
        sourceOrder.forEachIndexed { index, id -> if (id !in rank) rank[id] = index }
        val byKey = LinkedHashMap<String, MutableList<CatalogCopy>>()
        for (copy in copies) byKey.getOrPut(copy.groupKey) { ArrayList(2) } += copy
        val entries = ArrayList<CatalogEntry>(byKey.size)
        for ((key, group) in byKey) {
            val parts = splitByKind(group.distinctBy { it.series })
            for (part in parts) entries += entry(key, part, rank, saved, otherKind = parts.size > 1)
        }
        return entries
    }

    // A comic and a novel of one name are two works. A copy that does not say joins the larger side.
    private fun splitByKind(group: List<CatalogCopy>): List<List<CatalogCopy>> {
        val comics = group.filter { it.medium == SourceMedium.Comics }
        val novels = group.filter { it.medium == SourceMedium.Novel }
        if (comics.isEmpty() || novels.isEmpty()) return listOf(group)
        val unknown = group.filter { it.medium != SourceMedium.Comics && it.medium != SourceMedium.Novel }
        return if (comics.size >= novels.size) listOf(comics + unknown, novels) else listOf(comics, novels + unknown)
    }

    private fun entry(
        key: String,
        group: List<CatalogCopy>,
        rank: Map<String, Int>,
        saved: Set<String>,
        otherKind: Boolean,
    ): CatalogEntry {
        val ordered =
            group.sortedWith(
                compareBy<CatalogCopy> { if ("${it.series.sourceId}:${it.series.mangaId}" in saved) 0 else 1 }
                    .thenBy { rank[it.series.sourceId] ?: Int.MAX_VALUE }
                    .thenBy { it.series.sourceId }
                    .thenBy { it.series.mangaId },
            )
        return CatalogEntry(groupKey = key, face = ordered.first(), copies = ordered, otherKind = otherKind)
    }
}
