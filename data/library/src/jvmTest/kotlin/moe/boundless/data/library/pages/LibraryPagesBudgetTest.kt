package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.data.testing.scaledBudget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The budgets of design 7.5 at the size ADR 0008 names, 10,000 saved titles, against the real pages. An indexed page takes 5 ms.
 * A page that must test every title (a search, a title on no shelf, a progress chip, a status or a Type that matches few titles,
 * so the walk of the sort index goes to its end) or sort a whole shelf or a source's members takes 25 ms. An ordering made in
 * memory from the key list of the scope takes 50 ms. The figures are JVM figures that stand for a mid-range phone, and
 * [scaledBudget] stretches them for a Kotlin/Native binary.
 */
class LibraryPagesBudgetTest {
    private val title = LibraryOrder.By(LibrarySortKey.Title, descending = false)

    private fun p95(samples: List<Duration>): Duration = samples.sorted()[(samples.size * 95 / 100).coerceAtMost(samples.size - 1)]

    private suspend fun measure(
        runs: Int = 40,
        block: suspend () -> Unit,
    ): Duration {
        repeat(5) { block() }
        return p95(
            (0 until runs).map {
                val start = TimeSource.Monotonic.markNow()
                block()
                start.elapsedNow()
            },
        )
    }

    private suspend fun PagesEnv.within(
        budget: Duration,
        what: String,
        query: LibraryQuery,
        after: LibraryCursor? = null,
        expectedRows: Int? = null,
    ) {
        val took = measure { pages.page(query, after, 60).ok() }
        assertTrue(took <= scaledBudget(budget), "$what took $took")
        expectedRows?.let {
            assertEquals(
                it,
                pages
                    .page(query, after, 60)
                    .ok()
                    .rows
                    .count { row -> !row.pinned },
                what,
            )
        }
    }

    private fun PagesEnv.seed() {
        sqlite.seedBulkTitles(10_000)
        sqlite.seedBulkShelf("big")
    }

    private fun q(
        order: LibraryOrder = title,
        scope: LibraryScope = LibraryScope.All,
        progress: LibraryProgressFilter = LibraryProgressFilter.All,
        filters: LibraryFilters = LibraryFilters(),
        search: String = "",
    ) = LibraryQuery(scope, order, progress, filters, search)

    @Test
    fun `an indexed page deep into ten thousand titles fits its budget in every sort and both directions`() =
        runTest {
            withPages {
                seed()
                for (key in LibrarySortKey.entries.filter { it != LibrarySortKey.Random && it != LibrarySortKey.ReadingProgress }) {
                    for (descending in listOf(false, true)) {
                        val query = q(LibraryOrder.By(key, descending))
                        val deep = pages.page(query, null, 5_000).ok().next
                        within(5.milliseconds, "$key descending=$descending", query, deep, expectedRows = 60)
                    }
                }
            }
        }

    @Test
    fun `the first page with its pinned titles fits its budget`() =
        runTest {
            withPages {
                seed()
                val first = pages.page(q(), null, 60).ok()

                within(5.milliseconds, "first page", q())

                assertEquals(20, first.rows.count { it.pinned })
                assertEquals(80, first.rows.size)
            }
        }

    @Test
    fun `a text search over ten thousand titles fits its budget`() =
        runTest {
            withPages {
                seed()
                within(25.milliseconds, "search", q(search = "0420"), expectedRows = 11)
            }
        }

    @Test
    fun `the uncategorized tab fits its budget`() =
        runTest {
            withPages {
                seed()
                val query = q(scope = LibraryScope.Uncategorized)
                within(25.milliseconds, "uncategorized", query, pages.page(query, null, 3_000).ok().next, expectedRows = 60)
            }
        }

    @Test
    fun `a shelf of two thousand titles sorted by title fits its budget`() =
        runTest {
            withPages {
                seed()
                val query = q(scope = LibraryScope.Shelf("big"))
                within(25.milliseconds, "shelf", query, pages.page(query, null, 1_000).ok().next, expectedRows = 60)
            }
        }

    @Test
    fun `each progress chip fits its budget though the selective ones walk the whole index`() =
        runTest {
            withPages {
                seed()
                for (chip in listOf(LibraryProgressFilter.Unread, LibraryProgressFilter.Started, LibraryProgressFilter.Completed)) {
                    within(25.milliseconds, "$chip chip", q(progress = chip))
                }
            }
        }

    @Test
    fun `a rare status the unknown status and each type fit their budget`() =
        runTest {
            withPages {
                seed()
                within(
                    25.milliseconds,
                    "rare status",
                    q(filters = LibraryFilters(statuses = setOf(MangaStatus.Cancelled))),
                    expectedRows = 10,
                )
                within(25.milliseconds, "unknown status", q(filters = LibraryFilters(statuses = setOf(MangaStatus.Unknown))))
                within(25.milliseconds, "comics", q(filters = LibraryFilters(contentType = LibraryContentType.Comics)))
                within(25.milliseconds, "novels", q(filters = LibraryFilters(contentType = LibraryContentType.Novels)))
            }
        }

    @Test
    fun `a source filter with one source and with all of them fits its budget`() =
        runTest {
            withPages {
                seed()
                val every = (0 until 8).map { "src$it" }.toSet()
                within(25.milliseconds, "one source", q(filters = LibraryFilters(sourceIds = setOf("src1"))), expectedRows = 60)
                within(
                    25.milliseconds,
                    "three sources",
                    q(filters = LibraryFilters(sourceIds = setOf("src1", "src2", "src3"))),
                    expectedRows = 60,
                )
                within(25.milliseconds, "every source", q(filters = LibraryFilters(sourceIds = every)), expectedRows = 60)
                within(
                    25.milliseconds,
                    "two hundred sources",
                    q(
                        filters =
                            LibraryFilters(
                                sourceIds =
                                    (0 until 200)
                                        .map {
                                            "src$it"
                                        }.toSet(),
                            ),
                    ),
                    expectedRows = 60,
                )
            }
        }

    @Test
    fun `a filtered deep page and a filtered shelf fit their budget`() =
        runTest {
            withPages {
                seed()
                val filters = LibraryFilters(statuses = setOf(MangaStatus.Completed), contentType = LibraryContentType.Comics)
                val deep = pages.page(q(progress = LibraryProgressFilter.Started, filters = filters), null, 1_000).ok().next

                within(25.milliseconds, "filtered deep page", q(progress = LibraryProgressFilter.Started, filters = filters), deep)
                within(25.milliseconds, "filtered shelf", q(scope = LibraryScope.Shelf("big"), progress = LibraryProgressFilter.Started))
            }
        }

    @Test
    fun `the orderings made in memory from the key list fit their budget`() =
        runTest {
            withPages {
                seed()
                val shelf = LibraryScope.Shelf("big")
                within(50.milliseconds, "reading progress", q(LibraryOrder.Progress(false)), expectedRows = 60)
                within(50.milliseconds, "reading progress descending", q(LibraryOrder.Progress(true)), expectedRows = 60)
                within(50.milliseconds, "shuffled", q(LibraryOrder.Shuffled(11L)), expectedRows = 60)
                within(50.milliseconds, "a shelf in its own order", q(LibraryOrder.Custom(false), shelf), expectedRows = 60)
                val deep = pages.page(q(LibraryOrder.Progress(false)), null, 5_000).ok().next
                within(50.milliseconds, "a deep page of reading progress", q(LibraryOrder.Progress(false)), deep, expectedRows = 60)
            }
        }

    @Test
    fun `the downloaded and tracked chips fit the key list budget with many marks`() =
        runTest {
            withPages {
                seed()
                (0 until 10_000 step 3).forEach { marks.download(SeriesRef("src${it % 8}", "m$it")) }
                (0 until 10_000 step 50).forEach { marks.track(SeriesRef("src${it % 8}", "m$it")) }

                within(50.milliseconds, "downloaded", q(progress = LibraryProgressFilter.Downloaded), expectedRows = 60)
                within(50.milliseconds, "tracked", q(progress = LibraryProgressFilter.Tracked), expectedRows = 60)
                within(
                    50.milliseconds,
                    "downloaded by progress",
                    q(LibraryOrder.Progress(false), progress = LibraryProgressFilter.Downloaded),
                    expectedRows = 60,
                )
            }
        }

    @Test
    fun `the continue row fits its budget`() =
        runTest {
            withPages {
                seed()
                val took = measure { pages.continueReading(12).ok() }

                assertEquals(12, pages.continueReading(12).ok().size)
                assertTrue(took <= scaledBudget(5.milliseconds), "continue took $took")
            }
        }

    @Test
    fun `the continue row of a library nobody has read in fits its budget though it walks every title`() =
        runTest {
            withPages {
                sqlite.seedBulkTitles(10_000)
                sqlite.execute(
                    null,
                    "UPDATE libraryEntryEntity SET lastReadAtEpochMillis = 0, readCount = 0, unreadCount = knownChapterCount",
                    0,
                    null,
                )
                val took = measure { pages.continueReading(12).ok() }

                assertEquals(emptyList(), pages.continueReading(12).ok())
                assertTrue(took <= scaledBudget(5.milliseconds), "continue over a fresh library took $took")
            }
        }

    @Test
    fun `sixty rows by key fit their budget`() =
        runTest {
            withPages {
                seed()
                val series = (0 until 60).map { SeriesRef("src${(it * 7) % 8}", "m${it * 7}") }
                val took = measure { pages.rows(series).ok() }

                assertEquals(60, pages.rows(series).ok().size)
                assertTrue(took <= scaledBudget(10.milliseconds), "rows took $took")
            }
        }

    @Test
    fun `the source pills of ten thousand titles fit their budget`() =
        runTest {
            withPages {
                seed()
                val took = measure { pages.sourceOptions().ok() }

                assertEquals(8, pages.sourceOptions().ok().size)
                assertTrue(took <= scaledBudget(5.milliseconds), "source pills took $took")
            }
        }

    @Test
    fun `a rule that hides ten thousand rows costs eight batches and not the table`() =
        runTest {
            withPages {
                seed()
                val took = measure(runs = 20) { pages.page(q(), null, 60, LibraryVisibility { false }).ok() }

                assertTrue(took <= scaledBudget(25.milliseconds), "hidden page took $took")
            }
        }
}
