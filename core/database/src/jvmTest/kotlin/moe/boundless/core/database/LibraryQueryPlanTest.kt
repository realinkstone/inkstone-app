package moe.boundless.core.database

import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * ADR 0008: a query that filters or sorts has an index, checked with `EXPLAIN QUERY PLAN`. The fixed queries are the ones
 * SQLDelight generated, explained as they were sent. The Library page shapes are text here, because `LibraryPageSql` of
 * data/library builds them from closed enums (a `.sq` file cannot choose its ORDER BY): the shapes below are the ones it
 * must emit, and its own tests hold it to them.
 *
 * An unfiltered page never sorts. A filtered page keeps the index of its sort and tests each row it walks (a residual
 * predicate: the progress chips, the status filter, the Type filter and the search have no index of their own, because an
 * index per filter and sort pair cannot be kept), except the source filter, which may read the members of its sources from
 * `libraryBySource` and sort only those. `LibraryPageBudgetTest` holds the cost of each to its budget.
 */
class LibraryQueryPlanTest {
    private val driver = RecordingSqlDriver(createInMemoryDriver())
    private val database = BoundlessDatabase(driver)

    @AfterTest
    fun close() = driver.close()

    private fun noScan(plan: String) {
        assertTrue("TEMP B-TREE" !in plan, plan)
        assertTrue("SCAN" !in plan || "USING" in plan, plan)
    }

    // Keyset pages: each indexed sort, in both directions, is one range scan of its own index and never sorts.

    private val sorts =
        mapOf(
            "titleKey" to "libraryByTitle",
            "addedAtEpochMillis" to "libraryByAdded",
            "lastReadAtEpochMillis" to "libraryByLastRead",
            "latestChapterAtEpochMillis" to "libraryByUpdated",
            "unreadCount" to "libraryByUnread",
            "newChapterCount" to "libraryByNew",
            "knownChapterCount" to "libraryByChapters",
            "trackerScore" to "libraryByScore",
        )

    private fun page(
        key: String,
        descending: Boolean,
        extraWhere: String = "",
    ): String {
        val cmp = if (descending) "<" else ">"
        val dir = if (descending) "DESC" else "ASC"
        // The title sort has no separate key: its key is the first term of the tie break.
        val keys = if (key == "titleKey") "titleKey, sourceId, mangaId" else "$key, titleKey, sourceId, mangaId"
        val marks = keys.split(",").joinToString(", ") { "?" }
        val order = keys.split(",").joinToString(", ") { "${it.trim()} $dir" }
        return "SELECT * FROM libraryEntryEntity e WHERE pinned = 0 $extraWhere AND ($keys) $cmp ($marks) ORDER BY $order LIMIT 60"
    }

    private fun cursorFor(key: String): Array<Any?> = if (key == "titleKey") arrayOf("", "", "") else arrayOf(0L, "", "", "")

    @Test
    fun `every indexed sort pages ascending and descending by its own index without sorting`() {
        for ((key, index) in sorts) {
            for (descending in listOf(false, true)) {
                val plan = driver.plan(page(key, descending), *cursorFor(key))

                assertTrue(index in plan, "$key descending=$descending: $plan")
                assertTrue("TEMP B-TREE" !in plan, "$key descending=$descending: $plan")
            }
        }
    }

    @Test
    fun `the first page of a sort has no keyset predicate and walks the same index`() {
        val plan =
            driver.plan(
                "SELECT * FROM libraryEntryEntity WHERE pinned = 0 ORDER BY titleKey ASC, sourceId ASC, mangaId ASC LIMIT 60",
            )

        assertTrue("libraryByTitle" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `uncategorized titles page by the sort index and probe the membership index once a title`() {
        val plan =
            driver.plan(
                page(
                    "titleKey",
                    false,
                    "AND NOT EXISTS (SELECT 1 FROM libraryEntryCategoryEntity m WHERE m.sourceId = e.sourceId AND m.mangaId = e.mangaId)",
                ),
                "",
                "",
                "",
            )

        assertTrue("libraryByTitle" in plan, plan)
        assertTrue("libraryMembershipByTitle" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `a shelf pages from its own members and sorts only those`() {
        val plan =
            driver.plan(
                "SELECT e.* FROM libraryEntryCategoryEntity m JOIN libraryEntryEntity e " +
                    "ON e.sourceId = m.sourceId AND e.mangaId = m.mangaId " +
                    "WHERE m.categoryId = ? AND e.pinned = 0 ORDER BY e.titleKey ASC, e.sourceId ASC, e.mangaId ASC LIMIT 60",
                "c1",
            )

        assertTrue("m USING PRIMARY KEY (categoryId=?)" in plan || "libraryMembershipByPosition" in plan, plan)
        assertTrue("SCAN e" !in plan, plan)
    }

    @Test
    fun `a shelf in its own order walks the position index`() {
        val plan =
            driver.plan(
                "SELECT e.* FROM libraryEntryCategoryEntity m JOIN libraryEntryEntity e " +
                    "ON e.sourceId = m.sourceId AND e.mangaId = m.mangaId " +
                    "WHERE m.categoryId = ? ORDER BY m.position IS NULL ASC, m.position ASC, e.titleKey ASC LIMIT 60",
                "c1",
            )

        assertTrue("m USING" in plan, plan)
        assertTrue("SCAN e" !in plan, plan)
    }

    @Test
    fun `the pinned titles come from the partial index`() {
        val plan = driver.plan("SELECT * FROM libraryEntryEntity WHERE pinned = 1")

        assertTrue("libraryPinnedOnly" in plan, plan)
    }

    @Test
    fun `the search scans the title index and not the table`() {
        val plan =
            driver.plan(
                "SELECT sourceId, mangaId FROM libraryEntryEntity WHERE titleKey LIKE ? ESCAPE '\\' " +
                    "ORDER BY titleKey, sourceId, mangaId LIMIT 60",
                "%solo%",
            )

        assertTrue("libraryByTitle" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `the continue rail walks the last read index backwards`() {
        val plan =
            driver.plan(
                "SELECT * FROM libraryEntryEntity WHERE (lastReadAtEpochMillis > 0 OR readCount > 0) " +
                    "AND NOT (knownChapterCount > 0 AND readCount >= knownChapterCount) " +
                    "ORDER BY lastReadAtEpochMillis DESC, titleKey DESC, sourceId DESC, mangaId DESC LIMIT 12",
            )

        assertTrue("libraryByLastRead" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `an update check takes the titles checked longest ago from the checked index`() {
        val plan = driver.plan("SELECT sourceId, mangaId FROM libraryEntryEntity ORDER BY lastCheckedAtEpochMillis, sourceId, mangaId")

        assertTrue("libraryByChecked" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `a title is found by its primary key`() {
        database.libraryEntryEntityQueries.selectByKey("s", "m").executeAsOneOrNull()

        val plan = driver.planOfLastQuery()
        assertTrue(("SEARCH" in plan && "USING INDEX" in plan) || "PRIMARY KEY" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `the source pills read a covering index`() {
        database.libraryEntryEntityQueries.selectSourceOptions().executeAsList()

        val plan = driver.planOfLastQuery()
        assertTrue("COVERING INDEX libraryBySource" in plan, plan)
    }

    @Test
    fun `the shelves of a title come from the membership index`() {
        database.libraryEntryCategoryEntityQueries.selectCategoryIdsFor("s", "m").executeAsList()

        val plan = driver.planOfLastQuery()
        assertTrue("libraryMembershipByTitle" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `titles per shelf are one covering scan of the primary key`() {
        database.libraryEntryCategoryEntityQueries.selectCounts().executeAsList()

        val plan = driver.planOfLastQuery()
        assertTrue("COVERING INDEX" in plan || "PRIMARY KEY" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan.replace("GROUP BY", ""), plan)
    }

    @Test
    fun `the shelf list walks the rail order index`() {
        database.libraryCategoryEntityQueries.selectAll().executeAsList()

        val plan = driver.planOfLastQuery()
        assertTrue("libraryCategoryByOrder" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `a name is looked up by its unique index`() {
        database.libraryCategoryEntityQueries.selectByNameKey("action").executeAsOneOrNull()

        val plan = driver.planOfLastQuery()
        assertTrue("libraryCategoryByName" in plan, plan)
    }

    @Test
    fun `the read marks of a series are a range of the primary key and never a scan`() {
        val marks = database.readChapterEntityQueries

        marks.selectIdsForSeries("s", "m").executeAsList()
        val ids = driver.planOfLastQuery()
        marks.countForSeries("s", "m").executeAsOne()
        val count = driver.planOfLastQuery()
        marks.isRead("s", "m", "c").executeAsOne()
        val one = driver.planOfLastQuery()

        for (plan in listOf(ids, count, one)) {
            assertTrue("PRIMARY KEY" in plan || "USING" in plan, plan)
            assertTrue("SCAN" !in plan, plan)
        }
    }

    @Test
    fun `history lists newest first from the recent index and a series from its own index`() {
        val history = database.readingHistoryEntityQueries

        history.selectAllRecent().executeAsList()
        val recent = driver.planOfLastQuery()
        history.selectNewestForSeries("s", "m").executeAsOneOrNull()
        val newest = driver.planOfLastQuery()
        history.selectForSeries("s", "m").executeAsList()
        val series = driver.planOfLastQuery()

        assertTrue("readingHistoryRecent" in recent, recent)
        assertTrue("TEMP B-TREE" !in recent, recent)
        assertTrue("readingHistoryBySeries" in newest, newest)
        assertTrue("TEMP B-TREE" !in newest, newest)
        assertTrue("SCAN" !in series, series)
    }

    @Test
    fun `the furthest row is found inside one series and never across the table`() {
        database.readingHistoryEntityQueries.selectFurthestForSeries("s", "m").executeAsOneOrNull()

        val plan = driver.planOfLastQuery()
        assertTrue("SEARCH" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `the ordered keys of a shelf walk the position index`() {
        database.libraryEntryCategoryEntityQueries.selectOrderedKeys("c").executeAsList()

        val plan = driver.planOfLastQuery()
        assertTrue("libraryMembershipByPosition" in plan, plan)
    }

    @Test
    fun `the saved keys are one covering scan with no table access`() {
        database.libraryEntryEntityQueries.selectAllKeys().executeAsList()

        val plan = driver.planOfLastQuery()
        assertTrue("COVERING INDEX" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    // Filtered pages: one case per chip and facet, on every sort.

    private val residualFilters =
        mapOf(
            "unread chip" to "readCount = 0",
            "started chip" to "readCount > 0 AND NOT (knownChapterCount > 0 AND readCount >= knownChapterCount)",
            "completed chip" to "knownChapterCount > 0 AND readCount >= knownChapterCount",
            "status" to "UPPER(status) IN ('CANCELLED', 'CANCELED', 'DROPPED')",
            "unknown status" to "(status IS NULL OR UPPER(status) NOT IN ('ONGOING', 'COMPLETED', 'HIATUS'))",
            "type comics" to "medium IS NOT 'novel'",
            "type novels" to "medium IN ('novel', 'both')",
            "search" to "titleKey LIKE '%0420%' ESCAPE '\\'",
        )

    @Test
    fun `a chip a status a type and a search test the rows of the sort index and never sort`() {
        for ((name, filter) in residualFilters) {
            for ((key, index) in sorts) {
                for (descending in listOf(false, true)) {
                    val plan = driver.plan(page(key, descending, "AND $filter"), *cursorFor(key))

                    assertTrue(index in plan, "$name on $key descending=$descending: $plan")
                    assertTrue("TEMP B-TREE" !in plan, "$name on $key descending=$descending: $plan")
                }
            }
        }
    }

    @Test
    fun `the first page of a filtered sort walks the same index from the start`() {
        for ((name, filter) in residualFilters) {
            val plan =
                driver.plan(
                    "SELECT * FROM libraryEntryEntity WHERE pinned = 0 AND $filter " +
                        "ORDER BY titleKey ASC, sourceId ASC, mangaId ASC LIMIT 60",
                )

            assertTrue("libraryByTitle" in plan, "$name: $plan")
            assertTrue("TEMP B-TREE" !in plan, "$name: $plan")
        }
    }

    @Test
    fun `a source filter reads the members of its sources and sorts only those`() {
        for ((key, _) in sorts) {
            val plan = driver.plan(page(key, false, "AND sourceId IN ('src1', 'src2')"), *cursorFor(key))

            // The planner may walk the sort index and test the source, or read the members and sort them. It may not scan.
            assertTrue("libraryBySource" in plan || "TEMP B-TREE" !in plan, "$key: $plan")
            assertTrue("SCAN" !in plan || "USING" in plan, "$key: $plan")
        }
    }

    @Test
    fun `a filtered uncategorized page still pages by the sort index and probes the membership index`() {
        val plan =
            driver.plan(
                page(
                    "titleKey",
                    false,
                    "AND readCount = 0 AND NOT EXISTS (SELECT 1 FROM libraryEntryCategoryEntity m " +
                        "WHERE m.sourceId = e.sourceId AND m.mangaId = e.mangaId)",
                ),
                "",
                "",
                "",
            )

        assertTrue("libraryByTitle" in plan, plan)
        assertTrue("libraryMembershipByTitle" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `a filtered shelf starts from its members and never scans the titles`() {
        for ((name, filter) in residualFilters) {
            val plan =
                driver.plan(
                    "SELECT e.* FROM libraryEntryCategoryEntity m JOIN libraryEntryEntity e " +
                        "ON e.sourceId = m.sourceId AND e.mangaId = m.mangaId " +
                        "WHERE m.categoryId = ? AND e.pinned = 0 AND $filter " +
                        "ORDER BY e.titleKey ASC, e.sourceId ASC, e.mangaId ASC LIMIT 60",
                    "c1",
                )

            assertTrue("m USING PRIMARY KEY (categoryId=?)" in plan || "libraryMembershipByPosition" in plan, "$name: $plan")
            assertTrue("SCAN e" !in plan, "$name: $plan")
        }
    }
}
