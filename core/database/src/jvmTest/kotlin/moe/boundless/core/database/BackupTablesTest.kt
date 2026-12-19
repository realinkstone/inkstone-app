package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Migration 5 and the queries of the backup slice: the two new tables and the history, mark and bank queries a restore uses. */
class BackupTablesTest {
    private val recording = RecordingSqlDriver(createInMemoryDriver())
    private val database = BoundlessDatabase(recording)
    private val links = database.trackingLinkEntityQueries
    private val numbers = database.importedChapterNumberEntityQueries
    private val history = database.readingHistoryEntityQueries
    private val backup = database.historyBackupQueries
    private val marks = database.readChapterEntityQueries
    private val bank = database.historyBankEntityQueries

    @AfterTest
    fun close() = recording.close()

    private fun link(
        manga: String,
        tracker: String = "anilist",
        source: String = "src",
        media: String = "1",
    ) = links.insertLink(source, manga, tracker, media, 10L)

    private fun opened(
        manga: String,
        chapter: String,
        at: Long,
        time: Long = 0L,
        cover: String? = "cover",
        index: Long = 3L,
        rating: String? = "mature",
    ) = history.insertEntry("src", manga, chapter, "Src", "T", "Chapter $chapter", index, 1.0, 0.5, time, 0L, at, at, cover, rating)

    private fun schemaOf(driver: SqlDriver): Map<String, String> {
        val out = linkedMapOf<String, String>()
        driver.executeQuery(
            null,
            "SELECT name, sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' ORDER BY name",
            { cursor ->
                while (cursor.next().value) out[cursor.getString(0).orEmpty()] = cursor.getString(1).orEmpty()
                QueryResult.Unit
            },
            0,
        )
        return out
    }

    @Test
    fun `an install at version five upgrades to the schema of a fresh install and keeps its rows`() {
        val upgraded = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(upgraded, 1, 5)
        upgraded.execute(null, "INSERT INTO savedRepoEntity (url, name, addedAtEpochMillis) VALUES ('https://repo', 'Repo', 5)", 0)
        BoundlessDatabase.Schema.migrate(upgraded, 5, BoundlessDatabase.Schema.version)
        val fresh = createInMemoryDriver()

        assertEquals(schemaOf(fresh), schemaOf(upgraded))
        assertEquals(listOf("https://repo"), upgraded.column("SELECT url FROM savedRepoEntity"))
        upgraded.close()
        fresh.close()
    }

    @Test
    fun `migration five creates both tables`() {
        val schema = schemaOf(createInMemoryDriver())

        // Migration 6 (the removed titles) made the version 7; LibraryMigrationTest holds that one.
        assertTrue(BoundlessDatabase.Schema.version >= 6L)
        assertTrue("trackingLinkEntity" in schema)
        assertTrue("importedChapterNumberEntity" in schema)
    }

    @Test
    fun `a link is kept when the key is already there even with another media id`() {
        link("m1", media = "first")
        link("m1", media = "second")

        assertEquals("first", links.selectForSeries("src", "m1").executeAsOne().trackerMediaId)
        assertEquals(1L, links.countAll().executeAsOne())
    }

    @Test
    fun `one title can link several trackers and two sources can share a manga id`() {
        link("m1", tracker = "anilist")
        link("m1", tracker = "mal")
        link("m1", source = "other")

        assertEquals(listOf("anilist", "mal"), links.selectForSeries("src", "m1").executeAsList().map { it.tracker })
        assertEquals(3L, links.countAll().executeAsOne())
        assertEquals(1L, links.isLinked("other", "m1", "anilist").executeAsOne())
        assertEquals(0L, links.isLinked("other", "m1", "mal").executeAsOne())
    }

    @Test
    fun `the linked titles list each title once`() {
        link("m1", tracker = "anilist")
        link("m1", tracker = "mal")
        link("m2")

        assertEquals(
            listOf("m1", "m2"),
            links
                .selectLinkedTitles()
                .executeAsList()
                .map { it.mangaId }
                .sorted(),
        )
    }

    @Test
    fun `link pages walk the key order with no gap and no repeat`() {
        for (manga in listOf("a", "b", "c")) for (tracker in listOf("anilist", "kitsu", "mal")) link(manga, tracker)
        val all = links.selectAll().executeAsList().map { Triple(it.sourceId, it.mangaId, it.tracker) }

        val seen = ArrayList<Triple<String, String, String>>()
        var page = links.firstPage(4L).executeAsList()
        while (page.isNotEmpty()) {
            seen += page.map { Triple(it.sourceId, it.mangaId, it.tracker) }
            val last = page.last()
            page = links.pageAfter(last.sourceId, last.mangaId, last.tracker, 4L).executeAsList()
        }

        assertEquals(all, seen)
        assertEquals(9, seen.size)
    }

    @Test
    fun `the link page query is one index range with no sort`() {
        links.pageAfter("src", "m1", "anilist", 500L).executeAsList()

        val plan = recording.planOfLastQuery()
        assertTrue("SEARCH" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `an imported number is stored once and a union adds only the new ones`() {
        numbers.insertNumber("src", "m1", 1000L)
        numbers.insertNumber("src", "m1", 1000L)
        numbers.insertNumber("src", "m1", 2500L)
        numbers.insertNumber("src", "m2", 1000L)

        assertEquals(listOf(1000L, 2500L), numbers.selectForSeries("src", "m1").executeAsList())
        assertEquals(3L, numbers.countAll().executeAsOne())
    }

    @Test
    fun `number title pages never split a title and never sort`() {
        for (manga in listOf("a", "b", "c", "d", "e")) for (key in listOf(1000L, 2000L, 3000L)) numbers.insertNumber("src", manga, key)

        val first = numbers.firstTitles(2L).executeAsList()
        val second = numbers.titlesAfter(first.last().sourceId, first.last().mangaId, 2L).executeAsList()
        val third = numbers.titlesAfter(second.last().sourceId, second.last().mangaId, 2L).executeAsList()

        assertEquals(listOf("a", "b"), first.map { it.mangaId })
        assertEquals(listOf("c", "d"), second.map { it.mangaId })
        assertEquals(listOf("e"), third.map { it.mangaId })
        assertTrue("TEMP B-TREE" !in recording.planOfLastQuery())
    }

    @Test
    fun `read mark title pages and ids come in key order`() {
        for (manga in listOf("a", "b", "c")) for (chapter in listOf("z", "m", "a")) marks.insertRead("src", manga, chapter, 0L)

        val first = backup.firstMarkTitles(2L).executeAsList()
        val second = backup.markTitlesAfter(first.last().sourceId, first.last().mangaId, 2L).executeAsList()

        assertEquals(listOf("a", "b"), first.map { it.mangaId })
        assertEquals(listOf("c"), second.map { it.mangaId })
        assertEquals(listOf("a", "m", "z"), backup.markIdsOf("src", "a").executeAsList())
        assertEquals(9L, backup.countReadMarks().executeAsOne())
    }

    @Test
    fun `the mark title page walks the primary key without a sort`() {
        marks.insertRead("src", "a", "1", 0L)

        backup.markTitlesAfter("src", "a", 100L).executeAsList()

        val plan = recording.planOfLastQuery()
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `replacing a row from a file keeps the cover the index and the rating and the larger time`() {
        opened("m1", "c1", at = 10L, time = 500L)

        backup.replaceFromFile("New", "Newer", "Chapter 1b", 2.0, 0.9, 100L, 1L, 20L, 21L, "src", "m1", "c1")

        val row = history.selectOne("src", "m1", "c1").executeAsOne()
        assertEquals("New", row.sourceLabel)
        assertEquals("Newer", row.title)
        assertEquals("Chapter 1b", row.subtitle)
        assertEquals(2.0, row.chapterNumber)
        assertEquals(0.9, row.progressFraction)
        assertEquals(500L, row.timeReadMs)
        assertEquals(1L, row.isNovel)
        assertEquals(20L, row.timestampEpochMillis)
        assertEquals(21L, row.updatedAtEpochMillis)
        assertEquals("cover", row.coverUrl)
        assertEquals(3L, row.chapterIndex)
        assertEquals("mature", row.contentRating)
    }

    @Test
    fun `replacing a row takes the file time when it is the larger`() {
        opened("m1", "c1", at = 10L, time = 50L)

        backup.replaceFromFile("S", "T", "C", null, 0.1, 900L, 0L, 20L, 20L, "src", "m1", "c1")

        assertEquals(900L, history.selectOne("src", "m1", "c1").executeAsOne().timeReadMs)
        assertNull(history.selectOne("src", "m1", "c1").executeAsOne().chapterNumber)
    }

    @Test
    fun `the history keys carry the time of every row and the export lists newest first`() {
        opened("m1", "c1", at = 10L)
        opened("m1", "c2", at = 30L)
        opened("m2", "c1", at = 20L)

        assertEquals(
            setOf(10L, 20L, 30L),
            backup
                .selectKeys()
                .executeAsList()
                .map { it.timestampEpochMillis }
                .toSet(),
        )
        assertEquals(listOf(30L, 20L, 10L), backup.selectAllForExport().executeAsList().map { it.timestampEpochMillis })
    }

    @Test
    fun `the bank is set and added to with the one row`() {
        assertEquals(0L, bank.selectBank().executeAsOne())
        bank.setBank(700L)
        bank.addToBank(50L)

        assertEquals(750L, bank.selectBank().executeAsOne())
    }
}
