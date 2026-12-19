package moe.boundless.integration

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.StoredNames
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.data.library.ReadOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

private fun JsonObject.flag(name: String): Boolean = this[name]?.jsonPrimitive?.booleanOrNull ?: false

private val JsonPrimitive.long: Long get() = longOrNull ?: error("not a number: $content")

/**
 * The proof of design 7.6 that the importer of the backup slice is a mapping. A file in the shape the Flutter app writes is
 * mapped record by record into the tables by a mapper that lives in this test, then read back through the repositories and
 * compared field for field with what the file says. Nothing here is decided by the mapper: each stored value is a copy, a unit
 * conversion or one of the three sentinels, and the counts a card reads are produced by the library code from the marks and the
 * history that the mapper wrote first.
 */
class FlutterBackupMappingTest {
    private fun millis(text: String): Long = Instant.parse(text).toEpochMilliseconds()

    /** The mapper the importer slice will turn into production code: one record, one row. */
    private class Mapper(
        private val graph: RealGraph,
    ) {
        suspend fun import(text: String) {
            val root = Json.parseToJsonElement(text).jsonObject
            val history = root.list("history").filter { it.jsonObject["chapterId"] !is JsonNull }.map { it.jsonObject }
            categories(root)
            marks(root)
            historyRows(history)
            bank(root)
            library(
                root,
                novels = history.filter { it.flag("isNovel") }.map { key(it) }.toSet(),
                withHistory = history.map { key(it) }.toSet(),
            )
            orders(root)
        }

        private fun JsonObject.list(name: String): JsonArray = this[name] as? JsonArray ?: JsonArray(emptyList())

        private fun key(record: JsonObject): String =
            "${record.getValue("extensionId").jsonPrimitive.content}:${record.getValue("mangaId").jsonPrimitive.content}"

        private fun at(text: String): Long = Instant.parse(text).toEpochMilliseconds()

        // A deleted record is dropped. The id, the name and the three local options are copied, the time is epoch milliseconds.
        private fun categories(root: JsonObject) {
            val queries = graph.database.libraryCategoryEntityQueries
            graph.database.transaction {
                for (record in root.list("categories").map { it.jsonObject }.filter { !it.flag("deleted") }) {
                    val name = record.getValue("name").jsonPrimitive.content
                    queries.insertCategory(
                        id = record.getValue("id").jsonPrimitive.content,
                        name = name,
                        nameKey = name.lowercase(),
                        sortOrder = record.getValue("sortOrder").jsonPrimitive.long,
                        updatedAtEpochMillis = at(record.getValue("updatedAt").jsonPrimitive.content),
                        trackUpdates = if (record.flag("trackUpdates")) 1 else 0,
                        sortMode = record.getValue("sortMode").jsonPrimitive.content,
                        sortDescending = if (record.flag("sortDescending")) 1 else 0,
                        showInLibrary = if (record.flag("showInLibrary")) 1 else 0,
                    )
                }
            }
        }

        // A read chapter list is one row per chapter with a read time of zero: a mark that came from a file was not read now.
        private suspend fun marks(root: JsonObject) {
            for ((entry, ids) in root.getValue("readChapters").jsonObject) {
                val (source, manga) = entry.split('|', limit = 2)
                graph.readMarks.markRead(SeriesRef(source, manga), ids.jsonArray.map { it.jsonPrimitive.content }, ReadOrigin.Backfill).ok()
            }
        }

        // A record without a chapter id was filtered out by the caller. The rating is left out: the file never had one.
        private fun historyRows(records: List<JsonObject>) {
            val queries = graph.database.readingHistoryEntityQueries
            graph.database.transaction {
                for (record in records) {
                    queries.insertEntry(
                        sourceId = record.getValue("extensionId").jsonPrimitive.content,
                        mangaId = record.getValue("mangaId").jsonPrimitive.content,
                        chapterId = record.getValue("chapterId").jsonPrimitive.content,
                        sourceLabel = record.getValue("sourceLabel").jsonPrimitive.content,
                        title = record.getValue("title").jsonPrimitive.content,
                        subtitle = record.getValue("subtitle").jsonPrimitive.content,
                        chapterIndex = record["chapterIndex"]?.jsonPrimitive?.longOrNull ?: 0L,
                        chapterNumber =
                            record["chapterNumber"].let {
                                if (it is JsonPrimitive &&
                                    it !is JsonNull
                                ) {
                                    it.doubleOrNull
                                } else {
                                    null
                                }
                            },
                        progressFraction = record["progressFraction"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                        timeReadMs = record["timeReadMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                        isNovel = if (record.flag("isNovel")) 1 else 0,
                        timestampEpochMillis = at(record.getValue("timestamp").jsonPrimitive.content),
                        updatedAtEpochMillis = at(record.getValue("updatedAt").jsonPrimitive.content),
                        coverUrl = record["coverUrl"].text(),
                        contentRating = null,
                    )
                }
            }
        }

        private fun bank(root: JsonObject) {
            val evicted =
                root["stores"]
                    ?.jsonObject
                    ?.get("history_store_v1")
                    ?.jsonObject
                    ?.get("evictedTimeMs")
                    ?.jsonPrimitive
                    ?.longOrNull ?: return
            graph.database.historyBankEntityQueries.setBank(evicted)
        }

        // The library code files the title on the shelves that exist, and computes the counts from the marks and history above.
        private suspend fun library(
            root: JsonObject,
            novels: Set<String>,
            withHistory: Set<String>,
        ) {
            for (record in root.list("library").map { it.jsonObject }) {
                val id = key(record)
                val series = seriesOfLibraryKey(id)!!
                val custom = record.flag("hasCustomCover")
                val original = record["originalCoverUrl"].text()
                graph.library
                    .add(
                        NewLibraryEntry(
                            series = series,
                            sourceLabel = record.getValue("sourceLabel").jsonPrimitive.content,
                            title = record.getValue("title").jsonPrimitive.content,
                            subtitle = record["subtitle"].text(),
                            coverUrl = if (custom && original != null) original else record["coverUrl"].text(),
                            imageHeaders = (record["imageHeaders"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content },
                            genres = record.list("genres").map { it.jsonPrimitive.content },
                            contentRating = StoredNames.ratingOf(record["contentRating"].text()),
                            status = record["status"].text(),
                            medium =
                                when {
                                    id in novels -> SourceMedium.Novel
                                    id in withHistory -> SourceMedium.Comics
                                    else -> null
                                },
                            knownChapterCount = record["knownChapterCount"]?.jsonPrimitive?.intOrNull,
                            categoryIds = record.list("categoryIds").map { it.jsonPrimitive.content }.toSet(),
                        ),
                    ).ok()
                // The columns a new title cannot be given through the contract: the file's own clocks, flags and counts.
                graph.sql.execute(
                    null,
                    "UPDATE libraryEntryEntity SET newChapterCount = ?, pinned = ?, trackerScore = ?, latestChapterAtEpochMillis = ?, " +
                        "addedAtEpochMillis = ?, updatedAtEpochMillis = ? WHERE sourceId = ? AND mangaId = ?",
                    8,
                ) {
                    bindLong(0, record["newChapterCount"]?.jsonPrimitive?.longOrNull ?: 0L)
                    bindLong(1, if (record.flag("pinned")) 1L else 0L)
                    // A score of zero is a score; only a missing one is the sentinel.
                    bindDouble(
                        2,
                        record["trackerScore"].let { if (it is JsonPrimitive && it !is JsonNull) it.doubleOrNull else null } ?: -1.0,
                    )
                    bindLong(3, record["latestChapterAt"].text()?.let(::at) ?: 0L)
                    bindLong(4, at(record.getValue("addedAt").jsonPrimitive.content))
                    bindLong(5, at(record.getValue("updatedAt").jsonPrimitive.content))
                    bindString(6, series.sourceId)
                    bindString(7, series.mangaId)
                }
            }
        }

        // The manual order of a shelf: the repository numbers the members the file lists and leaves the others unplaced.
        private suspend fun orders(root: JsonObject) {
            for (record in root.list("categories").map { it.jsonObject }.filter { !it.flag("deleted") }) {
                val ordered = record.list("manualOrder").map { it.jsonPrimitive.content }.mapNotNull(::seriesOfLibraryKey)
                if (ordered.isNotEmpty()) graph.categories.setOrder(record.getValue("id").jsonPrimitive.content, ordered).ok()
            }
        }
    }

    private val m1 = SeriesRef("ext", "m1")
    private val m2 = SeriesRef("ext", "m2")
    private val colon = SeriesRef("src2", "slug:with:colon")
    private val m4 = SeriesRef("ext", "m4")

    @Test
    fun `a library record of the Flutter backup is one row that reads back field for field`() =
        flowTest { graph ->
            Mapper(graph).import(DartBackup.TEXT)

            assertEquals(
                LibraryEntry(
                    series = m1,
                    sourceLabel = "Source A",
                    title = "Berserk",
                    subtitle = "Ongoing",
                    coverUrl = "https://a.example/covers/m1.jpg",
                    imageHeaders = mapOf("Referer" to "https://a.example/"),
                    genres = listOf("Action", "Drama"),
                    contentRating = ContentRating.Mature,
                    status = "Ongoing",
                    medium = SourceMedium.Comics,
                    knownChapterCount = 40,
                    newChapterCount = 2,
                    pinned = false,
                    trackerScore = 8.5,
                    latestChapterAtEpochMillis = millis("2026-02-20T08:15:00.000Z"),
                    addedAtEpochMillis = millis("2026-01-05T09:30:00.000Z"),
                    updatedAtEpochMillis = millis("2026-02-10T18:45:30.250Z"),
                    categoryIds = setOf("cat-reading", "cat-fav"),
                    lastCheckedAtEpochMillis = null,
                ),
                graph.library.get(m1),
            )
            // The record of a title with nothing known: every null is its sentinel and reads back as null, and the original cover
            // stands in for the custom one the file points at.
            assertEquals(
                LibraryEntry(
                    series = m2,
                    sourceLabel = "Source A",
                    title = "Vagabond",
                    subtitle = null,
                    coverUrl = "https://a.example/covers/vagabond.jpg",
                    imageHeaders = null,
                    genres = emptyList(),
                    contentRating = null,
                    status = null,
                    medium = null,
                    knownChapterCount = null,
                    newChapterCount = 0,
                    pinned = false,
                    trackerScore = null,
                    latestChapterAtEpochMillis = null,
                    addedAtEpochMillis = millis("2026-01-06T10:00:00.000Z"),
                    updatedAtEpochMillis = millis("2026-01-06T10:00:00.000Z"),
                    categoryIds = emptySet(),
                    lastCheckedAtEpochMillis = null,
                ),
                graph.library.get(m2),
            )
            // A manga id with colons keeps them, a score of zero is a score, and a novel history row makes the title a novel.
            assertEquals(
                LibraryEntry(
                    series = colon,
                    sourceLabel = "Source B",
                    title = "Colon: The Title",
                    subtitle = "Completed",
                    coverUrl = null,
                    imageHeaders = null,
                    genres = listOf("Fantasy"),
                    contentRating = ContentRating.Unknown,
                    status = "Completed",
                    medium = SourceMedium.Novel,
                    knownChapterCount = 12,
                    newChapterCount = 0,
                    pinned = false,
                    trackerScore = 0.0,
                    latestChapterAtEpochMillis = millis("2025-12-31T23:59:59.000Z"),
                    addedAtEpochMillis = millis("2026-01-07T11:00:00.000Z"),
                    updatedAtEpochMillis = millis("2026-01-08T12:00:00.000Z"),
                    categoryIds = setOf("cat-fav"),
                    lastCheckedAtEpochMillis = null,
                ),
                graph.library.get(colon),
            )
            assertEquals(ContentRating.Restricted, graph.library.get(m4)?.contentRating)
            assertEquals(true, graph.library.get(m4)?.pinned)
            assertEquals(9.0, graph.library.get(m4)?.trackerScore)
            assertEquals(setOf("cat-reading"), graph.library.get(m4)?.categoryIds)
            assertEquals(setOf("ext:m1", "ext:m2", "src2:slug:with:colon", "ext:m4"), graph.library.observeSavedKeys().first())
        }

    @Test
    fun `the counts of a card are the library's own result from the marks and the history the file brought`() =
        flowTest { graph ->
            Mapper(graph).import(DartBackup.TEXT)

            val rows =
                graph.pages
                    .rows(listOf(m1, m2, colon, m4))
                    .ok()
                    .associateBy { it.series }
            // Two chapters read and the open chapter 3.5 half way: (2 + 0.5) of 40.
            val berserk = rows.getValue(m1)
            assertEquals(2, berserk.readCount)
            assertEquals(38, berserk.unreadCount)
            assertEquals(millis("2026-02-05T21:30:00.000Z"), berserk.lastReadAtEpochMillis)
            assertEquals(62, berserk.progressPermille)
            // Nothing read and no total: no progress, no unread.
            val vagabond = rows.getValue(m2)
            assertEquals(0, vagabond.readCount)
            assertEquals(0, vagabond.unreadCount)
            assertNull(vagabond.progressPermille)
            // A history row is a place and not a finished chapter: a quarter of the first of twelve.
            assertEquals(20, rows.getValue(colon).progressPermille)
            assertEquals(millis("2026-02-07T07:00:00.000Z"), rows.getValue(colon).lastReadAtEpochMillis)
            // Every chapter read: finished.
            val monster = rows.getValue(m4)
            assertEquals(18, monster.readCount)
            assertEquals(0, monster.unreadCount)
            assertEquals(1000, monster.progressPermille)
            assertEquals(0L, graph.sql.inconsistentTitles())
        }

    @Test
    fun `the categories keep their ids options and clocks and the deleted one is dropped`() =
        flowTest { graph ->
            Mapper(graph).import(DartBackup.TEXT)

            val summaries = graph.categories.summaries.first()
            assertEquals(
                listOf(
                    Category(
                        id = "cat-reading",
                        name = "Reading",
                        sortOrder = 0,
                        updatedAtEpochMillis = millis("2026-01-02T10:00:00.000Z"),
                        trackUpdates = true,
                        sortMode = CategorySortMode.LibraryDefault,
                        sortDescending = false,
                        showInLibrary = true,
                    ),
                    Category(
                        id = "cat-fav",
                        name = "Favorites",
                        sortOrder = 1,
                        updatedAtEpochMillis = millis("2026-01-03T11:30:00.500Z"),
                        trackUpdates = false,
                        sortMode = CategorySortMode.Title,
                        sortDescending = true,
                        showInLibrary = false,
                    ),
                ),
                summaries.map { it.category },
            )
            assertEquals(listOf(2, 2), summaries.map { it.titleCount })
            assertEquals(1, graph.categories.uncategorizedCount.first())
        }

    @Test
    fun `the manual order of a shelf becomes the placed order of its members and an id that is not a member is ignored`() =
        flowTest { graph ->
            Mapper(graph).import(DartBackup.TEXT)
            val page =
                graph.pages
                    .page(LibraryQuery(scope = LibraryScope.Shelf("cat-fav"), order = LibraryOrder.Custom(descending = false)), null, 60)
                    .ok()

            // The file lists the colon title before Berserk, the opposite of the title order, and an id that is on no shelf.
            assertEquals(listOf(colon, m1), page.rows.map { it.series })
            assertNull(page.next)
            // A shelf without a manual order lists by title, and a pinned title leads it.
            val reading =
                graph.pages
                    .page(
                        LibraryQuery(scope = LibraryScope.Shelf("cat-reading"), order = LibraryOrder.Custom(descending = false)),
                        null,
                        60,
                    ).ok()
            assertEquals(listOf(m4, m1), reading.rows.map { it.series })
        }

    @Test
    fun `a history entry is a row with its labels clocks and reading time and one without a chapter id is dropped`() =
        flowTest { graph ->
            Mapper(graph).import(DartBackup.TEXT)

            val records = graph.history.records.first()

            assertEquals(
                listOf(
                    HistoryRecord(
                        series = colon,
                        chapterId = "v2",
                        sourceLabel = "Source B",
                        title = "Colon: The Title",
                        chapterLabel = "Volume 2",
                        chapterIndex = 1,
                        chapterNumber = null,
                        progressFraction = 0.25,
                        timeReadMs = 30_000L,
                        isNovel = true,
                        timestampEpochMillis = millis("2026-02-07T07:00:00.000Z"),
                        updatedAtEpochMillis = millis("2026-02-07T07:00:00.000Z"),
                        coverUrl = null,
                        contentRating = null,
                    ),
                    HistoryRecord(
                        series = m1,
                        chapterId = "c3",
                        sourceLabel = "Source A",
                        title = "Berserk",
                        chapterLabel = "Chapter 3.5",
                        chapterIndex = 36,
                        chapterNumber = 3.5,
                        progressFraction = 0.5,
                        timeReadMs = 45_000L,
                        isNovel = false,
                        timestampEpochMillis = millis("2026-02-05T21:30:00.000Z"),
                        updatedAtEpochMillis = millis("2026-02-05T21:31:00.000Z"),
                        coverUrl = null,
                        contentRating = null,
                    ),
                    HistoryRecord(
                        series = m1,
                        chapterId = "c1",
                        sourceLabel = "Source A",
                        title = "Berserk",
                        chapterLabel = "Chapter 1",
                        chapterIndex = 39,
                        chapterNumber = 1.0,
                        progressFraction = 1.0,
                        timeReadMs = 120_000L,
                        isNovel = false,
                        timestampEpochMillis = millis("2026-02-01T20:00:00.000Z"),
                        updatedAtEpochMillis = millis("2026-02-01T20:05:00.000Z"),
                        coverUrl = "https://a.example/covers/m1.jpg",
                        contentRating = null,
                    ),
                ),
                records,
            )
            // The reading time of the rows and the banked time the history store carried.
            assertEquals(120_000L + 45_000L + 30_000L + 9_000L, graph.history.totalTimeReadMs.first())
            assertEquals("c3", graph.history.anchorFor(m1)?.chapterId)
        }

    @Test
    fun `the read chapters keyed by extension and manga are marks with a read time of zero and cover titles that are not saved`() =
        flowTest { graph ->
            Mapper(graph).import(DartBackup.TEXT)

            assertEquals(
                setOf("c1", "c2"),
                graph.readMarks
                    .observe(m1)
                    .first()
                    .readChapterIds,
            )
            assertEquals(
                18,
                graph.readMarks
                    .observe(m4)
                    .first()
                    .readChapterIds.size,
            )
            assertEquals(
                setOf("u1"),
                graph.readMarks
                    .observe(SeriesRef("other", "unsaved"))
                    .first()
                    .readChapterIds,
            )
            assertEquals(21L, graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity"))
            assertEquals(0L, graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity WHERE readAtEpochMillis != 0"))
        }

    @Test
    fun `importing the same file into a library that has it already adds nothing`() =
        flowTest { graph ->
            Mapper(graph).import(DartBackup.TEXT)
            val before = graph.sql.scalar("SELECT COUNT(*) FROM libraryEntryEntity")

            // Adding a saved title is a no-op in the library, and a mark that is there is not added twice.
            graph.library.add(NewLibraryEntry(m1, "Source A", "Berserk")).ok()
            graph.readMarks.markRead(m1, listOf("c1", "c2"), ReadOrigin.Backfill).ok()

            assertEquals(before, graph.sql.scalar("SELECT COUNT(*) FROM libraryEntryEntity"))
            assertEquals(40, graph.library.get(m1)?.knownChapterCount)
            assertEquals(2L, graph.sql.scalar("SELECT readCount FROM libraryEntryEntity WHERE mangaId = 'm1'"))
        }
}
