package moe.boundless.data.testing

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.catalog.CatalogAlias
import moe.boundless.core.model.catalog.CatalogAliases
import moe.boundless.core.model.catalog.CatalogCopy
import moe.boundless.core.model.catalog.catalogGroupKey
import moe.boundless.core.model.catalog.catalogSortKey
import moe.boundless.data.sources.catalog.AskedName
import moe.boundless.data.sources.catalog.CatalogFeed
import moe.boundless.data.sources.catalog.CatalogFilter
import moe.boundless.data.sources.catalog.CatalogSort
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.catalog.CrawlRow

/** An in memory [CatalogStore] with the same grouping, filters and orders as the SQL one. */
public class FakeCatalogStore : CatalogStore {
    private val rows = LinkedHashMap<SeriesRef, CatalogCopy>()
    private var tick = 0L

    override var writes: Long = 0L
        private set

    /** Every page recorded, as source id and title count, in order. */
    public val recorded: MutableList<Pair<String, Int>> = mutableListOf()

    /** How many catalogue pages were read. */
    public var pageCalls: Int = 0
        private set

    public val all: List<CatalogCopy> get() = rows.values.toList()

    // The alternate titles and what was asked, as the SQL store keeps them.
    private val aliases = HashMap<String, String>()
    private val asked = HashMap<String, AskedName>()

    /** The alternate titles learned, as "kind:words" to the words of the name the database knows the work by. */
    public val learned: Map<String, String> get() = aliases.toMap()

    private fun key(
        words: String,
        novel: Boolean,
    ) = (if (novel) "1:" else "0:") + words

    private fun aliased(
        key: String,
        novel: Boolean,
    ): String {
        val words = CatalogAliases.compactOfKey(key) ?: return key
        return aliases[key(words, novel)]?.let { CatalogAliases.rename(key, it) } ?: key
    }

    override suspend fun record(
        sourceId: String,
        titles: List<SourceManga>,
        medium: SourceMedium,
        feed: CatalogFeed,
        firstPage: Boolean,
        newSince: Long?,
    ): Int {
        recorded += sourceId to titles.size
        writes += 1
        if (firstPage) {
            for ((ref, row) in rows.toList()) {
                if (ref.sourceId != sourceId) continue
                rows[ref] =
                    when (feed) {
                        CatalogFeed.Latest -> row.copy(latestRank = null)
                        CatalogFeed.Popular -> row.copy(popularRank = null)
                        CatalogFeed.Other -> row
                    }
            }
        }
        tick += 1
        var fresh = 0
        titles.distinctBy { it.mangaId }.forEachIndexed { index, title ->
            val ref = SeriesRef(sourceId, title.mangaId)
            val old = rows[ref]
            if (newSince == null || old == null || old.seenAtEpochMillis < newSince) fresh += 1
            val kind = title.medium ?: medium.takeIf { it != SourceMedium.Both } ?: old?.medium
            rows[ref] =
                CatalogCopy(
                    series = ref,
                    title = title.title,
                    image = title.image ?: old?.image,
                    headers = title.headers ?: old?.headers,
                    medium = kind,
                    chapterCount = title.chapterCount ?: old?.chapterCount,
                    status = title.status ?: old?.status,
                    contentRating = title.contentRating ?: old?.contentRating,
                    tags = title.tags.ifEmpty { old?.tags ?: emptyList() },
                    groupKey = aliased(catalogGroupKey(title.title, ref), kind == SourceMedium.Novel),
                    seenAtEpochMillis = tick,
                    latestRank = if (firstPage && feed == CatalogFeed.Latest) index else old?.latestRank,
                    popularRank = if (firstPage && feed == CatalogFeed.Popular) index else old?.popularRank,
                )
        }
        return fresh
    }

    private fun matching(filter: CatalogFilter): List<CatalogCopy> {
        val query = catalogSortKey(filter.query).takeIf { filter.query.isNotBlank() }
        return rows.values.filter { row ->
            row.series.sourceId in filter.sources &&
                (filter.medium == null || row.medium == null || row.medium == filter.medium) &&
                (query == null || catalogSortKey(row.title).contains(query)) &&
                (filter.tag.isBlank() || row.tags.any { it.equals(filter.tag, ignoreCase = true) })
        }
    }

    override suspend fun askedAbout(
        compact: String,
        novel: Boolean,
    ): AskedName? = asked[key(compact, novel)]

    override suspend fun rememberAsked(
        compact: String,
        novel: Boolean,
        found: Boolean,
    ) {
        asked[key(compact, novel)] = AskedName(found, ++tick)
    }

    override suspend fun learnAlias(
        alias: CatalogAlias,
        novel: Boolean,
    ): Boolean {
        var canonical = alias.canonical
        repeat(4) { canonical = aliases[key(canonical, novel)] ?: return@repeat }
        val from = alias.compact
        if (canonical == from || key(from, novel) in aliases) return false
        val prefix = if (novel) "1:" else "0:"
        for ((name, to) in aliases.entries.toList()) if (name.startsWith(prefix) && to == from) aliases[name] = canonical
        aliases[key(from, novel)] = canonical
        for ((ref, row) in rows.toList()) {
            val isNovel = row.medium == SourceMedium.Novel
            if (isNovel != novel) continue
            if (CatalogAliases.compactOfKey(row.groupKey) ==
                from
            ) {
                rows[ref] = row.copy(groupKey = CatalogAliases.rename(row.groupKey, canonical))
            }
        }
        writes += 1
        return true
    }

    override suspend fun count(filter: CatalogFilter): Int = matching(filter).map { it.groupKey }.distinct().size

    override suspend fun page(
        filter: CatalogFilter,
        sort: CatalogSort,
        offset: Int,
        limit: Int,
    ): List<CatalogCopy> {
        pageCalls += 1
        val groups = matching(filter).groupBy { it.groupKey }
        val order =
            when (sort) {
                CatalogSort.Latest -> {
                    compareBy<Map.Entry<String, List<CatalogCopy>>> { g -> g.value.minOf { it.latestRank ?: MISSING } }
                        .thenByDescending { g -> g.value.maxOf { it.seenAtEpochMillis } }
                        .thenBy { g -> tieHash(g.key) }
                        .thenBy { g -> g.key }
                }

                CatalogSort.Popular -> {
                    compareBy<Map.Entry<String, List<CatalogCopy>>> { g -> g.value.minOf { it.popularRank ?: MISSING } }
                        .thenByDescending { g -> g.value.size }
                        .thenByDescending { g -> g.value.maxOf { it.seenAtEpochMillis } }
                        .thenBy { g -> tieHash(g.key) }
                        .thenBy { g -> g.key }
                }

                CatalogSort.Name -> {
                    compareBy<Map.Entry<String, List<CatalogCopy>>> { g -> g.value.minOf { catalogSortKey(it.title) } }
                        .thenBy { g -> g.key }
                }

                CatalogSort.Chapters -> {
                    compareByDescending<Map.Entry<String, List<CatalogCopy>>> { g -> g.value.maxOf { it.chapterCount ?: -1 } }
                        .thenBy { g -> g.value.minOf { catalogSortKey(it.title) } }
                        .thenBy { g -> g.key }
                }
            }
        return groups.entries
            .sortedWith(order)
            .drop(offset)
            .take(limit)
            .flatMap { it.value }
    }

    override suspend fun copiesOf(
        series: SeriesRef,
        title: String,
    ): List<CatalogCopy> {
        val key = rows[series]?.groupKey ?: catalogGroupKey(title, series)
        return rows.values.filter { it.groupKey == key }
    }

    override suspend fun topTags(
        sources: Set<String>,
        limit: Int,
        medium: SourceMedium?,
    ): List<Pair<String, Int>> {
        val works = LinkedHashMap<String, MutableSet<String>>()
        val spelling = HashMap<String, String>()
        for (row in rows.values) {
            if (row.series.sourceId !in sources) continue
            if (medium != null && row.medium != null && row.medium != medium) continue
            for (tag in row.tags) {
                val folded = tag.lowercase()
                spelling.getOrPut(folded) { tag }
                works.getOrPut(folded) { HashSet() } += row.groupKey
            }
        }
        return works.entries
            .sortedWith(compareByDescending<Map.Entry<String, MutableSet<String>>> { it.value.size }.thenBy { it.key })
            .take(limit)
            .map { spelling.getValue(it.key) to it.value.size }
    }

    override suspend fun keepOnly(installed: Set<String>) {
        writes += 1
        rows.keys.removeAll { it.sourceId !in installed }
        crawl.keys.removeAll { it.first !in installed }
    }

    private val crawl = LinkedHashMap<Pair<String, String>, CrawlRow>()

    override suspend fun crawlRows(): List<CrawlRow> = crawl.values.toList()

    override suspend fun saveCrawl(row: CrawlRow) {
        crawl[row.sourceId to row.feedId] = row
    }

    override suspend fun size(): Int = rows.size

    override suspend fun clear() {
        writes += 1
        rows.clear()
        crawl.clear()
    }

    private companion object {
        const val MISSING = 1_000_000

        // The SQL store's tie hash of a group key, so equal ranks fall in the same order here.
        fun tieHash(key: String): Int = (key.first().code * 31 + key[1].code * 17 + key.length * 7 + key.last().code * 13) % 997
    }
}
