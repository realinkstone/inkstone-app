package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.data.library.pages.PagesFixture.Companion.title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The small reads (rows, source pills), the chips that need no table, and a database that refuses. */
class LibraryReadsTest {
    private val fixture = PagesFixture.create()
    private val everything = LibraryQuery(order = LibraryOrder.By(LibrarySortKey.Title, descending = false))

    @Test
    fun `rows come back in the order given and leave out titles that are not saved`() =
        runTest {
            withPages {
                fixture.save(database)
                val wanted = listOf(fixture.specs[9], fixture.specs[2], fixture.specs[40])
                val asked = listOf(wanted[0].series, SeriesRef("gone", "nothing"), wanted[1].series, wanted[2].series)

                val rows = pages.rows(asked).ok()

                assertEquals(wanted.map { it.row() }, rows)
            }
        }

    @Test
    fun `rows for nothing are nothing`() =
        runTest {
            withPages {
                fixture.save(database)

                assertEquals(emptyList(), pages.rows(emptyList()).ok())
            }
        }

    @Test
    fun `a title asked for twice is listed twice`() =
        runTest {
            withPages {
                fixture.save(database)
                val series = fixture.specs[3].series

                assertEquals(2, pages.rows(listOf(series, series)).ok().size)
            }
        }

    @Test
    fun `a stored row maps the sentinels the rating and the medium back`() =
        runTest {
            withPages {
                fixture.save(database)

                val rows = pages.rows(fixture.specs.map { it.series }).ok()

                assertEquals(fixture.rows, rows)
                assertTrue(rows.any { it.knownChapterCount == null })
                assertTrue(rows.any { it.trackerScore == null })
                assertTrue(rows.any { it.coverHeaders != null })
                assertTrue(rows.any { it.contentRating != null })
            }
        }

    @Test
    fun `the source options list the sources with the most titles first`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, sourceId = "b"),
                        title(2, sourceId = "a"),
                        title(3, sourceId = "b"),
                        title(4, sourceId = "c"),
                        title(5, sourceId = "c"),
                    ).save(database)

                val options = pages.sourceOptions().ok()

                assertEquals(
                    listOf(
                        LibrarySourceOption("b", "Label b", 2),
                        LibrarySourceOption("c", "Label c", 2),
                        LibrarySourceOption("a", "Label a", 1),
                    ),
                    options,
                )
            }
        }

    @Test
    fun `an empty library has no source options`() =
        runTest {
            withPages { assertEquals(emptyList(), pages.sourceOptions().ok()) }
        }

    @Test
    fun `the downloaded chip with no marks is an empty last page and reads nothing`() =
        runTest {
            withPages {
                fixture.save(database)
                driver.statements.clear()

                val page = pages.page(everything.copy(progress = LibraryProgressFilter.Downloaded), null, 60).ok()

                assertEquals(LibraryPage(emptyList(), null), page)
                assertTrue(driver.statements.none { "libraryEntryEntity" in it.sql }, driver.statements.map { it.sql }.toString())
            }
        }

    @Test
    fun `the tracked chip with no marks is an empty last page for every order and scope`() =
        runTest {
            withPages {
                fixture.save(database)
                driver.statements.clear()
                for (order in listOf(
                    LibraryOrder.By(LibrarySortKey.Title, false),
                    LibraryOrder.Progress(false),
                    LibraryOrder.Shuffled(1L),
                )) {
                    for (scope in Narrowings.scopes) {
                        val query = LibraryQuery(scope = scope, order = order, progress = LibraryProgressFilter.Tracked)

                        assertEquals(LibraryPage(emptyList(), null), pages.page(query, null, 60).ok())
                    }
                }
                assertTrue(driver.statements.isEmpty())
            }
        }

    @Test
    fun `the downloaded chip with marks pages the marked titles in order`() =
        runTest {
            withPages {
                fixture.save(database)
                val marked = fixture.specs.filter { it.index in listOf(5, 80, 81, 200) }
                marked.forEach { marks.download(it.series) }

                val keys = allPages(everything.copy(progress = LibraryProgressFilter.Downloaded), 2).keys()

                val expected =
                    fixture.expected(everything, downloaded = marked.map { it.key }.toSet()).filter {
                        it.key in
                            marked.map { m -> m.key }
                    }
                assertEquals(expected.map { it.key }, keys)
                assertEquals(4, keys.size)
            }
        }

    @Test
    fun `a database that refuses gives a failure with the sentence and a line in the log`() =
        runTest {
            withPages {
                fixture.save(database)
                sqlite.close()

                val outcomes: List<Outcome<*>> =
                    listOf(
                        pages.page(everything, null, 60),
                        pages.page(everything.copy(order = LibraryOrder.Progress(false)), null, 60),
                        pages.continueReading(12),
                        pages.sourceOptions(),
                        pages.rows(listOf(fixture.specs[0].series)),
                    )

                for (outcome in outcomes) {
                    val failure = assertIs<Outcome.Failure>(outcome)
                    assertEquals(AppError.Storage("Your library could not be read. Try again."), failure.error)
                }
                assertEquals(5, log.entries.size)
                assertTrue(log.entries.all { it.level == LogLevel.Error && it.message.startsWith("The library could not do this") })
            }
        }

    @Test
    fun `a shelf that does not exist is an empty last page`() =
        runTest {
            withPages {
                fixture.save(database)

                val pages = allPages(everything.copy(scope = LibraryScope.Shelf("nowhere")), 10)

                assertEquals(listOf(LibraryPage(emptyList(), null)), pages)
            }
        }

    @Test
    fun `an unfiltered page of an empty library is an empty last page`() =
        runTest {
            withPages {
                assertEquals(LibraryPage(emptyList(), null), pages.page(everything, null, 60, LibraryVisibility.All).ok())
            }
        }
}
