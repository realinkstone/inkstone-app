package moe.boundless.data.library.pages

import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.STALL_GRACE_MILLIS
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryOrdering
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibraryStats
import moe.boundless.core.model.library.StoredNames
import moe.boundless.core.model.library.libraryKey

/**
 * A title of the fixture, with every column the pages read. The values repeat on purpose: ties on every sort column, the same
 * title on several sources, unknown totals, pinned titles, texts with `%`, `_` and a backslash, so the oracle has to break
 * every tie the way the reference does.
 */
internal class Spec(
    val index: Int,
    val sourceId: String,
    val title: String,
    val status: String?,
    val medium: SourceMedium?,
    val known: Int?,
    val read: Int,
    val newCount: Int,
    val pinned: Boolean,
    val score: Double?,
    val added: Long,
    val latest: Long,
    val lastRead: Long,
    val openFraction: Double?,
    val rating: ContentRating?,
    val headers: Map<String, String>?,
    /** What a tracker said about the title and when, or null for no answer. */
    val trackerStatus: MangaStatus? = null,
    val trackerAt: Long? = null,
) {
    val mangaId: String = "m$index"
    val series: SeriesRef = SeriesRef(sourceId, mangaId)
    val key: String = libraryKey(series)
    val cover: String = "https://cdn.example.com/$mangaId.jpg"

    /** The row the pages must produce for this title. */
    fun row(): LibraryRow =
        LibraryRow(
            series = series,
            sourceLabel = "Label $sourceId",
            title = title,
            titleKey = title.lowercase(),
            coverUrl = cover,
            coverHeaders = headers,
            contentRating = rating,
            status = status,
            medium = medium,
            knownChapterCount = known,
            newChapterCount = newCount,
            readCount = read,
            unreadCount = LibraryStats.unreadCount(known, read),
            progressPermille = LibraryStats.progressPermille(known, read, openFraction),
            pinned = pinned,
            trackerScore = score,
            latestChapterAtEpochMillis = latest,
            addedAtEpochMillis = added,
            lastReadAtEpochMillis = lastRead,
            trackerStatus = trackerStatus ?: MangaStatus.Unknown,
            trackerStatusAtEpochMillis = trackerAt,
        )
}

/** A shelf of the fixture and its members; [placed] holds the position of the members the reader placed. */
internal class ShelfSpec(
    val id: String,
    val members: List<Spec>,
    val placed: Map<String, Int>,
)

/** The few hundred titles and two shelves every oracle test runs against, and the reference answer for a query over them. */
internal class PagesFixture(
    val specs: List<Spec>,
    val shelves: List<ShelfSpec>,
) {
    val rows: List<LibraryRow> = specs.map(Spec::row)
    private val onShelf: Set<String> = shelves.flatMapTo(HashSet()) { shelf -> shelf.members.map(Spec::key) }

    fun shelf(id: String): ShelfSpec = shelves.single { it.id == id }

    /** The rows of the scope, in no order. */
    private fun inScope(scope: LibraryScope): List<LibraryRow> =
        when (scope) {
            LibraryScope.All -> {
                rows
            }

            LibraryScope.Uncategorized -> {
                rows.filter { it.key !in onShelf }
            }

            is LibraryScope.Shelf -> {
                shelf(scope.categoryId)
                    .members
                    .map { it.key }
                    .toSet()
                    .let { keys -> rows.filter { it.key in keys } }
            }
        }

    /**
     * The reference answer: [LibraryOrdering] over the same data, narrowed by the chip, the facets and the search the way the
     * Library narrows it. [downloaded], [tracked] and [bookmarked] are the key sets of the facts that are not SQL.
     */
    fun expected(
        query: LibraryQuery,
        downloaded: Set<String> = emptySet(),
        tracked: Set<String> = emptySet(),
        bookmarked: Set<String> = emptySet(),
    ): List<LibraryRow> {
        val narrowed =
            inScope(query.scope)
                .filter { LibraryOrdering.matches(query.progress, it, downloaded, tracked) }
                .filter { LibraryOrdering.matches(query.filters, it, bookmarked) }
                .filter { LibraryOrdering.matchesSearch(it, query.search, query.alsoMatching) }
        val placed =
            (query.scope as? LibraryScope.Shelf)
                ?.takeIf { query.order is LibraryOrder.Custom }
                ?.let { shelf(it.categoryId).placed }
                .orEmpty()
        return LibraryOrdering.sort(narrowed, query.order, placed)
    }

    /** Saves the fixture the way a library holds it: the rows with their maintained columns as given, then the shelves. */
    fun save(database: BoundlessDatabase) {
        specs.forEach { spec -> insert(database, spec) }
        shelves.forEachIndexed { order, shelf ->
            database.libraryCategoryEntityQueries.insertCategory(
                id = shelf.id,
                name = shelf.id,
                nameKey = shelf.id,
                sortOrder = order.toLong(),
                updatedAtEpochMillis = 1L,
                trackUpdates = 1L,
                sortMode = "libraryDefault",
                sortDescending = 0L,
                showInLibrary = 1L,
            )
            shelf.members.forEach { spec ->
                database.libraryEntryCategoryEntityQueries.insertMembership(
                    shelf.id,
                    spec.sourceId,
                    spec.mangaId,
                    shelf.placed[spec.key]?.toLong(),
                )
            }
        }
    }

    companion object {
        const val SIZE: Int = 320
        const val BIG: String = "big"
        const val SMALL: String = "small"
        val sources: List<String> = listOf("alpha", "beta", "gamma", "delta")

        private val words =
            listOf(
                "Dragon",
                "night",
                "Hero",
                "Academy",
                "Blade",
                "Moon",
                "SWORD",
                "garden",
                "Return",
                "Legend",
                "Shadow",
                "Empress",
                "Café",
                "東京",
                "100% Pure",
                "A_B Legacy",
                "Back\\Slash",
                "Solo",
            )

        /**
         * A small title for a test about one rule. Everything the rule does not name is neutral, so two such titles differ only
         * in what the test sets.
         */
        fun title(
            index: Int,
            title: String = "Title $index",
            sourceId: String = "ext",
            known: Int? = null,
            read: Int = 0,
            newCount: Int = 0,
            pinned: Boolean = false,
            score: Double? = null,
            added: Long = 0L,
            latest: Long = 0L,
            lastRead: Long = 0L,
            status: String? = null,
            medium: SourceMedium? = null,
            openFraction: Double? = null,
            trackerStatus: MangaStatus? = null,
            trackerAt: Long? = null,
        ): Spec =
            Spec(
                index = index,
                sourceId = sourceId,
                title = title,
                status = status,
                medium = medium,
                known = known,
                read = read,
                newCount = newCount,
                pinned = pinned,
                score = score,
                added = added,
                latest = latest,
                lastRead = lastRead,
                openFraction = openFraction,
                rating = null,
                headers = null,
                trackerStatus = trackerStatus,
                trackerAt = trackerAt,
            )

        /** A library of exactly these titles and no shelf. */
        fun of(vararg specs: Spec): PagesFixture = PagesFixture(specs.toList(), emptyList())

        /** The fixture. Deterministic, so a failing combination can be named and rerun. */
        fun create(size: Int = SIZE): PagesFixture {
            val specs = (0 until size).map(::spec)
            val big = specs.filter { it.index % 3 == 0 }
            val small = specs.filter { it.index % 17 == 0 || it.index % 10 == 3 }
            // About half of the big shelf is placed, in an order that is neither the title order nor the insert order.
            val placedOrder = big.filter { it.index % 2 == 0 }.sortedBy { (it.index * 7919) % 101 }
            val placed = placedOrder.withIndex().associate { (position, spec) -> spec.key to position }
            return PagesFixture(specs, listOf(ShelfSpec(BIG, big, placed), ShelfSpec(SMALL, small, emptyMap())))
        }

        private fun spec(i: Int): Spec {
            val titleNo = i % (SIZE / 2)
            val known: Int? =
                when {
                    i % 11 == 0 -> null
                    i % 13 == 0 -> 0
                    else -> 1 + (i * 7) % 40
                }
            val read =
                when {
                    i % 9 == 0 -> known ?: 4
                    i % 5 == 0 -> 0
                    else -> (i * 5) % ((known ?: 6) + 1)
                }
            val latest = if (i % 4 == 1) 0L else ((i * 53) % 17).toLong() * 100
            // A tracker answer for most titles: long after the newest chapter (stalled), just after it, or before it.
            val trackerStatus = trackerWords[i % trackerWords.size]
            val trackerAt =
                trackerStatus?.let {
                    when (i % 3) {
                        0 -> latest + STALL_GRACE_MILLIS + 1
                        1 -> latest + 100
                        else -> (latest - 50).coerceAtLeast(1)
                    }
                }
            return Spec(
                index = i,
                sourceId = sources[i % sources.size],
                title = "${words[titleNo % words.size]} ${words[(titleNo * 7 + 3) % words.size]} ${titleNo / 20}",
                status = statuses[i % statuses.size],
                medium = mediums[i % mediums.size],
                known = known,
                read = read,
                newCount = if (i % 4 == 0) (i % 3) + 1 else 0,
                pinned = i % 40 == 7,
                score = scores[i % scores.size],
                added = ((i * 37) % 23).toLong() * 1000 + 1,
                latest = latest,
                lastRead = if (i % 3 == 0) 0L else ((i * 29) % 19).toLong() * 10 + 5,
                openFraction = listOf(null, 0.25, 0.5)[i % 3],
                rating =
                    if (i % 8 == 0) {
                        ContentRating.Mature
                    } else if (i % 16 == 1) {
                        ContentRating.Restricted
                    } else {
                        null
                    },
                headers = if (i % 5 == 0) mapOf("Referer" to "https://site$i.example.com") else null,
                trackerStatus = trackerStatus,
                trackerAt = trackerAt,
            )
        }

        private val statuses = listOf("Ongoing", "completed", "On Hiatus", "Dropped", "weird text", null, "FINISHED")
        private val mediums =
            listOf(SourceMedium.Comics, SourceMedium.Novel, SourceMedium.Both, null, SourceMedium.Comics, SourceMedium.Novel)
        private val scores = listOf(null, 0.0, 3.5, 7.0, 9.5)

        // Eight words against seven source statuses, so every pair meets.
        private val trackerWords =
            listOf(
                null,
                MangaStatus.Hiatus,
                MangaStatus.Ongoing,
                MangaStatus.Cancelled,
                null,
                MangaStatus.Completed,
                MangaStatus.Hiatus,
                MangaStatus.Cancelled,
            )

        private fun insert(
            database: BoundlessDatabase,
            spec: Spec,
        ) {
            val row = spec.row()
            database.libraryEntryEntityQueries.insertEntry(
                sourceId = spec.sourceId,
                mangaId = spec.mangaId,
                sourceLabel = row.sourceLabel,
                title = spec.title,
                titleKey = row.titleKey,
                subtitle = null,
                coverUrl = spec.cover,
                imageHeadersJson =
                    spec.headers?.let { headers ->
                        headers.entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":\"$v\"" }
                    },
                genresJson = "[]",
                contentRating = StoredNames.of(spec.rating),
                status = spec.status,
                medium = StoredNames.of(spec.medium),
                knownChapterCount = spec.known?.toLong() ?: -1L,
                newChapterCount = spec.newCount.toLong(),
                pinned = if (spec.pinned) 1L else 0L,
                trackerScore = spec.score ?: -1.0,
                latestChapterAtEpochMillis = spec.latest,
                addedAtEpochMillis = spec.added,
                updatedAtEpochMillis = 1L,
                readCount = spec.read.toLong(),
                unreadCount = row.unreadCount.toLong(),
                lastReadAtEpochMillis = spec.lastRead,
                progressPermille = row.progressPermille?.toLong(),
                lastCheckedAtEpochMillis = 0L,
            )
            val word = spec.trackerStatus
            val at = spec.trackerAt
            if (word != null && at != null) {
                database.libraryEntryEntityQueries.setTrackerStatus(word.name, at, spec.sourceId, spec.mangaId)
            }
        }
    }
}
