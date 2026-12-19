package moe.boundless.core.database

import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the tables of migration 3 hold and enforce, through the queries the data layer uses. */
class LibraryTablesTest {
    private val driver = createInMemoryDriver()
    private val database = BoundlessDatabase(driver)
    private val entries = database.libraryEntryEntityQueries
    private val categories = database.libraryCategoryEntityQueries
    private val membership = database.libraryEntryCategoryEntityQueries
    private val marks = database.readChapterEntityQueries
    private val history = database.readingHistoryEntityQueries
    private val bank = database.historyBankEntityQueries
    private val estimates = database.releaseEstimateEntityQueries
    private val status = database.libraryUpdateStatusEntityQueries

    @AfterTest
    fun close() = driver.close()

    private fun save(
        manga: String,
        source: String = "src",
        title: String = "Title $manga",
        known: Long = -1L,
    ) = entries.insertEntry(
        sourceId = source,
        mangaId = manga,
        sourceLabel = source,
        title = title,
        titleKey = title.lowercase(),
        subtitle = null,
        coverUrl = null,
        imageHeadersJson = null,
        genresJson = "[]",
        contentRating = null,
        status = null,
        medium = null,
        knownChapterCount = known,
        newChapterCount = 0L,
        pinned = 0L,
        trackerScore = -1.0,
        latestChapterAtEpochMillis = 0L,
        addedAtEpochMillis = 10L,
        updatedAtEpochMillis = 10L,
        readCount = 0L,
        unreadCount = 0L,
        lastReadAtEpochMillis = 0L,
        progressPermille = null,
        lastCheckedAtEpochMillis = 0L,
    )

    private fun category(
        id: String,
        name: String = id,
        order: Long = 0L,
    ) = categories.insertCategory(id, name, name.lowercase(), order, 1L, 1L, "libraryDefault", 0L, 1L)

    private fun opened(
        manga: String,
        chapter: String,
        number: Double?,
        at: Long,
    ) = history.insertEntry("src", manga, chapter, "Src", "T", "Chapter $chapter", 0L, number, 0.5, 0L, 0L, at, at, null, null)

    @Test
    fun `a saved title keeps the Flutter key and starts with zero counts`() {
        save("m1")

        val row = entries.selectByKey("src", "m1").executeAsOne()

        assertEquals("Title m1", row.title)
        assertEquals(0L, row.readCount)
        assertEquals(0L, row.pinned)
        assertEquals(-1.0, row.trackerScore)
        assertEquals(-1L, row.knownChapterCount)
        assertNull(row.progressPermille)
    }

    @Test
    fun `saving a title twice keeps the first row`() {
        save("m1", title = "First")
        save("m1", title = "Second")

        assertEquals("First", entries.selectByKey("src", "m1").executeAsOne().title)
        assertEquals(1L, entries.countAll().executeAsOne())
    }

    @Test
    fun `the same manga id under two sources is two titles`() {
        save("m1", source = "a")
        save("m1", source = "b")

        assertEquals(2L, entries.countAll().executeAsOne())
        assertEquals(1L, entries.isSaved("a", "m1").executeAsOne())
        assertEquals(0L, entries.isSaved("c", "m1").executeAsOne())
    }

    @Test
    fun `a missing title and a title with no total are told apart`() {
        save("m1")

        assertNull(entries.selectChapterCounts("src", "gone").executeAsOneOrNull())
        assertEquals(-1L, entries.selectChapterCounts("src", "m1").executeAsOne().knownChapterCount)
    }

    @Test
    fun `source options count titles most first`() {
        save("1", source = "a")
        save("2", source = "b")
        save("3", source = "b")

        val options = entries.selectSourceOptions().executeAsList()

        assertEquals(listOf("b" to 2L, "a" to 1L), options.map { it.sourceId to it.titleCount })
    }

    @Test
    fun `two shelves never share a name ignoring case`() {
        category("c1", name = "Action")

        assertFailsWith<Exception> { category("c2", name = "action") }
    }

    @Test
    fun `shelves list in rail order`() {
        category("b", order = 1)
        category("a", order = 0)
        category("c", order = 2)

        assertEquals(listOf("a", "b", "c"), categories.selectAll().executeAsList().map { it.id })
        assertEquals(3L, categories.nextSortOrder().executeAsOne())
    }

    @Test
    fun `filing a title twice on one shelf keeps one membership`() {
        save("m1")
        category("c1")

        membership.insertMembership("c1", "src", "m1", null)
        membership.insertMembership("c1", "src", "m1", 4L)

        assertEquals(listOf("c1"), membership.selectCategoryIdsFor("src", "m1").executeAsList())
    }

    @Test
    fun `titles per shelf and titles on no shelf are counted`() {
        save("m1")
        save("m2")
        save("m3")
        category("c1")
        category("c2")
        membership.insertMembership("c1", "src", "m1", null)
        membership.insertMembership("c1", "src", "m2", null)
        membership.insertMembership("c2", "src", "m2", null)

        val counts = membership.selectCounts().executeAsList().associate { it.categoryId to it.titleCount }

        assertEquals(mapOf("c1" to 2L, "c2" to 1L), counts)
        assertEquals(1L, membership.countUncategorized().executeAsOne())
    }

    @Test
    fun `a shelf order lists placed titles first by position then the rest`() {
        save("a")
        save("b")
        save("c")
        category("c1")
        membership.insertMembership("c1", "src", "a", null)
        membership.insertMembership("c1", "src", "b", 1L)
        membership.insertMembership("c1", "src", "c", 0L)

        val order = membership.selectOrderedKeys("c1").executeAsList().map { it.mangaId }

        assertEquals(listOf("c", "b", "a"), order)
    }

    @Test
    fun `with foreign keys on deleting a shelf removes its memberships and a title removes its own`() {
        driver.run("PRAGMA foreign_keys = ON")
        save("m1")
        save("m2")
        category("c1")
        membership.insertMembership("c1", "src", "m1", null)
        membership.insertMembership("c1", "src", "m2", null)

        entries.deleteByKey("src", "m1")
        assertEquals(listOf("m2"), driver.column("SELECT mangaId FROM libraryEntryCategoryEntity"))

        categories.deleteById("c1")
        assertTrue(driver.column("SELECT mangaId FROM libraryEntryCategoryEntity").isEmpty())
    }

    @Test
    fun `with foreign keys on a membership of a missing shelf or title is refused`() {
        driver.run("PRAGMA foreign_keys = ON")
        save("m1")
        category("c1")

        assertFailsWith<Exception> { membership.insertMembership("nope", "src", "m1", null) }
        assertFailsWith<Exception> { membership.insertMembership("c1", "src", "nope", null) }
    }

    @Test
    fun `a read mark is stored once and counts per series`() {
        marks.insertRead("src", "m1", "c1", 5L)
        marks.insertRead("src", "m1", "c1", 9L)
        marks.insertRead("src", "m1", "c2", 5L)
        marks.insertRead("src", "m2", "c1", 5L)

        assertEquals(2L, marks.countForSeries("src", "m1").executeAsOne())
        assertEquals(listOf("c1", "c2"), marks.selectIdsForSeries("src", "m1").executeAsList().sorted())
        assertEquals(1L, marks.isRead("src", "m1", "c1").executeAsOne())
        assertEquals(0L, marks.isRead("src", "m1", "c9").executeAsOne())
    }

    @Test
    fun `a read mark belongs to a title whether or not it is saved`() {
        marks.insertRead("src", "unsaved", "c1", 5L)

        assertEquals(1L, marks.countForSeries("src", "unsaved").executeAsOne())
        assertEquals(0L, entries.isSaved("src", "unsaved").executeAsOne())
    }

    @Test
    fun `history keeps one row per chapter and a reread replaces it`() {
        opened("m1", "c1", 1.0, at = 100)
        opened("m1", "c1", 1.0, at = 900)

        val rows = history.selectForSeries("src", "m1").executeAsList()

        assertEquals(1, rows.size)
        assertEquals(900L, rows.single().timestampEpochMillis)
    }

    @Test
    fun `the furthest row is the highest number and the newest of equals`() {
        opened("m1", "late", 1.0, at = 900)
        opened("m1", "far", 5.0, at = 100)
        opened("m1", "alsoFar", 5.0, at = 300)
        opened("m1", "blank", null, at = 950)

        assertEquals("alsoFar", history.selectFurthestForSeries("src", "m1").executeAsOne().chapterId)
        assertEquals("blank", history.selectNewestForSeries("src", "m1").executeAsOne().chapterId)
    }

    @Test
    fun `with no chapter numbers at all the furthest row is the newest`() {
        opened("m1", "a", null, at = 100)
        opened("m1", "b", null, at = 300)

        assertEquals("b", history.selectFurthestForSeries("src", "m1").executeAsOne().chapterId)
    }

    @Test
    fun `history lists newest first and rows past the cap come oldest last`() {
        opened("m1", "a", 1.0, at = 100)
        opened("m2", "b", 1.0, at = 300)
        opened("m3", "c", 1.0, at = 200)

        assertEquals(listOf("b", "c", "a"), history.selectAllRecent().executeAsList().map { it.chapterId })
        assertEquals(listOf("a"), history.selectOldestBeyond(2L).executeAsList().map { it.chapterId })
    }

    @Test
    fun `adding reading time adds to the row of that chapter only`() {
        opened("m1", "a", 1.0, at = 100)
        opened("m1", "b", 2.0, at = 200)

        history.addReadingTime(5_000L, "src", "m1", "a")
        history.addReadingTime(2_000L, "src", "m1", "a")

        assertEquals(7_000L, history.selectOne("src", "m1", "a").executeAsOne().timeReadMs)
        assertEquals(0L, history.selectOne("src", "m1", "b").executeAsOne().timeReadMs)
    }

    @Test
    fun `the bank starts at zero without a row and accumulates`() {
        assertEquals(0L, bank.selectBank().executeAsOne())

        bank.addToBank(1_500L)
        bank.addToBank(500L)
        assertEquals(2_000L, bank.selectBank().executeAsOne())

        bank.setBank(0L)
        assertEquals(0L, bank.selectBank().executeAsOne())
        assertEquals(1, driver.column("SELECT COUNT(*) FROM historyBankEntity").single().toInt())
    }

    @Test
    fun `there is one update status row and a second id is refused`() {
        status.upsert(10L, "Manual", 5L, 1L, 2L, 0L, 0L, 0L, 0L, 900L, "{}")
        status.upsert(20L, "Background", 6L, 0L, 0L, 1L, 0L, 0L, 0L, null, "{}")

        val row = status.select().executeAsOne()

        assertEquals(20L, row.atEpochMillis)
        assertEquals("Background", row.triggerName)
        assertNull(row.durationMs)
        assertFailsWith<Exception> {
            driver.run(
                "INSERT INTO libraryUpdateStatusEntity (id, atEpochMillis, triggerName, checked, skipped, updated, failed) VALUES (1, 1, 'x', 0, 0, 0, 0)",
            )
        }
    }

    @Test
    fun `a release estimate belongs to a saved title and goes with it`() {
        driver.run("PRAGMA foreign_keys = ON")
        save("m1")
        estimates.upsert("src", "m1", 86_400_000L, 5_000L, 6L, "High", 0L, 0L)
        assertEquals(5_000L, estimates.selectForSeries("src", "m1").executeAsOne().nextExpectedAtEpochMillis)

        entries.deleteByKey("src", "m1")

        assertNull(estimates.selectForSeries("src", "m1").executeAsOneOrNull())
    }

    @Test
    fun `every saved title lists its list key from the index`() {
        save("m1", source = "a")
        save("m2", source = "b")

        val keys = entries.selectAllKeys().executeAsList()

        assertEquals(setOf("a:m1", "b:m2"), keys.toSet())
    }

    @Test
    fun `a manga id with a colon keeps the key as source colon manga`() {
        save("series:12", source = "a")

        assertEquals(listOf("a:series:12"), entries.selectAllKeys().executeAsList())
    }

    @Test
    fun `touching a title moves only its updated time`() {
        save("m1")
        save("m2")

        entries.touch(777L, "src", "m1")

        assertEquals(777L, entries.selectByKey("src", "m1").executeAsOne().updatedAtEpochMillis)
        assertEquals(10L, entries.selectByKey("src", "m2").executeAsOne().updatedAtEpochMillis)
    }

    @Test
    fun `a history row keeps the rating of the title it was read from`() {
        history.insertEntry("src", "m1", "c1", "Src", "T", "Chapter 1", 0L, 1.0, 0.5, 0L, 0L, 5L, 5L, null, "mature")
        opened("m2", "c1", 1.0, at = 6)

        assertEquals("mature", history.selectOne("src", "m1", "c1").executeAsOne().contentRating)
        assertNull(history.selectOne("src", "m2", "c1").executeAsOne().contentRating)
    }

    // The Library holder runs its pages again when a table a page reads is written. SQLDelight tells a listener on a table name
    // after each committed write, so the three names below are all the data layer needs to watch (`LibraryPages.changes`).

    private fun watchedTicks(): () -> Int {
        var ticks = 0
        driver.addListener("libraryEntryEntity", "libraryCategoryEntity", "libraryEntryCategoryEntity", listener = { ticks++ })
        return { ticks }
    }

    @Test
    fun `every write that can change a page notifies a watcher of the three library tables`() {
        val ticks = watchedTicks()
        val writes: List<Pair<String, () -> Unit>> =
            listOf(
                "save" to { save("m1") },
                "pin" to { entries.setPinned(1L, "src", "m1") },
                "read stats" to { entries.updateReadStats(2L, 0L, 99L, 100L, "src", "m1") },
                "chapter counts" to { entries.updateChapterCounts(20L, 3L, 18L, 100L, "src", "m1") },
                "checked" to { entries.markChecked(50L, "src", "m1") },
                "clear new chapters" to { entries.clearNewChapters("src", "m1") },
                "touch" to { entries.touch(60L, "src", "m1") },
                "new shelf" to { category("c1") },
                "rename shelf" to { categories.rename("Mine", "mine", 70L, "c1") },
                "shelf order" to { categories.setSortOrder(3L, 71L, "c1") },
                "shelf options" to { categories.setOptions(0L, "title", 1L, 0L, "c1") },
                "file a title" to { membership.insertMembership("c1", "src", "m1", null) },
                "place a title" to { membership.setPosition(0L, "c1", "src", "m1") },
                "clear positions" to { membership.clearPositions("c1") },
                "unfile a title" to { membership.deleteMembership("c1", "src", "m1") },
                "delete a shelf" to { categories.deleteById("c1") },
                "remove a title" to { entries.deleteByKey("src", "m1") },
            )

        for ((name, write) in writes) {
            val before = ticks()
            write()
            assertTrue(ticks() > before, "$name did not notify")
        }
    }

    @Test
    fun `a write of history or read marks alone does not notify a watcher of the library tables`() {
        val ticks = watchedTicks()

        marks.insertRead("src", "m1", "c1", 5L)
        opened("m1", "c1", 1.0, at = 100)
        bank.addToBank(10L)

        assertEquals(0, ticks())
    }
}
