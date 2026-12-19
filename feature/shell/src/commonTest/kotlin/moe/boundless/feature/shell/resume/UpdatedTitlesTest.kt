package moe.boundless.feature.shell.resume

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.forLibrary
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.testLibraryRow
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.shell.SRC
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The Updates read: the NewChapters order, hidden titles dropped by the page, a short page asked again but not for ever. */
class UpdatedTitlesTest {
    private val gate = ShellGate.of(ContentRules().forLibrary(LibraryContentSettings()), emptyList())

    private fun FakeLibrary.save(
        manga: String,
        count: Int,
        rating: ContentRating? = null,
        pinned: Boolean = false,
    ) {
        seed(testNewEntry(mangaId = manga, sourceId = SRC, rating = rating), pinned = pinned, newCount = count)
    }

    private suspend fun read(
        library: FakeLibrary,
        pages: LibraryPages = library,
    ): List<String>? = UpdatedTitles(pages).read(gate)?.map { it.series.mangaId }

    @Test
    fun `it lists the titles with new chapters most first and at most five`() =
        runTest {
            val library = FakeLibrary()
            for (i in 1..8) library.save("t$i", count = i)
            library.save("none", count = 0)

            assertEquals(listOf("t8", "t7", "t6", "t5", "t4"), read(library))
        }

    @Test
    fun `a library with no new chapters lists nothing`() =
        runTest {
            val library = FakeLibrary()
            library.save("a", count = 0)

            assertEquals(emptyList(), read(library))
        }

    @Test
    fun `an empty library lists nothing`() =
        runTest {
            assertEquals(emptyList(), read(FakeLibrary()))
        }

    @Test
    fun `it asks for one page when nothing is hidden`() =
        runTest {
            val library = FakeLibrary()
            for (i in 1..8) library.save("t$i", count = i)

            read(library)

            assertEquals(1, library.pageCalls)
        }

    @Test
    fun `it stops at the first plain title since the order puts those last`() =
        runTest {
            val library = FakeLibrary(scanLimit = 2)
            library.save("a", count = 3)
            library.save("b", count = 0)
            library.save("c", count = 0)
            library.save("d", count = 0)

            assertEquals(listOf("a"), read(library))
            assertEquals(1, library.pageCalls)
        }

    @Test
    fun `it asks again past hidden titles until it has enough`() =
        runTest {
            val library = FakeLibrary(scanLimit = 2)
            for (i in 1..4) library.save("hidden$i", count = 50 - i, rating = ContentRating.Restricted)
            for (i in 1..6) library.save("shown$i", count = 10 - i)

            assertEquals(listOf("shown1", "shown2", "shown3", "shown4", "shown5"), read(library))
        }

    @Test
    fun `it asks again at most four more times`() =
        runTest {
            val library = FakeLibrary(scanLimit = 1)
            for (i in 1..20) library.save("hidden$i", count = 100 - i, rating = ContentRating.Restricted)
            library.save("shown", count = 1)

            assertEquals(emptyList(), read(library))
            assertEquals(5, library.pageCalls)
        }

    @Test
    fun `it asks the new chapters order descending for five rows with the rule of the gate`() =
        runTest {
            val asked = mutableListOf<Triple<LibraryQuery, LibraryCursor?, Int>>()
            val seen = mutableListOf<LibraryVisibility>()
            val pages =
                object : LibraryPages by FakeLibrary() {
                    override suspend fun page(
                        query: LibraryQuery,
                        after: LibraryCursor?,
                        limit: Int,
                        visibility: LibraryVisibility,
                    ): Outcome<LibraryPage> {
                        asked += Triple(query, after, limit)
                        seen += visibility
                        return Outcome.Success(LibraryPage(emptyList(), next = null))
                    }
                }

            UpdatedTitles(pages).read(gate)

            val query = asked.single().first
            assertEquals(LibraryOrder.By(LibrarySortKey.NewChapters, descending = true), query.order)
            assertEquals(5, asked.single().third)
            assertNull(asked.single().second)
            assertEquals(gate.visibility, seen.single())
        }

    @Test
    fun `a cursor that does not move ends the read`() =
        runTest {
            var calls = 0
            val stuck = LibraryCursor(position = 3)
            val pages =
                object : LibraryPages by FakeLibrary() {
                    override suspend fun page(
                        query: LibraryQuery,
                        after: LibraryCursor?,
                        limit: Int,
                        visibility: LibraryVisibility,
                    ): Outcome<LibraryPage> {
                        calls += 1
                        return Outcome.Success(LibraryPage(listOf(testLibraryRow("a", newCount = 1)), next = stuck))
                    }
                }

            assertEquals(listOf("a", "a"), UpdatedTitles(pages).read(gate)?.map { it.series.mangaId })
            assertEquals(2, calls)
        }

    @Test
    fun `a refused read is null whether it is the first or a later one`() =
        runTest {
            val library = FakeLibrary()
            library.save("a", count = 2)
            library.failWith = AppError.Storage("The library could not be read.")

            assertNull(read(library))

            var calls = 0
            val pages =
                object : LibraryPages by FakeLibrary() {
                    override suspend fun page(
                        query: LibraryQuery,
                        after: LibraryCursor?,
                        limit: Int,
                        visibility: LibraryVisibility,
                    ): Outcome<LibraryPage> {
                        calls += 1
                        return if (calls == 1) {
                            Outcome.Success(LibraryPage(emptyList(), next = LibraryCursor(position = 2)))
                        } else {
                            Outcome.Failure(AppError.Storage("The library could not be read."))
                        }
                    }
                }
            assertNull(UpdatedTitles(pages).read(gate))
        }
}
