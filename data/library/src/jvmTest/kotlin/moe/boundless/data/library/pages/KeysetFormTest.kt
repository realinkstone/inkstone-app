package moe.boundless.data.library.pages

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * The row value comparison is one index range on a current SQLite and, on some versions, a range on the first column plus a
 * sort. The pages explain the unfiltered title shape once, and use the portable form for the process when the plan sorts or does
 * not use the index. Both forms give the same pages.
 */
class KeysetFormTest {
    private val fixture = PagesFixture.create()
    private val indexPlan = "SEARCH e USING INDEX libraryByTitle ((titleKey,sourceId,mangaId)>(?,?,?))"
    private val sortingPlan = "SEARCH e USING INDEX libraryByTitle (titleKey>?)\nUSE TEMP B-TREE FOR ORDER BY"
    private val noIndexPlan = "SCAN e"

    private fun answering(plan: String): (SqlDriver) -> SqlDriver = { real -> RecordingDriver(real).apply { planOverride = plan } }

    @Test
    fun `a plan that walks the title index without sorting keeps the row value form`() {
        assertEquals(KeysetForm.RowValue, KeysetForm.forPlan(indexPlan))
    }

    @Test
    fun `a plan that sorts picks the portable form`() {
        assertEquals(KeysetForm.Portable, KeysetForm.forPlan(sortingPlan))
    }

    @Test
    fun `a plan that does not use the title index picks the portable form`() {
        assertEquals(KeysetForm.Portable, KeysetForm.forPlan(noIndexPlan))
    }

    @Test
    fun `the probe on this database finds the row value form works`() =
        runTest {
            withPages { assertEquals(KeysetForm.RowValue, KeysetProbe(sqlite).detect()) }
        }

    @Test
    fun `the probe given a plan that sorts picks the portable form`() =
        runTest {
            withPages { assertEquals(KeysetForm.Portable, KeysetProbe(answering(sortingPlan)(sqlite)).detect()) }
        }

    @Test
    fun `a probe that cannot run falls back to the portable form`() =
        runTest {
            withPages {
                val broken =
                    object : SqlDriver by sqlite {
                        override fun <R> executeQuery(
                            identifier: Int?,
                            sql: String,
                            mapper: (SqlCursor) -> QueryResult<R>,
                            parameters: Int,
                            binders: (SqlPreparedStatement.() -> Unit)?,
                        ): QueryResult<R> = throw IllegalStateException("no explain here")
                    }

                assertEquals(KeysetForm.Portable, KeysetProbe(broken).detect())
            }
        }

    @Test
    fun `the probe explains the unfiltered title shape once for the process`() =
        runTest {
            lateinit var probing: RecordingDriver
            withPages(probeDriver = { real -> RecordingDriver(real).also { probing = it } }) {
                fixture.save(database)
                val filtered =
                    query(
                        LibraryScope.All,
                        LibraryOrder.By(LibrarySortKey.LastRead, true),
                        Narrowing("x", search = "dragon", progress = LibraryProgressFilter.Started),
                    )

                pages.page(filtered, null, 10)
                pages.page(filtered, null, 10)
                pages.page(query(LibraryScope.All, LibraryOrder.By(LibrarySortKey.Title, false)), null, 10)

                val explains = probing.statements.filter { it.sql.startsWith("EXPLAIN QUERY PLAN") }
                assertEquals(1, explains.size)
                assertTrue(explains.single().sql.endsWith(LibraryPageSql.probe().sql), explains.single().sql)
            }
        }

    @Test
    fun `a process whose probe saw a sorting plan sends the portable form`() =
        runTest {
            withPages(probeDriver = answering(sortingPlan)) {
                fixture.save(database)
                val everything = query(LibraryScope.All, LibraryOrder.By(LibrarySortKey.DateAdded, false))
                val first = pages.page(everything, null, 10).ok()

                pages.page(everything, first.next, 10)

                val sent = driver.pageStatements().last().sql
                assertTrue("e.addedAtEpochMillis >= ?" in sent, sent)
                assertTrue("(e.addedAtEpochMillis, e.titleKey, e.sourceId, e.mangaId) >" !in sent, sent)
            }
        }

    @Test
    fun `a process whose probe saw an index plan sends the row value form`() =
        runTest {
            withPages {
                fixture.save(database)
                val everything = query(LibraryScope.All, LibraryOrder.By(LibrarySortKey.DateAdded, false))
                val first = pages.page(everything, null, 10).ok()

                pages.page(everything, first.next, 10)

                val sent = driver.pageStatements().last().sql
                assertTrue("(e.addedAtEpochMillis, e.titleKey, e.sourceId, e.mangaId) > (?, ?, ?, ?)" in sent, sent)
            }
        }

    @Test
    fun `the portable form gives the same pages as the reference for every sort and direction`() =
        runTest(timeout = 5.minutes) {
            withPages(probeDriver = answering(sortingPlan)) {
                fixture.save(database)
                val narrowings =
                    listOf(
                        Narrowing("nothing"),
                        Narrowing("started chip", progress = LibraryProgressFilter.Started),
                        Narrowing("a source", filters = LibraryFilters(sourceIds = setOf("gamma"))),
                        Narrowing("search", search = "o"),
                    )
                for (key in LibrarySortKey.entries.filter { it != LibrarySortKey.Random && it != LibrarySortKey.ReadingProgress }) {
                    for (descending in listOf(false, true)) {
                        for (scope in Narrowings.scopes) {
                            for (narrowing in narrowings) {
                                for (size in listOf(5, 64)) {
                                    val query = query(scope, LibraryOrder.By(key, descending), narrowing)
                                    val label = "portable $key descending=$descending $scope ${narrowing.name} size=$size"
                                    assertPagesEqual(fixture.expected(query), allPages(query, size), size, label)
                                }
                            }
                        }
                    }
                }
                assertTrue(driver.pageStatements().any { " OR (" in it.sql })
            }
        }

    @Test
    fun `the portable text of a three column and a four column key`() {
        val after = cursor
        val title = LibraryPageSql.keyset(SortIndex.Title, Direction.Ascending, KeysetForm.Portable, after)
        val added = LibraryPageSql.keyset(SortIndex.Added, Direction.Descending, KeysetForm.Portable, after)

        assertEquals(
            "(e.titleKey >= ? AND (e.titleKey > ? OR (e.titleKey = ? AND (e.sourceId > ? OR (e.sourceId = ? AND e.mangaId > ?)))))",
            title.condition,
        )
        assertEquals(6, title.binds.size)
        assertEquals(
            "(e.addedAtEpochMillis <= ? AND (e.addedAtEpochMillis < ? OR (e.addedAtEpochMillis = ? AND (e.titleKey < ? OR " +
                "(e.titleKey = ? AND (e.sourceId < ? OR (e.sourceId = ? AND e.mangaId < ?)))))))",
            added.condition,
        )
        assertEquals(
            listOf<Bind>(
                Bind.Integer(9),
                Bind.Integer(9),
                Bind.Integer(9),
                Bind.Text("t"),
                Bind.Text("t"),
                Bind.Text("s"),
                Bind.Text("s"),
                Bind.Text("m"),
            ),
            added.binds,
        )
    }

    private val cursor = LibraryCursor(sortValue = 9.0, titleKey = "t", sourceId = "s", mangaId = "m")
}
