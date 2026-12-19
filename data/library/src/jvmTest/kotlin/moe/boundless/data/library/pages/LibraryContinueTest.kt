package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryOrdering
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.data.library.pages.PagesFixture.Companion.title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Continue Reading rail, the ports of `selectContinueReading` (library_filters_test) onto the Continue query of design 7.4:
 * titles with a history row or a read chapter that are not finished, the most recently read first, at most twelve, and a
 * title with read chapters and no history row last.
 */
class LibraryContinueTest {
    private suspend fun PagesEnv.ids(
        limit: Int = 12,
        visibility: LibraryVisibility = LibraryVisibility.All,
    ): List<String> = pages.continueReading(limit, visibility).ok().map { it.series.mangaId }

    @Test
    fun `the title read most recently comes first whether it has new chapters or not`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "readLongAgo", known = 10, read = 3, lastRead = 100, newCount = 9, latest = 40),
                        title(2, "readLastWeek", known = 10, read = 3, lastRead = 300, newCount = 4, latest = 30),
                        title(3, "readToday", known = 10, read = 3, lastRead = 900),
                    ).save(database)

                assertEquals(listOf("m3", "m2", "m1"), ids())
            }
        }

    @Test
    fun `a title with read chapters and no history goes last`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "unseen", known = 5, read = 1),
                        title(2, "seen", known = 5, read = 1, lastRead = 50),
                    ).save(database)

                assertEquals(listOf("m2", "m1"), ids())
            }
        }

    @Test
    fun `finished never read and pin only titles are left out`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "finished", known = 5, read = 5, lastRead = 10),
                        title(2, "neverRead", known = 5, newCount = 3),
                        title(3, "pinnedOnly", known = 5, pinned = true),
                        title(4, "reading", known = 5, read = 2),
                    ).save(database)

                assertEquals(listOf("m4"), ids())
            }
        }

    @Test
    fun `a title whose chapter total is not known yet is still in the rail`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "unknownTotal", read = 2, lastRead = 300),
                        title(2, "other", known = 8, read = 1, lastRead = 100),
                    ).save(database)

                assertEquals(listOf("m1", "m2"), ids())
            }
        }

    @Test
    fun `a title opened with no chapter finished is in the rail and one opened and finished is not`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "opened", known = 5, lastRead = 100),
                        title(2, "finishedOpen", known = 5, read = 5, lastRead = 100),
                    ).save(database)

                assertEquals(listOf("m1"), ids())
            }
        }

    @Test
    fun `a hidden title is dropped`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "a", known = 5, read = 1, lastRead = 20),
                        title(2, "b", known = 5, read = 1, lastRead = 10),
                    ).save(database)

                assertEquals(listOf("m2"), ids(visibility = hiding { it.series.mangaId == "m1" }))
            }
        }

    @Test
    fun `at most twelve are taken and a smaller limit takes fewer`() =
        runTest {
            withPages {
                PagesFixture.of(*(0 until 20).map { title(it, known = 9, read = 1, lastRead = 10L + it) }.toTypedArray()).save(database)

                assertEquals(12, ids().size)
                assertEquals(3, ids(limit = 3).size)
                assertEquals(emptyList(), ids(limit = 0))
            }
        }

    @Test
    fun `an empty library gives an empty rail`() =
        runTest {
            withPages { assertEquals(emptyList(), ids()) }
        }

    @Test
    fun `equal read times break the tie by title then ids in the direction of the sort`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "same", sourceId = "a", read = 1, lastRead = 50),
                        title(2, "same", sourceId = "b", read = 1, lastRead = 50),
                        title(3, "later", sourceId = "a", read = 1, lastRead = 50),
                        title(4, "earlier", sourceId = "a", read = 1, lastRead = 50),
                    ).save(database)

                assertEquals(listOf("m2", "m1", "m3", "m4"), ids())
            }
        }

    @Test
    fun `the rail of the fixture equals the reference rail with and without a rule`() =
        runTest {
            withPages {
                val fixture = PagesFixture.create()
                fixture.save(database)
                val rule =
                    hiding {
                        it.series.mangaId
                            .removePrefix("m")
                            .toInt() % 3 == 0
                    }

                assertEquals(LibraryOrdering.continueReading(fixture.rows).map { it.key }, pages.continueReading(12).ok().map { it.key })
                assertEquals(LibraryOrdering.continueReading(fixture.rows, 5).map { it.key }, pages.continueReading(5).ok().map { it.key })
                assertEquals(
                    LibraryOrdering.continueReading(fixture.rows.filter { rule.isVisible(it) }).map { it.key },
                    pages.continueReading(12, rule).ok().map { it.key },
                )
                assertEquals(LibraryOrdering.continueReading(fixture.rows), pages.continueReading(12).ok())
            }
        }

    @Test
    fun `a rule that hides everything reads a bounded number of rows and gives an empty rail`() =
        runTest {
            withPages {
                sqlite.seedBulkTitles(5_000)
                var asked = 0

                val rail =
                    pages
                        .continueReading(
                            12,
                            LibraryVisibility {
                                asked++
                                false
                            },
                        ).ok()

                assertEquals(emptyList(), rail)
                assertTrue(asked <= 8 * RefineLoop.MIN_BATCH, "asked $asked")
            }
        }
}
