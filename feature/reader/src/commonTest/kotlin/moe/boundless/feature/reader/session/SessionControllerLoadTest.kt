package moe.boundless.feature.reader.session

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.data.testing.testChapter
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** A load in flight: what is ignored while it runs, what a newer load or a closing reader drops, and a failing answer. */
class SessionControllerLoadTest {
    @Test
    fun `a step while the next chapter is loading is ignored`() {
        val gate = CompletableDeferred<Outcome<ChapterContent>>()
        runSessionTest(
            configure = {
                pagesHandler = { _, id, _ -> if (id == "c3") gate.await() else Outcome.Success(comicPages()) }
            },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            assertEquals(ReaderBody.Loading, state.body)
            assertEquals("c3", chapterId)

            send(ReaderEvent.NextChapter)
            send(ReaderEvent.PreviousChapter)
            settle()
            assertEquals("c3", chapterId)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)

            gate.complete(Outcome.Success(comicPages()))
            settle()
            assertIs<ReaderBody.Comic>(state.body)
            assertEquals("c3", chapterId)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
        }
    }

    @Test
    fun `a step while the first body is still loading is ignored`() {
        val gate = CompletableDeferred<Outcome<ChapterContent>>()
        runSessionTest(configure = { pagesHandler = { _, _, _ -> gate.await() } }) {
            start()
            assertEquals(ReaderBody.Loading, state.body)

            send(ReaderEvent.NextChapter)
            settle()
            assertEquals("c2", chapterId)
            assertEquals(listOf("m1/c2"), client.pagesCalls)

            gate.complete(Outcome.Success(comicPages()))
            settle()
            assertIs<ReaderBody.Comic>(state.body)
            assertEquals("c2", chapterId)
        }
    }

    @Test
    fun `a load that a newer one replaced publishes nothing`() {
        val slow = CompletableDeferred<Outcome<ChapterContent>>()
        val fast = CompletableDeferred<Outcome<ChapterContent>>()
        var calls = 0
        runSessionTest(
            configure = {
                pagesHandler = { _, id, _ ->
                    if (id != "c3") {
                        Outcome.Success(comicPages())
                    } else {
                        calls += 1
                        if (calls == 1) slow.await() else fast.await()
                    }
                }
            },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            assertEquals(ReaderBody.Loading, state.body)

            onLane { steps.reload() }
            fast.complete(Outcome.Success(comicPages(2)))
            settle()
            assertEquals(
                2,
                assertIs<ReaderBody.Comic>(state.body)
                    .book.chapters
                    .single()
                    .pages.size,
            )

            slow.complete(Outcome.Success(comicPages(9)))
            settle()
            assertEquals(
                2,
                assertIs<ReaderBody.Comic>(state.body)
                    .book.chapters
                    .single()
                    .pages.size,
            )
        }
    }

    @Test
    fun `a load that fails shows the error under the new chapter and a step still works`() {
        runSessionTest(
            configure = {
                pagesHandler = { _, id, _ -> if (id == "c3") Outcome.Failure(FAILURE) else Outcome.Success(comicPages()) }
            },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("No connection.", assertIs<ReaderBody.Failed>(state.body).error.message)
            assertEquals("c3", chapterId)

            send(ReaderEvent.NextChapter)
            settle()
            assertEquals("c4", chapterId)
            assertIs<ReaderBody.Comic>(state.body)
        }
    }

    @Test
    fun `a progress report for the chapter just left does not pull the reader back`() =
        runSessionTest {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            moveTo(0.9, chapterId = "c2")
            advance(10_000)

            assertEquals("c3", chapterId)
            assertEquals(1.0, row("c2")?.progressFraction)
            assertEquals(0.0, row("c3")?.progressFraction)
        }

    @Test
    fun `a source that repeats a chapter id is stepped through by place`() =
        runSessionTest(
            chapters =
                listOf(
                    testChapter("c1", "Chapter 1", 1.0),
                    testChapter("c2", "Chapter 2", 2.0),
                    testChapter("c2", "Chapter 2 again", 3.0),
                    testChapter("c3", "Chapter 4", 4.0),
                ),
        ) {
            start()
            assertEquals(1, state.chapter?.position)

            send(ReaderEvent.NextChapter)
            settle()
            assertEquals(2, state.chapter?.position)
            assertEquals("Chapter 2 again", state.chapter?.label)

            send(ReaderEvent.NextChapter)
            settle()
            assertEquals(3, state.chapter?.position)
            assertEquals("c3", chapterId)
            assertNotEquals(ReaderBody.Loading, state.body)
        }

    @Test
    fun `nothing steps once the reader is closing`() =
        runSessionTest {
            start()
            send(ReaderEvent.Close)
            settle()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c2", chapterId)
            assertEquals(listOf("m1/c2"), client.pagesCalls)
            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `a load that outlives the reader publishes nothing`() {
        val gate = CompletableDeferred<Outcome<ChapterContent>>()
        runSessionTest(
            configure = {
                pagesHandler = { _, id, _ -> if (id == "c3") gate.await() else Outcome.Success(comicPages()) }
            },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.Close)
            settle()

            gate.complete(Outcome.Success(comicPages()))
            settle()

            assertEquals(ReaderBody.Loading, state.body)
        }
    }
}
