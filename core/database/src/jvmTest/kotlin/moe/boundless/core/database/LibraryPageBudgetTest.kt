package moe.boundless.core.database

import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * ADR 0008: a library page query takes 5 ms at the 95th percentile with 10,000 titles. The plan tests prove which index a page
 * uses; this proves what that costs, on the shapes `LibraryPageSql` emits, at the size the budget names. The indexed pages
 * have the 5 ms budget. A page that must test every title (a text search, a title on no shelf, a progress chip, a status or
 * a Type filter that matches few titles, so the walk of the sort index goes to its end) or sort a whole shelf or a source's
 * members is not an index walk, so its budget is 25 ms: still one frame and a half, and never on the main thread.
 *
 * The figures are for the JVM here and for a mid-range phone in the ADR; the benchmark module repeats them on a device.
 */
class LibraryPageBudgetTest {
    private val driver = createInMemoryDriver()

    private val slack = System.getenv("BOUNDLESS_PERF_SLACK")?.toIntOrNull()?.coerceAtLeast(1) ?: 1

    private fun budget(ms: Int): Duration = (ms * slack).milliseconds

    @AfterTest
    fun close() = driver.close()

    private fun p95(samples: List<Duration>): Duration = samples.sorted()[(samples.size * 95 / 100).coerceAtMost(samples.size - 1)]

    private fun measure(
        runs: Int,
        block: (Int) -> Unit,
    ): Duration {
        repeat(5) { block(it) }
        val samples =
            (0 until runs).map {
                val start = TimeSource.Monotonic.markNow()
                block(it)
                start.elapsedNow()
            }
        return p95(samples)
    }

    private fun seed() {
        driver.seedTitles(10_000)
        // Two thousand titles on a shelf, one in three of the others on another.
        driver.run(
            "INSERT INTO libraryCategoryEntity (id, name, nameKey, sortOrder, updatedAtEpochMillis) VALUES ('big', 'Big', 'big', 0, 1)",
        )
        driver.run(
            """
            INSERT INTO libraryEntryCategoryEntity (categoryId, sourceId, mangaId)
            SELECT 'big', sourceId, mangaId FROM libraryEntryEntity WHERE CAST(substr(mangaId, 2) AS INTEGER) % 5 = 0
            """.trimIndent(),
        )
    }

    private fun page(
        key: String,
        cursor: String,
    ) = "SELECT * FROM libraryEntryEntity WHERE pinned = 0 AND $cursor ORDER BY $key LIMIT 60"

    @Test
    fun `an indexed page deep into ten thousand titles fits its budget in every sort`() {
        seed()
        val shapes =
            listOf(
                page("titleKey, sourceId, mangaId", "(titleKey, sourceId, mangaId) > ('title 05000', 'src0', 'm1')"),
                page(
                    "addedAtEpochMillis, titleKey, sourceId, mangaId",
                    "(addedAtEpochMillis, titleKey, sourceId, mangaId) > (500000, '', '', '')",
                ),
                page(
                    "lastReadAtEpochMillis DESC, titleKey DESC, sourceId DESC, mangaId DESC",
                    "(lastReadAtEpochMillis, titleKey, sourceId, mangaId) < (5000, 'z', 'z', 'z')",
                ),
                page("unreadCount, titleKey, sourceId, mangaId", "(unreadCount, titleKey, sourceId, mangaId) > (150, '', '', '')"),
                page(
                    "knownChapterCount, titleKey, sourceId, mangaId",
                    "(knownChapterCount, titleKey, sourceId, mangaId) > (350, '', '', '')",
                ),
                page("trackerScore, titleKey, sourceId, mangaId", "(trackerScore, titleKey, sourceId, mangaId) > (5.0, '', '', '')"),
            )

        for (sql in shapes) {
            val took = measure(60) { driver.column(sql.replace("SELECT *", "SELECT sourceId")) }

            assertTrue(took <= budget(5), "$sql took $took")
        }
    }

    @Test
    fun `the first page and the pinned titles fit their budget`() {
        seed()

        val first =
            measure(
                60,
            ) { driver.column("SELECT sourceId FROM libraryEntryEntity WHERE pinned = 0 ORDER BY titleKey, sourceId, mangaId LIMIT 60") }
        val pinned = measure(60) { driver.column("SELECT sourceId FROM libraryEntryEntity WHERE pinned = 1") }

        assertTrue(first <= budget(5), "first page took $first")
        assertTrue(pinned <= budget(5), "pinned took $pinned")
        assertEquals(20, driver.column("SELECT sourceId FROM libraryEntryEntity WHERE pinned = 1").size)
    }

    @Test
    fun `a text search over ten thousand titles fits its budget`() {
        seed()

        val took =
            measure(40) {
                driver.column(
                    "SELECT sourceId FROM libraryEntryEntity WHERE pinned = 0 AND titleKey LIKE ? ESCAPE '\\' " +
                        "ORDER BY titleKey, sourceId, mangaId LIMIT 60",
                    "%0420%",
                )
            }

        assertTrue(took <= budget(25), "took $took")
    }

    @Test
    fun `the uncategorized tab over ten thousand titles fits its budget`() {
        seed()

        val took =
            measure(40) {
                driver.column(
                    "SELECT sourceId FROM libraryEntryEntity e WHERE pinned = 0 AND NOT EXISTS " +
                        "(SELECT 1 FROM libraryEntryCategoryEntity m WHERE m.sourceId = e.sourceId AND m.mangaId = e.mangaId) " +
                        "AND (titleKey, sourceId, mangaId) > (?, ?, ?) ORDER BY titleKey, sourceId, mangaId LIMIT 60",
                    "title 05000",
                    "src0",
                    "m1",
                )
            }

        assertTrue(took <= budget(25), "took $took")
    }

    @Test
    fun `a shelf of two thousand titles sorted by title fits its budget`() {
        seed()

        val took =
            measure(40) {
                driver.column(
                    "SELECT e.sourceId FROM libraryEntryCategoryEntity m JOIN libraryEntryEntity e " +
                        "ON e.sourceId = m.sourceId AND e.mangaId = m.mangaId WHERE m.categoryId = ? AND e.pinned = 0 " +
                        "AND (e.titleKey, e.sourceId, e.mangaId) > (?, ?, ?) ORDER BY e.titleKey, e.sourceId, e.mangaId LIMIT 60",
                    "big",
                    "title 05000",
                    "src0",
                    "m1",
                )
            }

        assertTrue(took <= budget(25), "took $took")
    }

    @Test
    fun `the continue rail over ten thousand titles fits its budget`() {
        seed()

        val took =
            measure(60) {
                driver.column(
                    "SELECT sourceId FROM libraryEntryEntity WHERE (lastReadAtEpochMillis > 0 OR readCount > 0) " +
                        "AND NOT (knownChapterCount > 0 AND readCount >= knownChapterCount) " +
                        "ORDER BY lastReadAtEpochMillis DESC, titleKey DESC, sourceId DESC, mangaId DESC LIMIT 12",
                )
            }

        assertTrue(took <= budget(5), "took $took")
    }

    @Test
    fun `the source pills over ten thousand titles fit their budget`() {
        seed()

        val took = measure(40) { driver.column("SELECT sourceId FROM libraryEntryEntity GROUP BY sourceId") }

        assertTrue(took <= budget(5), "took $took")
    }

    @Test
    fun `refreshing the counts of a thousand titles in one transaction fits its budget`() {
        seed()

        val start = TimeSource.Monotonic.markNow()
        driver.run("BEGIN")
        driver.run(
            "UPDATE libraryEntryEntity SET readCount = readCount + 1, unreadCount = MAX(unreadCount - 1, 0), lastReadAtEpochMillis = 99 " +
                "WHERE CAST(substr(mangaId, 2) AS INTEGER) < 1000",
        )
        driver.run("COMMIT")
        val took = start.elapsedNow()

        assertTrue(took <= budget(250), "took $took")
    }

    // Filtered pages. Each filter below walks the index of its sort and tests the row: the filters that match few titles
    // (Unread, Completed, a rare status) make the walk reach the end of the index, which is the worst case of the shape.

    private fun filteredFirstPage(filter: String) =
        "SELECT sourceId FROM libraryEntryEntity WHERE pinned = 0 AND $filter ORDER BY titleKey, sourceId, mangaId LIMIT 60"

    private val selectiveFilters =
        mapOf(
            "unread chip" to "readCount = 0",
            "completed chip" to "knownChapterCount > 0 AND readCount = knownChapterCount",
            "rare status" to "UPPER(status) IN ('CANCELLED', 'CANCELED', 'DROPPED')",
        )

    private val broadFilters =
        mapOf(
            "started chip" to "knownChapterCount >= 0 AND readCount > 0 AND readCount < knownChapterCount",
            "common status" to "UPPER(status) IN ('ONGOING')",
            "unknown status" to "(status IS NULL OR UPPER(status) NOT IN ('ONGOING', 'COMPLETED', 'COMPLETE', 'FINISHED', 'HIATUS'))",
            "type comics" to "medium IS NOT 'novel'",
            "type novels" to "medium IN ('novel', 'both')",
        )

    @Test
    fun `a filter that matches few of ten thousand titles walks the whole index within its budget`() {
        seed()

        for ((name, filter) in selectiveFilters) {
            val sql = filteredFirstPage(filter)
            val rows = driver.column(sql).size
            val took = measure(40) { driver.column(sql) }

            assertTrue(rows in 1 until 60, "$name was meant to match a few titles but gave $rows")
            assertTrue(took <= budget(25), "$name took $took")
        }
    }

    @Test
    fun `a filter that matches many titles fits its budget`() {
        seed()

        for ((name, filter) in broadFilters) {
            val sql = filteredFirstPage(filter)
            val took = measure(40) { driver.column(sql) }

            assertEquals(60, driver.column(sql).size, name)
            assertTrue(took <= budget(25), "$name took $took")
        }
    }

    @Test
    fun `a source filter that sorts its members fits its budget for one source and for all of them`() {
        seed()
        val every = (0 until 200).joinToString(", ") { "'src$it'" }
        val filters =
            mapOf(
                "one source" to "sourceId IN ('src1')",
                "three sources" to "sourceId IN ('src1', 'src2', 'src3')",
                "every source" to "sourceId IN ('src0', 'src1', 'src2', 'src3', 'src4', 'src5', 'src6', 'src7')",
                "two hundred sources" to "sourceId IN ($every)",
            )

        for ((name, filter) in filters) {
            val sql = filteredFirstPage(filter)
            val took = measure(40) { driver.column(sql) }

            assertEquals(60, driver.column(sql).size, name)
            assertTrue(took <= budget(25), "$name took $took")
        }
    }

    @Test
    fun `a filtered deep page fits its budget`() {
        seed()
        val sql =
            "SELECT sourceId FROM libraryEntryEntity WHERE pinned = 0 AND readCount > 0 AND UPPER(status) IN ('COMPLETED') " +
                "AND medium IS NOT 'novel' AND (titleKey, sourceId, mangaId) > (?, ?, ?) ORDER BY titleKey, sourceId, mangaId LIMIT 60"

        val took = measure(40) { driver.column(sql, "title 05000", "src0", "m1") }

        assertTrue(took <= budget(25), "took $took")
    }

    @Test
    fun `a filtered shelf of two thousand titles fits its budget`() {
        seed()

        val took =
            measure(40) {
                driver.column(
                    "SELECT e.sourceId FROM libraryEntryCategoryEntity m JOIN libraryEntryEntity e " +
                        "ON e.sourceId = m.sourceId AND e.mangaId = m.mangaId WHERE m.categoryId = ? AND e.pinned = 0 " +
                        "AND e.readCount > 0 AND e.knownChapterCount >= 0 AND e.readCount < e.knownChapterCount " +
                        "ORDER BY e.titleKey, e.sourceId, e.mangaId LIMIT 60",
                    "big",
                )
            }

        assertTrue(took <= budget(25), "took $took")
    }

    @Test
    fun `the saved keys of ten thousand titles fit their budget`() {
        seed()
        val queries = BoundlessDatabase(driver).libraryEntryEntityQueries

        val keys = queries.selectAllKeys().executeAsList().toHashSet()
        val took = measure(40) { queries.selectAllKeys().executeAsList().toHashSet() }

        assertEquals(10_000, keys.size)
        assertTrue(took <= budget(15), "took $took")
    }
}
