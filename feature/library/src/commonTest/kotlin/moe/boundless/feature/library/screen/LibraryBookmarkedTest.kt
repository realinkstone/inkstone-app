package moe.boundless.feature.library.screen

import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Bookmarked filter: titles with a starred chapter, kept in step with the stars while the filter is on. */
class LibraryBookmarkedTest {
    private fun LibraryFixture.ids(): List<String> = state.cards.map { it.series.mangaId }

    private fun LibraryFixture.seedThree() {
        library.seed(entry("1", title = "Alpha"))
        library.seed(entry("2", title = "Bravo"))
        library.seed(entry("3", title = "Charlie"))
    }

    @Test
    fun `the Bookmarked filter keeps the titles with a starred chapter and counts as a facet`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedThree()
            f.marks.bookmark(seriesOf("2"))
            f.settle()
            assertEquals(listOf("1", "2", "3"), f.ids())
            assertFalse(f.state.narrowing.facetsActive)

            f.send(LibraryEvent.SetBookmarkedOnly(true))

            assertEquals(listOf("2"), f.ids())
            assertTrue(f.state.narrowing.bookmarkedOnly)
            assertTrue(f.state.narrowing.facetsActive)
            assertTrue(f.state.narrowing.isNarrowing)

            f.send(LibraryEvent.SetBookmarkedOnly(false))

            assertEquals(listOf("1", "2", "3"), f.ids())
            assertFalse(f.state.narrowing.facetsActive)
        }

    @Test
    fun `with no starred title the filter shows the no match state and Clear Filters brings the titles back`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedThree()
            f.settle()

            f.send(LibraryEvent.SetBookmarkedOnly(true))

            assertTrue(f.state.cards.isEmpty())
            assertEquals(LibraryEmptyReason.NoMatches, f.state.emptyReason)

            f.send(LibraryEvent.ClearFilters)

            assertFalse(f.state.narrowing.bookmarkedOnly)
            assertEquals(listOf("1", "2", "3"), f.ids())
        }

    @Test
    fun `a chapter starred while the filter is on adds its title to the list`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedThree()
            f.marks.bookmark(seriesOf("1"))
            f.settle()
            f.send(LibraryEvent.SetBookmarkedOnly(true))
            assertEquals(listOf("1"), f.ids())

            f.marks.bookmark(seriesOf("3"))
            f.stars.update { it.setStarred(seriesOf("3"), listOf("c1"), true, now = 5) }
            f.settle()

            assertEquals(listOf("1", "3"), f.ids())
        }

    @Test
    fun `a star changing while the filter is off asks the list for nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedThree()
            f.settle()
            val calls = f.pages.calls.size

            f.stars.update { it.setStarred(seriesOf("2"), listOf("c1"), true, now = 5) }
            f.settle()

            assertEquals(calls, f.pages.calls.size)
        }
}
