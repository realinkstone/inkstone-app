package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

/**
 * The oracle of design 16. A fixture of a few hundred titles with ties on every sort column, pinned titles, unknown totals and
 * several sources, statuses and mediums is saved in a real database, and for every sort and direction, scope, chip, facet and
 * search, and two page sizes, the pages the database gives are exactly the pages [moe.boundless.core.model.library.LibraryOrdering]
 * gives over the same data: every row once, the pinned titles first and only on the first page, and `next` null only at the end.
 */
class LibraryPagesOracleTest {
    private val fixture = PagesFixture.create()
    private val sizes = listOf(5, 64)

    private fun sweep(key: LibrarySortKey) =
        runTest(timeout = 5.minutes) {
            withPages {
                fixture.save(database)
                for (descending in listOf(false, true)) {
                    for (scope in Narrowings.scopes) {
                        for (narrowing in Narrowings.all) {
                            for (size in sizes) {
                                val query = query(scope, LibraryOrder.By(key, descending), narrowing)
                                val label = "$key descending=$descending $scope ${narrowing.name} size=$size"
                                assertPagesEqual(fixture.expected(query), allPages(query, size), size, label)
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun `the title sort pages equal the reference in every combination`() = sweep(LibrarySortKey.Title)

    @Test
    fun `the date added sort pages equal the reference in every combination`() = sweep(LibrarySortKey.DateAdded)

    @Test
    fun `the last read sort pages equal the reference in every combination`() = sweep(LibrarySortKey.LastRead)

    @Test
    fun `the latest updated sort pages equal the reference in every combination`() = sweep(LibrarySortKey.LatestUpdated)

    @Test
    fun `the unread count sort pages equal the reference in every combination`() = sweep(LibrarySortKey.UnreadCount)

    @Test
    fun `the new chapters sort pages equal the reference in every combination`() = sweep(LibrarySortKey.NewChapters)

    @Test
    fun `the chapter count sort pages equal the reference in every combination`() = sweep(LibrarySortKey.ChapterCount)

    @Test
    fun `the tracker score sort pages equal the reference in every combination`() = sweep(LibrarySortKey.TrackerScore)
}
