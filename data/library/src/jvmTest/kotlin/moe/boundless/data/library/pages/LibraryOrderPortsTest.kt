package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.data.library.pages.PagesFixture.Companion.title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The cases of `library_query_test` and `library_filters_test` that are about ordering and narrowing, ported onto the database
 * with the small data sets of the Dart tests. The cases about safety levels, tags, tracker status and bookmarks are not here
 * because those facets are not in this slice (design 18.1).
 */
class LibraryOrderPortsTest {
    private suspend fun PagesEnv.ids(
        order: LibraryOrder,
        scope: LibraryScope = LibraryScope.All,
        filters: LibraryFilters = LibraryFilters(),
    ): List<String> =
        allPages(
            moe.boundless.core.model.library
                .LibraryQuery(scope, order, filters = filters),
            50,
        ).flatMap { page ->
            page.rows.map { it.series.mangaId }
        }

    private fun by(
        key: LibrarySortKey,
        descending: Boolean = false,
    ) = LibraryOrder.By(key, descending)

    @Test
    fun `every sort puts pinned titles first in both directions`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "a", known = 5, read = 1, score = 9.0, newCount = 4),
                        title(2, "b", known = 9, score = 3.0, newCount = 1, pinned = true),
                        title(3, "c", known = 1, read = 1, score = 6.0, newCount = 8),
                        title(4, "d", known = 7, score = 1.0, pinned = true),
                    ).save(database)
                val orders =
                    LibrarySortKey.entries
                        .filter {
                            it != LibrarySortKey.Random && it != LibrarySortKey.ReadingProgress
                        }.flatMap { listOf(by(it), by(it, true)) } +
                        listOf(
                            LibraryOrder.Progress(false),
                            LibraryOrder.Progress(true),
                            LibraryOrder.Shuffled(1L),
                            LibraryOrder.Custom(false),
                        )

                for (order in orders) {
                    val ids = ids(order)
                    assertEquals(4, ids.size, "$order")
                    assertEquals(setOf("m2", "m4"), ids.take(2).toSet(), "$order")
                }
            }
        }

    @Test
    fun `ties fall back to title then id whatever order the titles were saved in`() =
        runTest {
            val specs =
                listOf(
                    title(1, "Same", known = 3),
                    title(2, "Same", known = 3),
                    title(3, "Other", known = 3),
                )
            for (saved in listOf(specs, specs.reversed(), listOf(specs[1], specs[2], specs[0]))) {
                withPages {
                    PagesFixture.of(*saved.toTypedArray()).save(database)

                    assertEquals(listOf("m3", "m1", "m2"), ids(by(LibrarySortKey.ChapterCount)))
                }
            }
        }

    @Test
    fun `the title sort ignores case and reverses`() =
        runTest {
            withPages {
                PagesFixture.of(title(1, "banana"), title(2, "Apple"), title(3, "cherry")).save(database)

                assertEquals(listOf("m2", "m1", "m3"), ids(by(LibrarySortKey.Title)))
                assertEquals(listOf("m3", "m1", "m2"), ids(by(LibrarySortKey.Title, true)))
            }
        }

    @Test
    fun `last read keys by source and manga so equal titles do not collide`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "Twin", sourceId = "x", lastRead = 100),
                        title(2, "Twin", sourceId = "y", lastRead = 600),
                        title(3, "Never"),
                    ).save(database)

                assertEquals(listOf("m3", "m1", "m2"), ids(by(LibrarySortKey.LastRead)))
                assertEquals(listOf("m2", "m1", "m3"), ids(by(LibrarySortKey.LastRead, true)))
            }
        }

    @Test
    fun `unread count orders by unread and reverses`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "a", known = 10, read = 9),
                        title(2, "b", known = 10, read = 2),
                        title(3, "c", known = 4, read = 0),
                        title(4, "d"),
                    ).save(database)

                assertEquals(listOf("m4", "m1", "m3", "m2"), ids(by(LibrarySortKey.UnreadCount)))
                assertEquals(listOf("m2", "m3", "m1", "m4"), ids(by(LibrarySortKey.UnreadCount, true)))
            }
        }

    @Test
    fun `new chapters orders by the badge count`() =
        runTest {
            withPages {
                PagesFixture.of(title(1, "a", newCount = 3), title(2, "b", newCount = 0), title(3, "c", newCount = 9)).save(database)

                assertEquals(listOf("m2", "m1", "m3"), ids(by(LibrarySortKey.NewChapters)))
                assertEquals(listOf("m3", "m1", "m2"), ids(by(LibrarySortKey.NewChapters, true)))
            }
        }

    @Test
    fun `a title with no known total sorts below one with zero chapters`() =
        runTest {
            withPages {
                PagesFixture.of(title(1, "unknown"), title(2, "zero", known = 0), title(3, "some", known = 4)).save(database)

                assertEquals(listOf("m1", "m2", "m3"), ids(by(LibrarySortKey.ChapterCount)))
                assertEquals(listOf("m3", "m2", "m1"), ids(by(LibrarySortKey.ChapterCount, true)))
            }
        }

    @Test
    fun `a missing score and a missing date sort as the lowest`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "none"),
                        title(2, "zero", score = 0.0, latest = 0L),
                        title(3, "some", score = 4.5, latest = 900L),
                    ).save(database)

                assertEquals(listOf("m1", "m2", "m3"), ids(by(LibrarySortKey.TrackerScore)))
                assertEquals(listOf("m3", "m2", "m1"), ids(by(LibrarySortKey.TrackerScore, true)))
                assertEquals(listOf("m3", "m2", "m1"), ids(by(LibrarySortKey.LatestUpdated, true)))
            }
        }

    @Test
    fun `reading progress sinks unknown totals in both directions`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "none"),
                        title(2, "zero", known = 0),
                        title(3, "low", known = 10, read = 1),
                        title(4, "high", known = 10, read = 8),
                    ).save(database)

                assertEquals(listOf("m3", "m4", "m1", "m2"), ids(LibraryOrder.Progress(false)))
                assertEquals(listOf("m4", "m3", "m1", "m2"), ids(LibraryOrder.Progress(true)))
            }
        }

    @Test
    fun `an open chapter adds its share to the reading progress order`() =
        runTest {
            withPages {
                PagesFixture
                    .of(
                        title(1, "closed", known = 10, read = 2),
                        title(2, "open", known = 10, read = 2, openFraction = 0.5),
                    ).save(database)

                assertEquals(listOf("m1", "m2"), ids(LibraryOrder.Progress(false)))
            }
        }

    @Test
    fun `a shuffle is the same for one seed whatever order the titles were saved in`() =
        runTest {
            val specs = (0 until 20).map { title(it) }
            val orders =
                listOf(specs, specs.reversed()).map { saved ->
                    var seen = emptyList<String>()
                    withPages {
                        PagesFixture.of(*saved.toTypedArray()).save(database)
                        seen = ids(LibraryOrder.Shuffled(7L))
                    }
                    seen
                }

            assertEquals(orders[0], orders[1])
            assertEquals(20, orders[0].toSet().size)
        }

    @Test
    fun `the own order of a shelf lists the placed titles first and the rest by title`() =
        runTest {
            withPages {
                PagesFixture.of(title(1, "Zed"), title(2, "Beta"), title(3, "Alpha"), title(4, "Delta")).save(database)
                shelf("mine", listOf("m1", "m2", "m3", "m4"), placed = mapOf("m4" to 0, "m1" to 1))

                assertEquals(listOf("m4", "m1", "m3", "m2"), ids(LibraryOrder.Custom(false), LibraryScope.Shelf("mine")))
            }
        }

    @Test
    fun `the own order of a shelf keeps pinned first and unplaced last when reversed`() =
        runTest {
            withPages {
                PagesFixture.of(title(1, "a"), title(2, "b"), title(3, "c", pinned = true), title(4, "d")).save(database)
                shelf("mine", listOf("m1", "m2", "m3", "m4"), placed = mapOf("m1" to 0, "m2" to 1))

                assertEquals(listOf("m3", "m2", "m1", "m4"), ids(LibraryOrder.Custom(true), LibraryScope.Shelf("mine")))
            }
        }

    private fun PagesEnv.shelf(
        id: String,
        members: List<String>,
        placed: Map<String, Int>,
    ) {
        database.libraryCategoryEntityQueries.insertCategory(id, id, id, 0L, 1L, 1L, "libraryDefault", 0L, 1L)
        members.forEach { manga ->
            database.libraryEntryCategoryEntityQueries.insertMembership(id, "ext", manga, placed[manga]?.toLong())
        }
    }

    // The filters, with the four titles of the Dart test: a and b are comic sources, b is a novel source, c publishes both.
    private fun PagesEnv.saveFilterTitles() {
        PagesFixture
            .of(
                title(1, sourceId = "a", status = "Ongoing", medium = SourceMedium.Comics),
                title(2, sourceId = "a", status = "Completed", medium = SourceMedium.Comics),
                title(3, sourceId = "b", status = "Ongoing", medium = SourceMedium.Novel),
                title(4, sourceId = "c", status = null, medium = SourceMedium.Both),
            ).save(database)
    }

    private suspend fun PagesEnv.narrowed(filters: LibraryFilters) = ids(by(LibrarySortKey.Title), filters = filters)

    @Test
    fun `no facet leaves the list as it was`() =
        runTest {
            withPages {
                saveFilterTitles()

                assertEquals(listOf("m1", "m2", "m3", "m4"), narrowed(LibraryFilters()))
            }
        }

    @Test
    fun `a source facet keeps the titles of the picked sources`() =
        runTest {
            withPages {
                saveFilterTitles()

                assertEquals(listOf("m3", "m4"), narrowed(LibraryFilters(sourceIds = setOf("b", "c"))))
            }
        }

    @Test
    fun `the publication status facet reads the raw status text`() =
        runTest {
            withPages {
                saveFilterTitles()

                assertEquals(listOf("m1", "m3"), narrowed(LibraryFilters(statuses = setOf(MangaStatus.Ongoing))))
                assertEquals(listOf("m4"), narrowed(LibraryFilters(statuses = setOf(MangaStatus.Unknown))))
            }
        }

    @Test
    fun `the type facet counts a source that publishes both as comics and as novels`() =
        runTest {
            withPages {
                saveFilterTitles()

                assertEquals(listOf("m1", "m2", "m4"), narrowed(LibraryFilters(contentType = LibraryContentType.Comics)))
                assertEquals(listOf("m3", "m4"), narrowed(LibraryFilters(contentType = LibraryContentType.Novels)))
                assertEquals(listOf("m1", "m2", "m3", "m4"), narrowed(LibraryFilters(contentType = LibraryContentType.All)))
            }
        }

    @Test
    fun `a title with no medium counts as comics`() =
        runTest {
            withPages {
                PagesFixture.of(title(1, medium = null)).save(database)

                assertEquals(listOf("m1"), narrowed(LibraryFilters(contentType = LibraryContentType.Comics)))
                assertEquals(emptyList(), narrowed(LibraryFilters(contentType = LibraryContentType.Novels)))
            }
        }

    @Test
    fun `facets are anded together`() =
        runTest {
            withPages {
                saveFilterTitles()

                val filters =
                    LibraryFilters(sourceIds = setOf("a"), statuses = setOf(MangaStatus.Ongoing), contentType = LibraryContentType.Comics)

                assertEquals(listOf("m1"), narrowed(filters))
            }
        }

    @Test
    fun `a facet result can be empty and is one empty last page`() =
        runTest {
            withPages {
                saveFilterTitles()

                val query =
                    moe.boundless.core.model.library.LibraryQuery(
                        filters = LibraryFilters(sourceIds = setOf("c"), statuses = setOf(MangaStatus.Completed)),
                    )

                assertEquals(listOf(LibraryPage(emptyList(), null)), allPages(query, 10))
            }
        }

    @Test
    fun `a source picked twice in different case is two sources`() =
        runTest {
            withPages {
                saveFilterTitles()

                assertEquals(emptyList(), narrowed(LibraryFilters(sourceIds = setOf("A"))))
                assertTrue(narrowed(LibraryFilters(sourceIds = setOf("a"))).isNotEmpty())
            }
        }
}
