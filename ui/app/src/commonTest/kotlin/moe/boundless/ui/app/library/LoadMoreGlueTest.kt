package moe.boundless.ui.app.library

import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LoadMoreGlueTest {
    private suspend fun asked(vararg windows: LibraryWindow): List<LibraryEvent> = loadMoreRequests(flowOf(*windows)).toList()

    @Test
    fun `a window within twelve cards of the end asks for the next page`() =
        runTest {
            assertEquals(listOf<LibraryEvent>(LibraryEvent.LoadMore), asked(LibraryWindow(lastVisibleIndex = 48, cardCount = 60)))
        }

    @Test
    fun `a window one card short of that does not ask`() =
        runTest {
            assertTrue(asked(LibraryWindow(lastVisibleIndex = 47, cardCount = 60)).isEmpty())
        }

    @Test
    fun `the same index with a larger count asks again`() =
        runTest {
            val events = asked(LibraryWindow(59, 60), LibraryWindow(59, 62))
            assertEquals(2, events.size)
        }

    @Test
    fun `a first page that does not fill the window keeps asking`() =
        runTest {
            assertEquals(3, asked(LibraryWindow(5, 6), LibraryWindow(11, 12), LibraryWindow(17, 18)).size)
        }

    @Test
    fun `an empty list does not ask because the first page is the holders own request`() =
        runTest {
            assertTrue(asked(LibraryWindow(-1, 0), LibraryWindow(0, 0)).isEmpty())
        }

    @Test
    fun `nothing visible yet does not ask`() =
        runTest {
            assertTrue(asked(LibraryWindow(-1, 60)).isEmpty())
        }

    @Test
    fun `no windows ask for nothing`() =
        runTest {
            assertTrue(loadMoreRequests(emptyFlow()).toList().isEmpty())
        }

    @Test
    fun `the card index leaves out the items before the first card`() {
        assertEquals(11, lastCardIndex(lastVisibleItemIndex = 12, leadingItems = 1))
        assertEquals(12, lastCardIndex(lastVisibleItemIndex = 12, leadingItems = 0))
    }

    @Test
    fun `a Continue row alone in view does not count as a card`() =
        runTest {
            val window = LibraryWindow(lastCardIndex(lastVisibleItemIndex = 0, leadingItems = 1), cardCount = 5)
            assertTrue(asked(window).isEmpty())
        }

    @Test
    fun `the footer in view counts as the last card`() =
        runTest {
            // 60 cards, a Continue row before them and the footer after: the footer is item 61 and card index 60.
            val window = LibraryWindow(lastCardIndex(lastVisibleItemIndex = 61, leadingItems = 1), cardCount = 60)
            assertEquals(1, asked(window).size)
        }
}
