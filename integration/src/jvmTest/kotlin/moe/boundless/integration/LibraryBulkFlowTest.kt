package moe.boundless.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The bulk actions of the Library over two hundred real titles: the selection spans four pages, an action is one call to the
 * store, and a title that leaves the library keeps the marks and the history of its chapters.
 */
class LibraryBulkFlowTest {
    private val count = 200

    @Test
    fun `removing two hundred selected titles empties the library and keeps their read marks`() =
        flowTest { graph ->
            val saved = graph.saveTitles(count, known = 10)
            saved.forEach { graph.readMarks.markRead(it, listOf("c1", "c2")).ok() }
            val library = graph.libraryScreen()
            val loaded = library.loadEverything(count)
            assertEquals(count, loaded.totalTitles)

            library.send(LibraryEvent.StartSelection(loaded.cards.first().key))
            library.send(LibraryEvent.SelectAll)
            library.await("every card picked") { it.selection.count == count }
            library.send(LibraryEvent.RemoveSelected)

            // The page and the count come from different reads, so the page can be empty a moment before the count says why.
            val empty = library.await("an empty library") { it.emptyReason == LibraryEmptyReason.NoTitles }
            assertEquals(LibraryEmptyReason.NoTitles, empty.emptyReason)
            assertEquals(0, empty.totalTitles)
            assertFalse(empty.selection.active)
            assertEquals(null, empty.bulk)
            assertEquals(0, graph.library.observeCount().first())
            assertTrue(
                graph.library
                    .observeSavedKeys()
                    .first()
                    .isEmpty(),
            )
            assertEquals(2L * count, graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity"))
        }

    @Test
    fun `marking two hundred selected titles unread takes every mark off in one call`() =
        flowTest { graph ->
            val saved = graph.saveTitles(count, known = 10)
            saved.forEach { graph.readMarks.markRead(it, listOf("c1", "c2", "c3")).ok() }
            assertEquals(3L * count, graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity"))
            val library = graph.libraryScreen()
            val loaded = library.loadEverything(count)
            assertTrue(loaded.cards.all { it.readChapters == 3 && it.unreadChapters == 7 })

            library.send(LibraryEvent.StartSelection(loaded.cards.first().key))
            library.send(LibraryEvent.SelectAll)
            library.await("every card picked") { it.selection.count == count }
            library.send(LibraryEvent.MarkSelectedUnread)

            val done = library.await("every card unread") { state -> state.cards.size == count && state.cards.all { it.readChapters == 0 } }
            assertTrue(done.cards.all { it.unreadChapters == 10 && it.progressPermille == 0 })
            assertEquals("Marked ${3 * count} chapters as unread.", library.await("the message") { it.message != null }.message?.text)
            assertFalse(done.selection.active)
            assertEquals(0L, graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity"))
            assertTrue(done.continueReading.isEmpty())
        }

    @Test
    fun `marking selected titles read fetches each chapter list from its source`() =
        flowTest { graph ->
            graph.installFlowSource()
            listOf(Saved.berserk, Saved.vagabond, Saved.monster).forEach { graph.saveFromPage(it) }
            val library = graph.libraryScreen()
            val loaded = library.await("the three cards") { it.cards.size == 3 }
            library.send(LibraryEvent.StartSelection(loaded.cards.first().key))
            library.send(LibraryEvent.SelectAll)
            library.await("every card picked") { it.selection.count == 3 }

            library.send(LibraryEvent.MarkSelectedRead)

            val done = library.await("every chapter read") { state -> state.cards.all { it.unreadChapters == 0 } && state.message != null }
            assertEquals("Marked 9 chapters as read across 3 titles.", done.message?.text)
            // Berserk, Monster and Vagabond, by title.
            assertEquals(listOf(6, 1, 2), done.cards.map { it.readChapters })
            assertTrue(done.cards.all { it.progressPermille == 1000 })
            // Each title's list came from the source, which was asked once for each.
            listOf("berserk", "vagabond", "monster").forEach {
                assertTrue(graph.network.requestsTo("${FlowSource.API}/series/$it/chapters").isNotEmpty())
            }
            assertEquals(libraryKey(Saved.berserk), done.cards.first().key)
        }

    @Test
    fun `pinning two hundred selected titles puts them all first and a second tap unpins them`() =
        flowTest { graph ->
            graph.saveTitles(count, known = 10)
            val library = graph.libraryScreen()
            val loaded = library.loadEverything(count)
            library.send(LibraryEvent.StartSelection(loaded.cards.first().key))
            library.send(LibraryEvent.SelectAll)
            library.await("every card picked") { it.selection.count == count }

            library.send(LibraryEvent.TogglePinSelected)
            library.await("every card pinned") { state -> state.cards.size == count && state.cards.all { it.pinned } }

            library.send(
                LibraryEvent.StartSelection(
                    library.state.cards
                        .first()
                        .key,
                ),
            )
            library.send(LibraryEvent.SelectAll)
            library.await("every card picked again") { it.selection.count == count }
            library.send(LibraryEvent.TogglePinSelected)
            // With every title pinned the loaded prefix is the first page again, so the list is read to its end afterwards.
            library.await("no card pinned") { state -> state.cards.isNotEmpty() && state.cards.none { it.pinned } }
            library.loadEverything(count)
        }
}
