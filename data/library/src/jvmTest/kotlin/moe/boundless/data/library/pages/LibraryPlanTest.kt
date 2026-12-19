package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ADR 0008: a query that filters or sorts has an index, checked with `EXPLAIN QUERY PLAN`. These explain the statements
 * [LibraryPageSql] builds, in both keyset forms and both directions, and hold them to the shapes of `LibraryQueryPlanTest` in
 * `core/database`: an unfiltered page never sorts, a filtered one keeps the index of its sort, a shelf starts from its members,
 * and the source filter may read its sources' members from `libraryBySource` and sort only those.
 */
class LibraryPlanTest {
    private val fixture = PagesFixture.create()
    private val cursor = LibraryCursor(sortValue = 1.0, titleKey = "a", sourceId = "b", mangaId = "c")
    private val indexNames =
        mapOf(
            SortIndex.Title to "libraryByTitle",
            SortIndex.Added to "libraryByAdded",
            SortIndex.LastRead to "libraryByLastRead",
            SortIndex.Updated to "libraryByUpdated",
            SortIndex.Unread to "libraryByUnread",
            SortIndex.New to "libraryByNew",
            SortIndex.Chapters to "libraryByChapters",
            SortIndex.Score to "libraryByScore",
        )

    private fun noSort(plan: String) = assertTrue("TEMP B-TREE" !in plan, plan)

    private fun PagesEnv.plan(
        query: LibraryQuery,
        index: SortIndex,
        direction: Direction,
        form: KeysetForm,
        after: LibraryCursor? = cursor,
    ): String = driver.plan(LibraryPageSql.page(query, index, direction, form, after, 61))

    @Test
    fun `every sort pages both ways in both forms by its own index without sorting`() =
        runTest {
            withPages {
                for (scope in listOf(LibraryScope.All, LibraryScope.Uncategorized)) {
                    for ((index, name) in indexNames) {
                        for (direction in Direction.entries) {
                            for (form in KeysetForm.entries) {
                                for (after in listOf(null, cursor)) {
                                    val plan = plan(LibraryQuery(scope = scope), index, direction, form, after)
                                    assertTrue(name in plan, "$scope $index $direction $form: $plan")
                                    noSort(plan)
                                }
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun `uncategorized probes the membership index once a title`() =
        runTest {
            withPages {
                val plan = plan(LibraryQuery(scope = LibraryScope.Uncategorized), SortIndex.Title, Direction.Ascending, KeysetForm.RowValue)

                assertTrue("libraryMembershipByTitle" in plan, plan)
            }
        }

    @Test
    fun `a shelf starts from its members and sorts only those`() =
        runTest {
            withPages {
                val shelf = LibraryQuery(scope = LibraryScope.Shelf(PagesFixture.BIG))
                for (index in SortIndex.entries) {
                    for (direction in Direction.entries) {
                        for (form in KeysetForm.entries) {
                            for (after in listOf(null, cursor)) {
                                val plan = plan(shelf, index, direction, form, after)
                                val first = plan.lines().first()
                                assertTrue(first.startsWith("SEARCH m USING"), "$index $direction $form: $plan")
                                assertTrue("SCAN" !in plan, plan)
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun `a filter keeps the index of its sort and never sorts`() =
        runTest {
            withPages {
                val withoutSources = Narrowings.all.filter { it.filters.sourceIds.isEmpty() }
                for (scope in listOf(LibraryScope.All, LibraryScope.Uncategorized)) {
                    for (narrowing in withoutSources) {
                        for ((index, name) in indexNames) {
                            for (direction in Direction.entries) {
                                for (form in KeysetForm.entries) {
                                    for (after in listOf(null, cursor)) {
                                        val plan =
                                            plan(
                                                query(scope, LibraryOrder.By(LibrarySortKey.Title, false), narrowing),
                                                index,
                                                direction,
                                                form,
                                                after,
                                            )
                                        val label = "$scope ${narrowing.name} $index $direction $form: $plan"
                                        assertTrue(name in plan, label)
                                        noSort(plan)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun `a filtered shelf starts from its members and never scans the titles`() =
        runTest {
            withPages {
                for (narrowing in Narrowings.all) {
                    for (index in SortIndex.entries) {
                        for (direction in Direction.entries) {
                            val shelf = query(LibraryScope.Shelf(PagesFixture.BIG), LibraryOrder.By(LibrarySortKey.Title, false), narrowing)
                            val plan = plan(shelf, index, direction, KeysetForm.RowValue)
                            assertTrue(plan.lines().first().startsWith("SEARCH m USING"), "${narrowing.name} $index $direction: $plan")
                            assertTrue("SCAN" !in plan, plan)
                        }
                    }
                }
            }
        }

    @Test
    fun `a source filter reads the members of its sources or walks the sort index and never scans the table`() =
        runTest {
            withPages {
                val withSources = Narrowings.all.filter { it.filters.sourceIds.isNotEmpty() }
                for (narrowing in withSources) {
                    for ((index, name) in indexNames) {
                        for (direction in Direction.entries) {
                            for (form in KeysetForm.entries) {
                                val plan =
                                    plan(
                                        query(LibraryScope.All, LibraryOrder.By(LibrarySortKey.Title, false), narrowing),
                                        index,
                                        direction,
                                        form,
                                    )
                                assertTrue("libraryBySource" in plan || (name in plan && "TEMP B-TREE" !in plan), plan)
                                assertTrue("SCAN" !in plan, plan)
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun `the pinned titles come from the partial index`() =
        runTest {
            withPages {
                val plan = driver.plan(LibraryPageSql.pinned(LibraryQuery()))

                assertTrue("libraryPinnedOnly" in plan, plan)
            }
        }

    @Test
    fun `the continue rail walks the last read index backwards in both forms without sorting`() =
        runTest {
            withPages {
                for (form in KeysetForm.entries) {
                    for (after in listOf(null, cursor)) {
                        val plan = driver.plan(LibraryPageSql.continueRail(form, after, 13))

                        assertTrue("libraryByLastRead" in plan, plan)
                        noSort(plan)
                    }
                }
            }
        }

    @Test
    fun `a primary key lookup is a search`() =
        runTest {
            withPages {
                val plan =
                    driver.plan(
                        LibraryPageSql.byKey(
                            moe.boundless.core.model
                                .SeriesRef("a", "b"),
                        ),
                    )

                assertTrue("SEARCH" in plan && "SCAN" !in plan, plan)
            }
        }

    // The reference: the page shapes of LibraryQueryPlanTest in core/database, written out the way that test writes them.
    private fun reference(
        key: String,
        descending: Boolean,
    ): String {
        val comparison = if (descending) "<" else ">"
        val direction = if (descending) "DESC" else "ASC"
        val keys = if (key == "titleKey") "titleKey, sourceId, mangaId" else "$key, titleKey, sourceId, mangaId"
        val marks = keys.split(",").joinToString(", ") { "?" }
        val order = keys.split(",").joinToString(", ") { "${it.trim()} $direction" }
        return "SELECT * FROM libraryEntryEntity e WHERE pinned = 0 AND ($keys) $comparison ($marks) ORDER BY $order LIMIT 60"
    }

    @Test
    fun `the plan of every unfiltered shape equals the plan of the reference shape`() =
        runTest {
            withPages {
                for (index in SortIndex.entries) {
                    for (descending in listOf(false, true)) {
                        val values: Array<Any?> = if (index == SortIndex.Title) arrayOf("", "", "") else arrayOf(0L, "", "", "")
                        val expected =
                            driver.plan(RecordedStatement(null, reference(index.column, descending), values.size) { bindValues(values) })
                        val actual =
                            plan(
                                LibraryQuery(),
                                index,
                                Direction.of(descending),
                                KeysetForm.RowValue,
                                LibraryCursor(0.0, "", "", ""),
                            )

                        assertEquals(expected, actual, "${index.column} descending=$descending")
                    }
                }
            }
        }

    private fun app.cash.sqldelight.db.SqlPreparedStatement.bindValues(values: Array<Any?>) {
        values.forEachIndexed { at, value ->
            when (value) {
                is String -> bindString(at, value)
                is Long -> bindLong(at, value)
                else -> error("cannot bind $value")
            }
        }
    }

    @Test
    fun `the fixture has the ties and pinned titles the plans are held against`() {
        assertTrue(fixture.rows.count { it.pinned } > 0)
        assertTrue(
            fixture.rows
                .map { it.titleKey }
                .toSet()
                .size < fixture.rows.size,
        )
    }
}
