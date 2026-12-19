package moe.boundless.feature.reader.session

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Retry, the early access countdown and a reload: the chapter on screen is loaded again, and the chrome and the dock stay. */
class SessionControllerRetryTest {
    private val failC3: suspend (String, String, Boolean) -> Outcome<ChapterContent> = { _, id, _ ->
        if (id == "c3") Outcome.Failure(FAILURE) else Outcome.Success(comicPages())
    }

    @Test
    fun `retry after stepping reloads the chapter on screen and keeps the chrome`() =
        runSessionTest {
            start()
            client.pagesHandler = failC3
            send(ReaderEvent.NextChapter)
            settle()
            assertIs<ReaderBody.Failed>(state.body)
            assertEquals("c3", chapterId)

            send(ReaderEvent.ToggleChrome)
            settle()
            assertEquals(false, state.chrome.visible)

            client.pagesHandler = { _, _, _ -> Outcome.Success(comicPages()) }
            send(ReaderEvent.Retry)
            settle()

            val book = assertIs<ReaderBody.Comic>(state.body).book
            assertEquals("c3", book.chapters.single().chapterId)
            assertEquals("c3", chapterId)
            assertEquals("m1/c3", client.pagesCalls.last())
            assertEquals(false, state.chrome.visible, "the chrome stays as it was")
            assertEquals(ReaderPhase.Ready, state.phase)
            assertNull(state.error)
            assertEquals(2, state.chapter?.position)
        }

    @Test
    fun `retry asks the source past the cache`() {
        val bypass = mutableListOf<Boolean>()
        runSessionTest(
            configure = {
                pagesHandler = { _, id, skip ->
                    bypass += skip
                    if (id == "c2") Outcome.Success(comicPages()) else Outcome.Failure(FAILURE)
                }
            },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.Retry)
            settle()

            assertEquals(listOf(false, false, true), bypass)
        }
    }

    @Test
    fun `retry on a body that is shown does nothing`() =
        runSessionTest {
            start()
            send(ReaderEvent.Retry)
            settle()

            assertEquals(listOf("m1/c2"), client.pagesCalls)
            assertIs<ReaderBody.Comic>(state.body)
        }

    @Test
    fun `retry on a body that is loading does nothing`() {
        val gate = CompletableDeferred<Outcome<ChapterContent>>()
        runSessionTest(
            configure = {
                pagesHandler = { _, id, _ -> if (id == "c3") gate.await() else Outcome.Success(comicPages()) }
            },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.Retry)
            settle()

            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)
            gate.complete(Outcome.Success(comicPages()))
            settle()
            assertIs<ReaderBody.Comic>(state.body)
        }
    }

    @Test
    fun `retry on a chapter that came back empty asks again`() {
        var empty = true
        runSessionTest(
            configure = {
                pagesHandler = { _, _, _ ->
                    Outcome.Success(if (empty) ChapterContent(emptyList(), null, null) else comicPages())
                }
            },
        ) {
            start()
            assertEquals(ReaderBody.Empty, state.body)

            empty = false
            send(ReaderEvent.Retry)
            settle()

            assertIs<ReaderBody.Comic>(state.body)
        }
    }

    @Test
    fun `retry of the first chapter's failed body reloads it and not the title`() {
        var failing = true
        runSessionTest(
            configure = {
                pagesHandler = { _, _, _ -> if (failing) Outcome.Failure(FAILURE) else Outcome.Success(comicPages()) }
            },
        ) {
            start()
            assertIs<ReaderBody.Failed>(state.body)
            assertEquals(ReaderPhase.Ready, state.phase)

            failing = false
            send(ReaderEvent.Retry)
            settle()

            assertIs<ReaderBody.Comic>(state.body)
            assertEquals(1, client.detailsCalls.size, "the title was fetched once")
            assertEquals("c2", chapterId)
        }
    }

    @Test
    fun `a reload puts a paged comic back on the cell its share stands for`() =
        runSessionTest(
            settings = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            start()
            moveTo(0.34, page = 1)
            onLane { steps.reload() }

            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals(1, landing.page)
            assertNull(landing.fraction)
        }

    @Test
    fun `a reload of a strip lands on the share the reader was at`() =
        runSessionTest {
            start()
            moveTo(0.6)
            onLane { steps.reload() }

            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals(0.6, landing.fraction)
            assertNull(landing.page)
        }

    @Test
    fun `a reload at the top lands nowhere`() =
        runSessionTest {
            start()
            onLane { steps.reload() }

            assertNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
        }

    @Test
    fun `a reload before the view landed keeps the held resume`() =
        runSessionTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4))
            start()
            onLane { steps.reload() }

            assertEquals(0.4, assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing).fraction)
        }

    @Test
    fun `a reload asks the source past the cache`() {
        val bypass = mutableListOf<Boolean>()
        runSessionTest(
            configure = {
                pagesHandler = { _, _, skip ->
                    bypass += skip
                    Outcome.Success(comicPages())
                }
            },
        ) {
            start()
            onLane { steps.reload() }

            assertEquals(listOf(false, true), bypass)
        }
    }

    @Test
    fun `a reload while the first body is still loading is left alone`() {
        val gate = CompletableDeferred<Outcome<ChapterContent>>()
        runSessionTest(configure = { pagesHandler = { _, _, _ -> gate.await() } }) {
            start()
            onLane { steps.reload() }
            assertEquals(listOf("m1/c2"), client.pagesCalls)

            gate.complete(Outcome.Success(comicPages()))
            settle()
            assertIs<ReaderBody.Comic>(state.body)
        }
    }

    @Test
    fun `a reload shows the chapter loading and keeps the dock`() {
        val gate = CompletableDeferred<Outcome<ChapterContent>>()
        var calls = 0
        runSessionTest(
            configure = {
                pagesHandler = { _, _, _ ->
                    calls += 1
                    if (calls == 1) Outcome.Success(comicPages()) else gate.await()
                }
            },
        ) {
            start()
            onLane { steps.reload() }

            assertEquals(ReaderBody.Loading, state.body)
            assertEquals("c2", state.chapter?.id)
            assertEquals(true, state.chrome.visible)
            gate.complete(Outcome.Success(comicPages()))
            settle()
            assertIs<ReaderBody.Comic>(state.body)
        }
    }

    @Test
    fun `a locked chapter counts down and unlocking loads it again`() {
        var unlocked = false
        runSessionTest(
            chapters =
                listOf(
                    testChapter("c1", "Chapter 1", 1.0),
                    testChapter("c2", "Chapter 2 (Locked, unlocks in 5h 3m)", 2.0),
                ),
            configure = {
                pagesHandler = { _, _, _ ->
                    Outcome.Success(if (unlocked) comicPages() else ChapterContent(emptyList(), null, null))
                }
            },
        ) {
            start()
            val locked = assertIs<ReaderBody.Locked>(state.body)
            assertEquals(fixture.clock.now().toEpochMilliseconds() + (5 * 60 + 3) * 60 * 1000L, locked.unlockAtEpochMillis)

            unlocked = true
            send(ReaderEvent.Unlocked)
            settle()

            assertIs<ReaderBody.Comic>(state.body)
            assertEquals(2, client.pagesCalls.size)
        }
    }

    @Test
    fun `stepping into a locked chapter shows its countdown`() =
        runSessionTest(
            chapters =
                listOf(
                    testChapter("c1", "Chapter 1", 1.0),
                    testChapter("c2", "Chapter 2", 2.0),
                    testChapter("c3", "Chapter 3 (Locked, unlocks in 2h)", 3.0),
                ),
            configure = {
                pagesHandler = { _, id, _ ->
                    Outcome.Success(if (id == "c3") ChapterContent(emptyList(), null, null) else comicPages())
                }
            },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            val locked = assertIs<ReaderBody.Locked>(state.body)
            assertEquals(fixture.clock.now().toEpochMilliseconds() + 2 * 60 * 60 * 1000L, locked.unlockAtEpochMillis)
            assertEquals("c3", chapterId)
        }

    @Test
    fun `an unlock for a body that is not locked does nothing`() =
        runSessionTest {
            start()
            send(ReaderEvent.Unlocked)
            settle()

            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }
}
