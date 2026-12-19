package moe.boundless.data.sources.catalog

import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import migrations.CatalogTitleEntity
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.catalog.CatalogAlias
import moe.boundless.core.model.catalog.CatalogAliases
import moe.boundless.core.model.catalog.CatalogCopy
import moe.boundless.core.model.catalog.catalogGroupKey
import moe.boundless.core.model.catalog.catalogSortKey
import kotlin.time.Clock

/** Which feed a page came from, so its place is kept for the Latest and Popular rows. */
public enum class CatalogFeed { Latest, Popular, Other }

/**
 * Where the crawl of one feed of a source stands. [feedId] is the feed id, with a medium suffix for a source that holds both kinds,
 * or [FIRST_PAGES] for the first pages of its latest and lead feeds. Times are epoch milliseconds, 0 for never.
 */
public data class CrawlRow(
    val sourceId: String,
    val feedId: String,
    /** The paging state the next page is asked with, null before the first page. */
    val cursor: String? = null,
    val pages: Int = 0,
    val exhausted: Boolean = false,
    val passStartedAt: Long = 0,
    val lastPageAt: Long = 0,
    val failures: Int = 0,
    val retryAt: Long = 0,
) {
    public companion object {
        public const val FIRST_PAGES: String = "@first"
    }
}

/** That a name was asked of the title databases: whether one knew it, and when (epoch milliseconds). */
public data class AskedName(
    val found: Boolean,
    val askedAt: Long,
)

/** The order of a catalogue page. */
public enum class CatalogSort { Latest, Popular, Name, Chapters }

/** What a catalogue page is asked for. Blank [query] and [tag] filter nothing; a null [medium] is every kind. */
public data class CatalogFilter(
    val sources: Set<String>,
    val medium: SourceMedium? = null,
    val query: String = "",
    val tag: String = "",
)

/**
 * The merged catalogue's store (docs/design/merged-catalogue.md): every title a source page or a search returned, grouped by
 * `catalogGroupKey`. A cache: a failure is logged and reads as empty, never an error on screen.
 */
public interface CatalogStore {
    /** Counts every change to the held titles, so a reader can tell that nothing was written since it last looked. */
    public val writes: Long

    /**
     * Keeps the titles of one page of [sourceId]. [medium] is the source's own kind, used when a title does not say. A first
     * page ([firstPage]) of [feed] Latest or Popular replaces the places that feed held. Answers how many titles of the page were
     * not seen at or after [newSince] (all of them when it is null): what a crawl uses to tell a page of nothing new.
     */
    public suspend fun record(
        sourceId: String,
        titles: List<SourceManga>,
        medium: SourceMedium,
        feed: CatalogFeed = CatalogFeed.Other,
        firstPage: Boolean = false,
        newSince: Long? = null,
    ): Int

    /** How many works match [filter]. */
    public suspend fun count(filter: CatalogFilter): Int

    /** The copies of the works of one page, in page order; the caller folds them into entries. */
    public suspend fun page(
        filter: CatalogFilter,
        sort: CatalogSort,
        offset: Int,
        limit: Int,
    ): List<CatalogCopy>

    /** Every copy of the work [series] belongs to, itself included, or just the given title when it was never seen. */
    public suspend fun copiesOf(
        series: SeriesRef,
        title: String,
    ): List<CatalogCopy>

    /** Tags by how many works of [sources] carry them, most first, at most [limit]. Case is folded; the first spelling seen wins. */
    public suspend fun topTags(
        sources: Set<String>,
        limit: Int,
        medium: SourceMedium? = null,
    ): List<Pair<String, Int>>

    /** Drops the titles, tags and crawl state sources outside [installed] left. */
    public suspend fun keepOnly(installed: Set<String>)

    /** Whether the name with these folded words was asked of the title databases, or null when it never was. */
    public suspend fun askedAbout(
        compact: String,
        novel: Boolean,
    ): AskedName?

    /** Keeps that the name was asked, and whether a database knew it. */
    public suspend fun rememberAsked(
        compact: String,
        novel: Boolean,
        found: Boolean,
    )

    /**
     * Keeps that a name goes by another name in a title database, and gives the titles of that name the group key of the other: the
     * two spellings become one work. Later pages are keyed the same way. Answers whether it changed anything; a name that already has
     * an alias, or whose alias would go in a circle, changes nothing.
     */
    public suspend fun learnAlias(
        alias: CatalogAlias,
        novel: Boolean,
    ): Boolean

    /** Where the background crawl stands, one row per source and feed. */
    public suspend fun crawlRows(): List<CrawlRow>

    /** Keeps where a crawl stands. */
    public suspend fun saveCrawl(row: CrawlRow)

    /** Titles held, every source's copy counted. */
    public suspend fun size(): Int

    public suspend fun clear()
}

/** The store of a graph without a database: keeps nothing. */
internal object NoCatalogStore : CatalogStore {
    override val writes: Long = 0L

    override suspend fun record(
        sourceId: String,
        titles: List<SourceManga>,
        medium: SourceMedium,
        feed: CatalogFeed,
        firstPage: Boolean,
        newSince: Long?,
    ): Int = 0

    override suspend fun count(filter: CatalogFilter): Int = 0

    override suspend fun page(
        filter: CatalogFilter,
        sort: CatalogSort,
        offset: Int,
        limit: Int,
    ): List<CatalogCopy> = emptyList()

    override suspend fun copiesOf(
        series: SeriesRef,
        title: String,
    ): List<CatalogCopy> = emptyList()

    override suspend fun topTags(
        sources: Set<String>,
        limit: Int,
        medium: SourceMedium?,
    ): List<Pair<String, Int>> = emptyList()

    override suspend fun keepOnly(installed: Set<String>) {}

    override suspend fun askedAbout(
        compact: String,
        novel: Boolean,
    ): AskedName? = null

    override suspend fun rememberAsked(
        compact: String,
        novel: Boolean,
        found: Boolean,
    ) {}

    override suspend fun learnAlias(
        alias: CatalogAlias,
        novel: Boolean,
    ): Boolean = false

    override suspend fun crawlRows(): List<CrawlRow> = emptyList()

    override suspend fun saveCrawl(row: CrawlRow) {}

    override suspend fun size(): Int = 0

    override suspend fun clear() {}
}

internal class SqlCatalogStore(
    database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val maxRows: Long = MAX_ROWS,
    private val trimEvery: Int = TRIM_EVERY,
) : CatalogStore {
    private val db = database
    private val rows = database.catalogTitleEntityQueries
    private val tagRows = database.catalogTagEntityQueries
    private val crawl = database.catalogCrawlEntityQueries
    private val aliasRows = database.catalogAliasEntityQueries
    private val json = Json { ignoreUnknownKeys = true }
    private val tagsSerializer = ListSerializer(String.serializer())
    private val headersSerializer = MapSerializer(String.serializer(), String.serializer())

    private class TagCache(
        val sources: Set<String>,
        val medium: SourceMedium?,
        val limit: Int,
        val writes: Long,
        val tags: List<Pair<String, Int>>,
    )

    // Bumped by every write; a cache made at another count is stale. Racing readers at worst count twice.
    private var writeCount = 0L

    override val writes: Long get() = writeCount
    private var tagCache: TagCache? = null

    // The alternate titles, read once: "novel:words" to the words of the name the database knows the work by.
    private var aliases: HashMap<String, String>? = null

    private fun aliasMap(): HashMap<String, String> =
        aliases
            ?: HashMap<String, String>()
                .also { map ->
                    for (row in aliasRows.allAliases().executeAsList()) map[aliasKey(row.compact, row.novel != 0L)] = row.canonical
                }.also { aliases = it }

    // A group key under the alternate titles: the words of its title are renamed to the database's name for the work.
    private fun aliased(
        key: String,
        novel: Boolean,
    ): String {
        val words = CatalogAliases.compactOfKey(key) ?: return key
        val canonical = aliasMap()[aliasKey(words, novel)] ?: return key
        return CatalogAliases.rename(key, canonical)
    }

    // The cap is checked every few pages, not with a count per page; the first page after launch checks.
    private var sinceTrim = trimEvery
    private var installedHint: Set<String>? = null
    private var tagsChecked = false

    override suspend fun record(
        sourceId: String,
        titles: List<SourceManga>,
        medium: SourceMedium,
        feed: CatalogFeed,
        firstPage: Boolean,
        newSince: Long?,
    ): Int {
        if (titles.isEmpty() && !firstPage) return 0
        return guard("keeping a page of $sourceId", 0) {
            readOldTags()
            val now = clock.now().toEpochMilliseconds()
            val page = titles.distinctBy { it.mangaId }
            val seen = if (newSince == null) emptySet() else seenSince(sourceId, page, newSince)
            var fresh = 0
            db.transaction {
                if (firstPage) {
                    when (feed) {
                        CatalogFeed.Latest -> rows.clearLatestRanks(sourceId)
                        CatalogFeed.Popular -> rows.clearPopularRanks(sourceId)
                        CatalogFeed.Other -> Unit
                    }
                }
                page.forEachIndexed { index, title ->
                    if (title.mangaId.isBlank() || title.title.isBlank()) return@forEachIndexed
                    if (title.mangaId !in seen) fresh += 1
                    val series = SeriesRef(sourceId, title.mangaId)
                    val kind = mediumName(title.medium ?: medium.takeIf { it != SourceMedium.Both })
                    val tagList =
                        title.tags
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                    val tags = json.encodeToString(tagsSerializer, tagList)
                    val headers = title.headers?.takeIf { it.isNotEmpty() }?.let { json.encodeToString(headersSerializer, it) }
                    val latest = if (firstPage && feed == CatalogFeed.Latest) index.toLong() else null
                    val popular = if (firstPage && feed == CatalogFeed.Popular) index.toLong() else null
                    val key = aliased(catalogGroupKey(title.title, series), kind == "novel")
                    val sort = catalogSortKey(title.title)
                    val count = title.chapterCount?.takeIf { it > 0 }?.toLong()
                    rows.insertIfNew(
                        sourceId,
                        title.mangaId,
                        title.title,
                        title.image,
                        headers,
                        kind,
                        count,
                        title.status,
                        title.contentRating?.name,
                        tags,
                        key,
                        sort,
                        latest,
                        popular,
                        now,
                    )
                    rows.refresh(
                        title = title.title,
                        image = title.image,
                        headersJson = headers,
                        medium = kind,
                        chapterCount = count,
                        status = title.status,
                        contentRating = title.contentRating?.name,
                        tagsJson = tags,
                        groupKey = key,
                        sortKey = sort,
                        latestRank = latest,
                        popularRank = popular,
                        seenAtEpochMillis = now,
                        sourceId = sourceId,
                        mangaId = title.mangaId,
                    )
                    // A page without tags keeps the tags an earlier page gave, as it does in tagsJson.
                    if (tagList.isNotEmpty()) writeTags(sourceId, title.mangaId, tagList)
                }
            }
            sinceTrim += 1
            if (sinceTrim >= trimEvery) {
                sinceTrim = 0
                trim()
            }
            writeCount += 1
            fresh
        }
    }

    private fun seenSince(
        sourceId: String,
        page: List<SourceManga>,
        since: Long,
    ): Set<String> {
        val seen = HashSet<String>()
        // Under SQLite's 999 host parameters, whatever the page size.
        for (chunk in page.map { it.mangaId }.chunked(ID_CHUNK)) {
            seen += rows.seenSince(sourceId, since, chunk).executeAsList()
        }
        return seen
    }

    private fun writeTags(
        sourceId: String,
        mangaId: String,
        tags: List<String>,
    ) {
        tagRows.deleteTagsOfTitle(sourceId, mangaId)
        for (label in tags) tagRows.insertTag(sourceId, mangaId, foldTag(label), label)
    }

    // Titles saved before version 19 have their tags only in tagsJson: read them into the tag table once, when it is empty.
    private fun readOldTags() {
        if (tagsChecked) return
        if (tagRows.tagRowCount().executeAsOne() == 0L) {
            var after = -1L
            while (true) {
                val batch = rows.tagsAfter(after, OLD_TAGS_BATCH).executeAsList()
                if (batch.isEmpty()) break
                db.transaction {
                    for (row in batch) {
                        val tags =
                            runCatching { json.decodeFromString(tagsSerializer, row.tagsJson) }
                                .getOrDefault(emptyList())
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                        for (label in tags) tagRows.insertTag(row.sourceId, row.mangaId, foldTag(label), label)
                    }
                }
                after = batch.last().id
            }
        }
        tagsChecked = true
    }

    override suspend fun count(filter: CatalogFilter): Int =
        if (filter.sources.isEmpty()) {
            0
        } else {
            guard("counting the catalogue", 0) {
                readOldTags()
                rows
                    .countGroups(
                        filter.sources,
                        mediumName(filter.medium),
                        queryLike(filter.query),
                        foldTag(filter.tag),
                    ).executeAsOne()
                    .toInt()
            }
        }

    override suspend fun page(
        filter: CatalogFilter,
        sort: CatalogSort,
        offset: Int,
        limit: Int,
    ): List<CatalogCopy> {
        if (filter.sources.isEmpty() || limit <= 0) return emptyList()
        return guard("reading the catalogue", emptyList()) {
            readOldTags()
            val medium = mediumName(filter.medium)
            val query = queryLike(filter.query)
            val tag = foldTag(filter.tag)
            val start = offset.coerceAtLeast(0).toLong()
            val size = limit.toLong()
            val keys =
                when (sort) {
                    CatalogSort.Latest -> rows.pageByLatest(filter.sources, medium, query, tag, size, start)
                    CatalogSort.Popular -> rows.pageByPopular(filter.sources, medium, query, tag, size, start)
                    CatalogSort.Name -> rows.pageByName(filter.sources, medium, query, tag, size, start)
                    CatalogSort.Chapters -> rows.pageByChapters(filter.sources, medium, query, tag, size, start)
                }.executeAsList()
            if (keys.isEmpty()) return@guard emptyList()
            val place = HashMap<String, Int>(keys.size)
            keys.forEachIndexed { index, key -> place[key] = index }
            rows
                .rowsOfGroups(keys, filter.sources, medium)
                .executeAsList()
                .map(::copyOf)
                .sortedBy { place[it.groupKey] ?: Int.MAX_VALUE }
        }
    }

    override suspend fun copiesOf(
        series: SeriesRef,
        title: String,
    ): List<CatalogCopy> =
        guard("reading the copies of a title", emptyList()) {
            val own = rows.rowOf(series.sourceId, series.mangaId).executeAsOneOrNull()
            val key = own?.groupKey ?: catalogGroupKey(title, series)
            rows.rowsOfGroup(key).executeAsList().map(::copyOf)
        }

    override suspend fun topTags(
        sources: Set<String>,
        limit: Int,
        medium: SourceMedium?,
    ): List<Pair<String, Int>> {
        if (sources.isEmpty() || limit <= 0) return emptyList()
        // The count reads every tag row of the sources, so the answer is kept until something is written.
        tagCache
            ?.takeIf {
                it.sources == sources && it.medium == medium && it.limit >= limit && it.writes == writeCount
            }?.let { return it.tags.take(limit) }
        val counted = writeCount
        return guard("counting the catalogue's tags", emptyList()) {
            readOldTags()
            tagRows
                .topTags(sources, mediumName(medium), limit.toLong())
                .executeAsList()
                .map { it.label to it.works.toInt() }
                .also { tagCache = TagCache(sources, medium, limit, counted, it) }
        }
    }

    override suspend fun keepOnly(installed: Set<String>) {
        guard("dropping the catalogue of removed sources") {
            installedHint = installed
            db.transaction {
                if (installed.isEmpty()) {
                    deleteEverything()
                } else {
                    rows.deleteOutside(installed)
                    tagRows.deleteTagsOutside(installed)
                    crawl.deleteOutsideCrawl(installed)
                }
            }
            writeCount += 1
        }
    }

    override suspend fun askedAbout(
        compact: String,
        novel: Boolean,
    ): AskedName? =
        guard("reading what was asked", null) {
            aliasRows.askedOf(compact, if (novel) 1L else 0L).executeAsOneOrNull()?.let { AskedName(it.found != 0L, it.askedAtEpochMillis) }
        }

    override suspend fun rememberAsked(
        compact: String,
        novel: Boolean,
        found: Boolean,
    ) {
        guard("keeping what was asked") {
            val kind = if (novel) 1L else 0L
            val at = clock.now().toEpochMilliseconds()
            val foundFlag = if (found) 1L else 0L
            db.transaction {
                aliasRows.insertAsked(compact, kind, foundFlag, at)
                aliasRows.refreshAsked(foundFlag, at, compact, kind)
            }
        }
    }

    override suspend fun learnAlias(
        alias: CatalogAlias,
        novel: Boolean,
    ): Boolean =
        guard("keeping an alternate title", false) {
            val map = aliasMap()
            val kind = if (novel) 1L else 0L
            // Whatever the database's name was itself renamed to is the name to use, so a chain is one step.
            val canonical = follow(map, alias.canonical, novel)
            val from = alias.compact
            if (canonical == from || aliasKey(from, novel) in map) return@guard false
            db.transaction {
                aliasRows.insertAlias(from, kind, canonical, alias.record, clock.now().toEpochMilliseconds())
                // Names that were renamed to the one just renamed follow it.
                aliasRows.retarget(canonical, from, kind)
                rows.regroup(canonical, from, kind)
            }
            map[aliasKey(from, novel)] = canonical
            for ((key, value) in map.entries.toList()) if (value == from && key.startsWith(if (novel) "1:" else "0:")) map[key] = canonical
            writeCount += 1
            true
        }

    private fun follow(
        map: Map<String, String>,
        words: String,
        novel: Boolean,
    ): String {
        var current = words
        repeat(ALIAS_HOPS) { current = map[aliasKey(current, novel)] ?: return current }
        return current
    }

    override suspend fun crawlRows(): List<CrawlRow> =
        guard("reading the crawl", emptyList()) {
            crawl.all().executeAsList().map {
                CrawlRow(
                    sourceId = it.sourceId,
                    feedId = it.feedId,
                    cursor = it.cursor,
                    pages = it.pages.toInt(),
                    exhausted = it.exhausted != 0L,
                    passStartedAt = it.passStartedAtEpochMillis,
                    lastPageAt = it.lastPageAtEpochMillis,
                    failures = it.failures.toInt(),
                    retryAt = it.retryAtEpochMillis,
                )
            }
        }

    override suspend fun saveCrawl(row: CrawlRow) {
        guard("keeping the crawl") {
            crawl.save(
                row.sourceId,
                row.feedId,
                row.cursor,
                row.pages.toLong(),
                if (row.exhausted) 1L else 0L,
                row.passStartedAt,
                row.lastPageAt,
                row.failures.toLong(),
                row.retryAt,
            )
        }
    }

    override suspend fun size(): Int = guard("measuring the catalogue", 0) { rows.rowCount().executeAsOne().toInt() }

    override suspend fun clear() {
        guard("clearing the catalogue") {
            db.transaction { deleteEverything() }
            writeCount += 1
        }
    }

    private fun deleteEverything() {
        rows.deleteAll()
        tagRows.deleteAllTags()
        crawl.deleteAllCrawl()
    }

    // Over the cap: what is worth least goes first, down to TRIM_TO_PERCENT of the cap so the next pages do not trim again.
    private fun trim() {
        if (rows.rowCount().executeAsOne() <= maxRows) return
        val target = maxRows * TRIM_TO_PERCENT / 100
        installedHint?.takeIf { it.isNotEmpty() }?.let { installed ->
            rows.deleteOutsideLimited(installed, excess(target))
        }
        if (excess(target) > 0) rows.deleteUnrankedOldest(excess(target))
        if (excess(target) > 0) rows.deleteOldest(excess(target))
        tagRows.deleteOrphanTags()
    }

    private fun excess(target: Long): Long = (rows.rowCount().executeAsOne() - target).coerceAtLeast(0)

    private fun copyOf(row: CatalogTitleEntity): CatalogCopy =
        CatalogCopy(
            series = SeriesRef(row.sourceId, row.mangaId),
            title = row.title,
            image = row.image,
            headers = row.headersJson?.let { runCatching { json.decodeFromString(headersSerializer, it) }.getOrNull() },
            medium = mediumOf(row.medium),
            chapterCount = row.chapterCount?.toInt(),
            status = row.status,
            contentRating = row.contentRating?.let { name -> ContentRating.entries.firstOrNull { it.name == name } },
            tags = runCatching { json.decodeFromString(tagsSerializer, row.tagsJson) }.getOrDefault(emptyList()),
            groupKey = row.groupKey,
            seenAtEpochMillis = row.seenAtEpochMillis,
            latestRank = row.latestRank?.toInt(),
            popularRank = row.popularRank?.toInt(),
        )

    private suspend fun guard(
        what: String,
        work: () -> Unit,
    ) {
        guard(what, Unit) { work() }
    }

    private suspend fun <T> guard(
        what: String,
        fallback: T,
        work: () -> T,
    ): T =
        withContext(dispatchers.io) {
            try {
                work()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                errorLog.record("Catalogue: $what failed: ${error.message}", LogLevel.Warning)
                fallback
            }
        }

    internal companion object {
        const val MAX_ROWS: Long = 300_000
        const val TRIM_TO_PERCENT: Long = 90
        const val TRIM_EVERY: Int = 25
        const val ID_CHUNK: Int = 400
        const val OLD_TAGS_BATCH: Long = 500
        const val ALIAS_HOPS: Int = 4

        fun aliasKey(
            words: String,
            novel: Boolean,
        ): String = (if (novel) "1:" else "0:") + words

        fun mediumName(medium: SourceMedium?): String? =
            when (medium) {
                SourceMedium.Comics -> "comics"
                SourceMedium.Novel -> "novel"
                SourceMedium.Video -> "video"
                SourceMedium.Both, null -> null
            }

        fun mediumOf(name: String?): SourceMedium? =
            when (name) {
                "comics" -> SourceMedium.Comics
                "novel" -> SourceMedium.Novel
                "video" -> SourceMedium.Video
                else -> null
            }

        // The stored form of a tag, so "Action" and "action " are one tag; blank stays blank and filters nothing.
        fun foldTag(text: String): String = text.trim().lowercase()

        // A search folds like the stored sort key, so "the solo-leveling" finds Solo Leveling.
        fun queryLike(text: String): String = if (text.isBlank()) "" else like(catalogSortKey(text))

        // LIKE text with its wildcards escaped; the query adds the outer % itself.
        fun like(text: String): String =
            text
                .trim()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
    }
}
