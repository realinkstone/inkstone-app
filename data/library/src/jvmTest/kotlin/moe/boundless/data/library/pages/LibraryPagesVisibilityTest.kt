package moe.boundless.data.library.pages

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryVisibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * The refine loop of design 7.4. A rule that hides rows after the database ordered them makes a page come up short, so the
 * call reads the next batch (the larger of twice the page and 120 rows) from the cursor of the last row it scanned, until the
 * page is full or the table ends, at most eight batches. A call is bounded, and the cursor it returns is always past the one it
 * was given, which is what ends the holder's ask again loop.
 */
class LibraryPagesVisibilityTest {
    private val fixture = PagesFixture.create()
    private val title = LibraryOrder.By(LibrarySortKey.Title, descending = false)

    private fun halfHidden() =
        hiding {
            it.series.mangaId
                .removePrefix("m")
                .toInt() % 2 == 0
        }

    @Test
    fun `a rule that hides half the rows fills every page and the pages equal the filtered reference`() =
        runTest(timeout = 5.minutes) {
            withPages {
                fixture.save(database)
                val rule = halfHidden()
                for (order in listOf(
                    title,
                    LibraryOrder.By(LibrarySortKey.LastRead, true),
                    LibraryOrder.Progress(false),
                    LibraryOrder.Shuffled(5L),
                )) {
                    for (scope in Narrowings.scopes) {
                        for (size in listOf(5, 64)) {
                            val query = query(scope, order)
                            val expected = fixture.expected(query).filter { rule.isVisible(it) }
                            val pages = allPages(query, size, rule)

                            assertPagesEqual(expected, pages, size, "$order $scope size=$size")
                        }
                    }
                }
            }
        }

    @Test
    fun `a rule that hides a pinned title leaves it off the first page`() =
        runTest {
            withPages {
                fixture.save(database)
                val hidden = fixture.specs.first { it.pinned }
                val rule = hiding { it.key == hidden.key }

                val keys = allPages(query(LibraryScope.All, title), 64, rule).keys()

                assertTrue(hidden.key !in keys)
                assertEquals(fixture.specs.size - 1, keys.size)
            }
        }

    @Test
    fun `a rule that hides everything in a small table returns one empty page that ends`() =
        runTest {
            withPages {
                fixture.save(database)
                var asked = 0
                val rule =
                    LibraryVisibility {
                        asked++
                        false
                    }

                val pages = allPages(query(LibraryScope.All, title), 10, rule)

                assertEquals(1, pages.size)
                assertEquals(LibraryPage(emptyList(), null), pages.single())
                assertEquals(fixture.specs.size, asked)
            }
        }

    @Test
    fun `a rule that hides everything returns a short page with a cursor after eight batches and then ends`() =
        runTest {
            withPages {
                sqlite.seedBulkTitles(2_500)
                val seen = HashSet<String>()
                val rule =
                    LibraryVisibility {
                        assertTrue(seen.add(it.key), "${it.key} was read twice")
                        false
                    }
                val query = query(LibraryScope.All, title)

                val first = pages.page(query, null, 60, rule).ok()
                val second = pages.page(query, first.next, 60, rule).ok()
                val third = pages.page(query, second.next, 60, rule).ok()

                assertEquals(emptyList(), first.rows)
                assertNotNull(first.next)
                assertEquals(emptyList(), second.rows)
                assertNotNull(second.next)
                assertNotEquals(first.next, second.next)
                assertEquals(LibraryPage(emptyList(), null), third)
                // 2,500 titles, 5 of them pinned and judged once on the first page, the rest in batches of 120 eight at a time.
                assertEquals(2_500, seen.size)
            }
        }

    @Test
    fun `the first page of ten thousand hidden rows reads no more than eight batches`() =
        runTest {
            withPages {
                sqlite.seedBulkTitles(10_000)
                var unpinned = 0
                val rule =
                    LibraryVisibility {
                        if (!it.pinned) unpinned++
                        false
                    }

                val page = pages.page(query(LibraryScope.All, title), null, 60, rule).ok()

                assertEquals(emptyList(), page.rows)
                assertNotNull(page.next)
                assertEquals(8 * RefineLoop.MIN_BATCH, unpinned)
            }
        }

    @Test
    fun `the loop of a holder over ten thousand hidden rows ends at the end of the table`() =
        runTest(timeout = 5.minutes) {
            withPages {
                sqlite.seedBulkTitles(10_000)
                var calls = 0
                var cursor: LibraryCursor? = null
                do {
                    val page = pages.page(query(LibraryScope.All, title), cursor, 60, hiding { true }).ok()
                    calls++
                    assertTrue(page.next == null || page.next != cursor, "the cursor did not move")
                    cursor = page.next
                } while (cursor != null)

                // 9,980 unpinned titles at 960 a call.
                assertEquals(11, calls)
            }
        }

    @Test
    fun `an ordering made in memory is bounded by eight batches too and its cursor moves past the one sent`() =
        runTest {
            withPages {
                sqlite.seedBulkTitles(2_500)
                for (order in listOf(LibraryOrder.Progress(false), LibraryOrder.Shuffled(9L))) {
                    var cursor: LibraryCursor? = null
                    var calls = 0
                    var scanned = 0
                    do {
                        val before = scanned
                        val page =
                            pages
                                .page(
                                    query(LibraryScope.All, order),
                                    cursor,
                                    60,
                                    LibraryVisibility {
                                        if (!it.pinned) scanned++
                                        false
                                    },
                                ).ok()
                        calls++
                        assertTrue(scanned - before <= 8 * RefineLoop.MIN_BATCH)
                        assertTrue(page.next == null || page.next!!.position > (cursor?.position ?: 0), "$order did not move")
                        cursor = page.next
                    } while (cursor != null)

                    assertEquals(3, calls, "$order")
                    assertEquals(2_495, scanned, "$order")
                }
            }
        }

    @Test
    fun `a rule that hides the first rows only finds the visible ones in a later batch`() =
        runTest {
            withPages {
                sqlite.seedBulkTitles(2_500)
                // The first 130 titles in title order are hidden, so the first batch of 120 comes up empty.
                val firstTitles = (0 until 130).map { "title %05d".format(it) }.toSet()
                val rule = hiding { it.titleKey in firstTitles }

                val page = pages.page(query(LibraryScope.All, title), null, 5, rule).ok()

                assertEquals(5, page.rows.count { !it.pinned })
                assertTrue(page.rows.filter { !it.pinned }.all { it.titleKey !in firstTitles })
                assertNotNull(page.next)
            }
        }

    @Test
    fun `a page with nothing hidden is one statement for the rows`() =
        runTest {
            withPages {
                fixture.save(database)
                val query = query(LibraryScope.All, title)
                val first = pages.page(query, null, 10).ok()
                driver.statements.clear()

                pages.page(query, first.next, 10).ok()

                assertEquals(1, driver.pageStatements().size)
            }
        }

    @Test
    fun `a page exactly as long as the data ends there`() =
        runTest {
            withPages {
                fixture.save(database)
                val everything = query(LibraryScope.Shelf(PagesFixture.SMALL), title)
                val total = fixture.expected(everything).count { !it.pinned }

                val page = pages.page(everything, null, total).ok()

                assertNull(page.next)
                assertEquals(fixture.expected(everything).size, page.rows.size)
            }
        }

    @Test
    fun `a limit below one reads as one so the cursor still moves on`() =
        runTest {
            withPages {
                fixture.save(database)
                val query = query(LibraryScope.All, title)

                val page = pages.page(query, null, 0).ok()

                assertEquals(fixture.rows.count { it.pinned } + 1, page.rows.size)
                assertNotNull(page.next)
            }
        }

    @Test
    fun `cancelling from inside the rule is not swallowed`() =
        runTest {
            withPages {
                fixture.save(database)
                val rule = LibraryVisibility { throw CancellationException("stop") }

                assertFailsWith<CancellationException> { pages.page(query(LibraryScope.All, title), null, 10, rule) }
            }
        }

    @Test
    fun `a rule that throws is a failure with a line in the error log`() =
        runTest {
            withPages {
                fixture.save(database)
                val rule = LibraryVisibility { error("broken rule") }

                val outcome = pages.page(query(LibraryScope.All, title), null, 10, rule)

                assertIs<Outcome.Failure>(outcome)
                assertTrue(
                    log.entries
                        .single()
                        .message
                        .contains("broken rule"),
                    log.entries.toString(),
                )
            }
        }
}
