package moe.boundless.feature.library.screen

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.library.LibraryBulkAction
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibrarySelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryBulkReadTest {
    private fun chapters(count: Int): List<SourceChapter> =
        List(count) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) }

    private fun LibraryFixture.serve(
        sourceId: String,
        handler: suspend (String) -> Outcome<List<SourceChapter>>,
    ): FakeSourceClient {
        installed.add(testInstalled(sourceId))
        val served = FakeSourceClient(sourceId).also { it.chaptersHandler = handler }
        runtime.clients[sourceId] = served
        return served
    }

    @Test
    fun `MarkSelectedRead marks every chapter of each title and counts chapters and titles`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.client.chaptersHandler = { Outcome.Success(chapters(3)) }
            f.library.seed(entry("a"))
            f.library.seed(entry("b"))
            f.settle()
            f.send(LibraryEvent.SelectAll)

            f.send(LibraryEvent.MarkSelectedRead)

            assertEquals("Marked 6 chapters as read across 2 titles.", f.state.message?.text)
            assertEquals(false, f.state.message?.isError)
            assertEquals(LibrarySelection(), f.state.selection)
            assertNull(f.state.bulk)
            assertEquals(listOf("read ext:a c1,c2,c3", "read ext:b c1,c2,c3"), f.readMarks.calls)
        }

    @Test
    fun `chapters already read are not counted and nothing new says so`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.client.chaptersHandler = { Outcome.Success(chapters(2)) }
            f.library.seed(entry("a"))
            f.library.seed(entry("b"))
            f.readMarks.set(seriesOf("a"), ReadState(readChapterIds = setOf("c1", "c2")))
            f.settle()
            f.send(LibraryEvent.SelectAll)
            f.send(LibraryEvent.MarkSelectedRead)
            assertEquals("Marked 2 chapters as read across 1 title.", f.state.message?.text)

            f.send(LibraryEvent.SelectAll)
            f.send(LibraryEvent.MarkSelectedRead)
            assertEquals("Nothing to mark as read.", f.state.message?.text)
            assertEquals(false, f.state.message?.isError)
        }

    @Test
    fun `a title whose fetch fails or whose source is gone or off is skipped`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.client.chaptersHandler =
                { id -> if (id == "bad") Outcome.Failure(AppError.Network("Offline")) else Outcome.Success(chapters(2)) }
            f.library.seed(entry("good", title = "A good"))
            f.library.seed(entry("bad", title = "B bad"))
            f.library.seed(entry("gone", title = "C gone", source = "gone"))
            f.library.seed(entry("off", title = "D off", source = "off"))
            f.library.seed(entry("empty", title = "E empty", source = "empty"))
            f.serve("off") { Outcome.Success(chapters(2)) }
            f.installed.setEnabled("off", false)
            f.serve("empty") { Outcome.Success(emptyList()) }
            f.settle()
            f.send(LibraryEvent.SelectAll)

            f.send(LibraryEvent.MarkSelectedRead)

            assertEquals("Marked 2 chapters as read across 1 title.", f.state.message?.text)
            assertEquals(listOf("read ext:good c1,c2"), f.readMarks.calls)
            assertEquals(LibrarySelection(), f.state.selection)
        }

    @Test
    fun `a title of a locked source is skipped`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", source = "adult"))
            f.installed.add(testInstalled("adult", rating = SourceContentRating.Restricted))
            f.settle()
            f.send(LibraryEvent.SelectAll)

            f.send(LibraryEvent.MarkSelectedRead)

            assertEquals("Nothing to mark as read.", f.state.message?.text)
            assertTrue(f.readMarks.calls.isEmpty())
        }

    @Test
    fun `three titles are fetched at a time and one per source`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            var inFlight = 0
            var mostInFlight = 0
            val perSource = HashMap<String, Int>()
            var mostPerSource = 0
            val layout = mapOf("s1" to 3, "s2" to 2, "s3" to 1, "s4" to 1)
            for ((source, titles) in layout) {
                f.serve(source) {
                    inFlight += 1
                    mostInFlight = maxOf(mostInFlight, inFlight)
                    val here = (perSource[source] ?: 0) + 1
                    perSource[source] = here
                    mostPerSource = maxOf(mostPerSource, here)
                    delay(10)
                    perSource[source] = here - 1
                    inFlight -= 1
                    Outcome.Success(chapters(2))
                }
                for (i in 0 until titles) f.library.seed(entry("$source-$i", source = source))
            }
            f.settle()
            f.send(LibraryEvent.SelectAll)

            f.send(LibraryEvent.MarkSelectedRead)

            assertEquals(3, mostInFlight)
            assertEquals(1, mostPerSource)
            assertEquals("Marked 14 chapters as read across 7 titles.", f.state.message?.text)
            assertEquals(7, f.readMarks.calls.size)
        }

    @Test
    fun `bulk progress climbs title by title and clears`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val gates = listOf("s1", "s2", "s3").associateWith { CompletableDeferred<Unit>() }
            for ((source, gate) in gates) {
                f.serve(source) {
                    gate.await()
                    Outcome.Success(chapters(1))
                }
                f.library.seed(entry("m", source = source))
            }
            f.settle()
            f.send(LibraryEvent.SelectAll)

            f.vm.onEvent(LibraryEvent.MarkSelectedRead)
            f.runNow()
            assertEquals(LibraryBulkProgress(LibraryBulkAction.MarkRead, done = 0, total = 3), f.state.bulk)

            gates.getValue("s2").complete(Unit)
            f.runNow()
            assertEquals(1, f.state.bulk?.done)
            gates.getValue("s1").complete(Unit)
            f.runNow()
            assertEquals(2, f.state.bulk?.done)

            f.vm.onEvent(LibraryEvent.MarkSelectedUnread)
            f.runNow()
            assertEquals(LibraryBulkAction.MarkRead, f.state.bulk?.action)

            gates.getValue("s3").complete(Unit)
            f.settle()
            assertNull(f.state.bulk)
            assertEquals("Marked 3 chapters as read across 3 titles.", f.state.message?.text)
            assertTrue(f.readMarks.calls.none { it.startsWith("unreadAll") })
        }

    @Test
    fun `a mark that cannot be written fails the action and keeps the selection`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.client.chaptersHandler = { Outcome.Success(chapters(2)) }
            f.seedTitles(3)
            f.settle()
            f.send(LibraryEvent.SelectAll)
            f.readMarks.failWith = AppError.Storage("Marks are read only.")

            f.send(LibraryEvent.MarkSelectedRead)

            assertEquals("Marks are read only.", f.state.message?.text)
            assertEquals(true, f.state.message?.isError)
            assertEquals(3, f.state.selection.count)
            assertTrue(f.state.selection.active)
            assertNull(f.state.bulk)
        }

    @Test
    fun `MarkSelectedUnread clears the read marks in one call and counts them`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.readMarks.set(seriesOf("t000"), ReadState(readChapterIds = setOf("c1", "c2")))
            f.readMarks.set(seriesOf("t001"), ReadState(readChapterIds = setOf("c1")))
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.send(LibraryEvent.ToggleSelected("ext:t001"))

            f.send(LibraryEvent.MarkSelectedUnread)

            assertEquals(listOf("unreadAll ext:t000,ext:t001"), f.readMarks.calls)
            assertEquals("Marked 3 chapters as unread.", f.state.message?.text)
            assertEquals(LibrarySelection(), f.state.selection)

            f.send(LibraryEvent.StartSelection("ext:t002"))
            f.send(LibraryEvent.MarkSelectedUnread)
            assertEquals("Nothing to mark as unread.", f.state.message?.text)
        }

    @Test
    fun `a failing mark unread keeps the selection`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.readMarks.failWith = AppError.Storage("Cannot clear marks.")

            f.send(LibraryEvent.MarkSelectedUnread)

            assertEquals("Cannot clear marks.", f.state.message?.text)
            assertEquals(setOf("ext:t000"), f.state.selection.keys)
            assertNull(f.state.bulk)
        }

    @Test
    fun `a hidden title is never in the selection so no bulk action reaches it`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, libraryActions = LibraryContentSettings(matureAction = ContentAction.Hide))
            f.client.chaptersHandler = { Outcome.Success(chapters(1)) }
            f.library.seed(entry("shown"))
            f.library.seed(entry("hidden", rating = ContentRating.Mature))
            f.settle()
            f.send(LibraryEvent.SelectAll)

            f.send(LibraryEvent.MarkSelectedRead)

            assertEquals(listOf("read ext:shown c1"), f.readMarks.calls)
        }
}
