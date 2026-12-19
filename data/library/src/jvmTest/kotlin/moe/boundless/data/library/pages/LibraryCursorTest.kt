package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * A cursor is opaque to the holder and meaningful to the pages: for an indexed order it is the last row the call scanned, so
 * the next page continues after it even when that row has gone; for an order made in memory it is a position.
 */
class LibraryCursorTest {
    private val fixture = PagesFixture.create()

    private fun by(
        key: LibrarySortKey,
        descending: Boolean = false,
    ) = LibraryOrder.By(key, descending)

    @Test
    fun `an indexed cursor holds the sort value and the tie break of the last row of the page`() =
        runTest {
            withPages {
                fixture.save(database)
                for (key in listOf(
                    LibrarySortKey.Title,
                    LibrarySortKey.DateAdded,
                    LibrarySortKey.ChapterCount,
                    LibrarySortKey.TrackerScore,
                )) {
                    for (descending in listOf(false, true)) {
                        val query = query(LibraryScope.All, by(key, descending))
                        val page = pages.page(query, null, 25).ok()
                        val last = page.rows.last()
                        val cursor = assertNotNull(page.next)

                        assertEquals(last.titleKey, cursor.titleKey, "$key $descending")
                        assertEquals(last.series.sourceId, cursor.sourceId)
                        assertEquals(last.series.mangaId, cursor.mangaId)
                        assertEquals(
                            SortIndex.of(key).valueOf(last),
                            if (key ==
                                LibrarySortKey.Title
                            ) {
                                0.0
                            } else {
                                cursor.sortValue
                            },
                            "$key $descending",
                        )
                    }
                }
            }
        }

    @Test
    fun `a call that scanned hidden rows returns the cursor of the last row it scanned`() =
        runTest {
            withPages {
                sqlite.seedBulkTitles(2_500)
                val query = query(LibraryScope.All, by(LibrarySortKey.Title))
                val firstBatches =
                    pages
                        .page(query, null, 960)
                        .ok()
                        .rows
                        .filter { !it.pinned }
                val visible = firstBatches.take(3).map { it.key }.toSet()

                val page = pages.page(query, null, 10, hiding { it.key !in visible }).ok()

                // Three rows are shown, and the call stopped at the bound: eight batches of 120 rows.
                assertEquals(
                    visible,
                    page.rows
                        .filter { !it.pinned }
                        .map { it.key }
                        .toSet(),
                )
                assertEquals(SortIndex.Title.cursorOf(firstBatches[8 * RefineLoop.MIN_BATCH - 1]), page.next)
            }
        }

    @Test
    fun `the next page continues after a cursor whose row has since been removed`() =
        runTest {
            withPages {
                fixture.save(database)
                val query = query(LibraryScope.All, by(LibrarySortKey.LastRead, descending = true))
                val first = pages.page(query, null, 20).ok()
                val last = first.rows.last()
                database.libraryEntryEntityQueries.deleteByKey(last.series.sourceId, last.series.mangaId)

                val rest = allPagesFrom(query, first.next, 20)

                val expected = fixture.expected(query).filter { !it.pinned && it.key != last.key }.drop(first.rows.count { !it.pinned } - 1)
                assertEquals(expected.map { it.key }, rest.keys())
            }
        }

    @Test
    fun `a cursor of an order made in memory is the position of the next title`() =
        runTest {
            withPages {
                fixture.save(database)
                val query = query(LibraryScope.All, LibraryOrder.Progress(false))

                val first = pages.page(query, null, 25).ok()
                val second = pages.page(query, first.next, 25).ok()

                assertEquals(LibraryCursor(position = 25), first.next)
                assertEquals(LibraryCursor(position = 50), second.next)
            }
        }

    @Test
    fun `an order made in memory ends exactly when the titles do`() =
        runTest {
            withPages {
                fixture.save(database)
                val query = query(LibraryScope.All, LibraryOrder.Shuffled(2L))
                val unpinned = fixture.rows.count { !it.pinned }

                val page = pages.page(query, LibraryCursor(position = unpinned - 3), 25).ok()

                assertEquals(LibraryPage(page.rows, null), page)
                assertEquals(3, page.rows.size)
            }
        }

    @Test
    fun `a position past the end is an empty last page`() =
        runTest {
            withPages {
                fixture.save(database)

                val page = pages.page(query(LibraryScope.All, LibraryOrder.Progress(true)), LibraryCursor(position = 10_000), 25).ok()

                assertEquals(LibraryPage(emptyList(), null), page)
            }
        }

    private suspend fun PagesEnv.allPagesFrom(
        query: moe.boundless.core.model.library.LibraryQuery,
        start: LibraryCursor?,
        size: Int,
    ): List<LibraryPage> {
        val pages = mutableListOf<LibraryPage>()
        var cursor = start
        while (cursor != null) {
            val page = this.pages.page(query, cursor, size).ok()
            pages += page
            cursor = page.next
        }
        return pages
    }
}
