package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * The orderings no index serves: reading progress with unknown totals sunk, a shuffle for one seed and a shelf's own order, and
 * the Downloaded and Tracked chips and the Bookmarked filter, which are a set of keys from another slice. They are made in memory
 * from a light list of the
 * scope and paged by position, and must equal the same reference as the indexed pages, page for page.
 */
class LibraryPagesMemoryOrderTest {
    private val fixture = PagesFixture.create()
    private val sizes = listOf(5, 64)

    private suspend fun PagesEnv.sweep(
        orders: List<LibraryOrder>,
        scopes: List<LibraryScope> = Narrowings.scopes,
        narrowings: List<Narrowing> = Narrowings.all,
    ) {
        for (order in orders) {
            for (scope in scopes) {
                for (narrowing in narrowings) {
                    for (size in sizes) {
                        val query = query(scope, order, narrowing)
                        val label = "$order $scope ${narrowing.name} size=$size"
                        assertPagesEqual(fixture.expected(query), allPages(query, size), size, label)
                    }
                }
            }
        }
    }

    @Test
    fun `reading progress sinks unknown totals and pages equal the reference in both directions`() =
        runTest(timeout = 5.minutes) {
            withPages {
                fixture.save(database)
                sweep(listOf(LibraryOrder.Progress(descending = false), LibraryOrder.Progress(descending = true)))
            }
        }

    @Test
    fun `a shuffle for one seed pages equal the reference and differs between seeds`() =
        runTest(timeout = 5.minutes) {
            withPages {
                fixture.save(database)
                sweep(listOf(LibraryOrder.Shuffled(seed = 7L), LibraryOrder.Shuffled(seed = 42L)))

                val everything = query(LibraryScope.All, LibraryOrder.Shuffled(7L))
                val other = query(LibraryScope.All, LibraryOrder.Shuffled(42L))
                assertTrue(allPages(everything, 64).keys() != allPages(other, 64).keys())
            }
        }

    @Test
    fun `the own order of a shelf lists the placed titles first then the rest by title in both directions`() =
        runTest(timeout = 5.minutes) {
            withPages {
                fixture.save(database)
                val shelves = listOf(LibraryScope.Shelf(PagesFixture.BIG), LibraryScope.Shelf(PagesFixture.SMALL))
                sweep(listOf(LibraryOrder.Custom(descending = false), LibraryOrder.Custom(descending = true)), scopes = shelves)
            }
        }

    @Test
    fun `a custom order outside a shelf has nobody placed and falls back to the title`() =
        runTest {
            withPages {
                fixture.save(database)
                val custom = query(LibraryScope.All, LibraryOrder.Custom(descending = false))
                val byTitle = query(LibraryScope.All, LibraryOrder.By(LibrarySortKey.Title, descending = false))

                assertEquals(allPages(byTitle, 64).keys(), allPages(custom, 64).keys())
            }
        }

    @Test
    fun `the placed titles of the big shelf are in the stored positions`() =
        runTest {
            withPages {
                fixture.save(database)
                val shelf = fixture.shelf(PagesFixture.BIG)
                val query = query(LibraryScope.Shelf(PagesFixture.BIG), LibraryOrder.Custom(descending = false))

                val keys = allPages(query, 64).keys().filter { it in shelf.placed }

                assertEquals(
                    shelf.placed.entries
                        .sortedBy { it.value }
                        .map { it.key },
                    keys,
                )
            }
        }

    @Test
    fun `the downloaded chip lists the marked titles in every order`() =
        runTest(timeout = 5.minutes) {
            withPages {
                fixture.save(database)
                val marked = fixture.specs.filter { it.index % 7 == 0 }
                marked.forEach { marks.download(it.series) }
                val downloaded = marked.map { it.key }.toSet()
                val orders =
                    LibrarySortKey.entries
                        .filter { it != LibrarySortKey.Random && it != LibrarySortKey.ReadingProgress }
                        .map { LibraryOrder.By(it, descending = false) } +
                        LibraryOrder.By(LibrarySortKey.LastRead, descending = true) +
                        LibraryOrder.Progress(descending = true) + LibraryOrder.Shuffled(3L)

                for (order in orders) {
                    for (scope in Narrowings.scopes) {
                        for (narrowing in Narrowings.all.filter { it.progress == LibraryProgressFilter.All }) {
                            for (size in sizes) {
                                val query = query(scope, order, narrowing).copy(progress = LibraryProgressFilter.Downloaded)
                                val label = "downloaded $order $scope ${narrowing.name} size=$size"
                                val expected = fixture.expected(query, downloaded = downloaded)
                                assertPagesEqual(expected, allPages(query, size), size, label)
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun `the tracked chip lists the linked titles and a pinned one still leads`() =
        runTest {
            withPages {
                fixture.save(database)
                val linked = fixture.specs.filter { it.index % 5 == 2 || it.pinned }
                linked.forEach { marks.track(it.series) }
                val query =
                    query(
                        LibraryScope.All,
                        LibraryOrder.By(LibrarySortKey.Title, descending = false),
                    ).copy(progress = LibraryProgressFilter.Tracked)

                val pages = allPages(query, 10)

                assertPagesEqual(fixture.expected(query, tracked = linked.map { it.key }.toSet()), pages, 10, "tracked")
                assertTrue(
                    pages
                        .first()
                        .rows
                        .first()
                        .pinned,
                )
            }
        }

    @Test
    fun `the bookmarked filter lists the starred titles in every order under every other narrowing`() =
        runTest(timeout = 5.minutes) {
            withPages {
                fixture.save(database)
                val starred = fixture.specs.filter { it.index % 6 == 1 || it.pinned }
                starred.forEach { marks.bookmark(it.series) }
                val keys = starred.map { it.key }.toSet()
                val orders =
                    listOf(
                        LibraryOrder.By(LibrarySortKey.Title, descending = false),
                        LibraryOrder.By(LibrarySortKey.LastRead, descending = true),
                        LibraryOrder.Progress(descending = false),
                        LibraryOrder.Shuffled(3L),
                    )

                for (order in orders) {
                    for (scope in Narrowings.scopes) {
                        for (narrowing in Narrowings.all) {
                            val query =
                                query(scope, order, narrowing).let {
                                    it.copy(filters = it.filters.copy(bookmarkedOnly = true))
                                }
                            val label = "bookmarked $order $scope ${narrowing.name}"
                            assertPagesEqual(fixture.expected(query, bookmarked = keys), allPages(query, 10), 10, label)
                        }
                    }
                }
            }
        }

    @Test
    fun `the bookmarked filter with the downloaded chip keeps the titles in both`() =
        runTest {
            withPages {
                fixture.save(database)
                val starred = fixture.specs.filter { it.index % 3 == 0 }
                val saved = fixture.specs.filter { it.index % 2 == 0 }
                starred.forEach { marks.bookmark(it.series) }
                saved.forEach { marks.download(it.series) }
                val query =
                    query(LibraryScope.All, LibraryOrder.By(LibrarySortKey.Title, descending = false)).copy(
                        progress = LibraryProgressFilter.Downloaded,
                        filters = LibraryFilters(bookmarkedOnly = true),
                    )

                val expected =
                    fixture.expected(
                        query,
                        downloaded = saved.map { it.key }.toSet(),
                        bookmarked = starred.map { it.key }.toSet(),
                    )

                assertTrue(expected.isNotEmpty())
                assertTrue(expected.size < starred.size)
                assertPagesEqual(expected, allPages(query, 10), 10, "both")
            }
        }

    @Test
    fun `the bookmarked filter lists nothing while no title has a star`() =
        runTest {
            withPages {
                fixture.save(database)
                val on = query(LibraryScope.All, LibraryOrder.By(LibrarySortKey.Title, descending = false))
                val query = on.copy(filters = LibraryFilters(bookmarkedOnly = true))

                assertEquals(emptyList(), allPages(query, 10).flatMap { it.rows })
                assertTrue(allPages(on, 10).flatMap { it.rows }.isNotEmpty())
            }
        }

    @Test
    fun `a chip whose marks name titles that are not saved lists only the saved ones`() =
        runTest {
            withPages {
                fixture.save(database)
                marks.download(fixture.specs[0].series)
                marks.download(
                    moe.boundless.core.model
                        .SeriesRef("gone", "nothing"),
                )
                val query =
                    query(
                        LibraryScope.All,
                        LibraryOrder.By(LibrarySortKey.Title, descending = false),
                    ).copy(progress = LibraryProgressFilter.Downloaded)

                val keys = allPages(query, 10).keys()

                assertEquals(listOf(fixture.specs[0].key), keys)
            }
        }
}
