package moe.boundless.feature.series

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Refresh, retry and every way a load can fail (design sections 5.6 and 11). */
class SeriesViewModelRefreshTest {
    private val offline = AppError.Network("You are offline.")

    // Refresh

    @Test
    fun `refresh empties the response cache and then asks for the details and the chapters again`() =
        runSeriesTest {
            send(SeriesEvent.Refresh)

            assertEquals(1, cache.invalidations)
            assertEquals(2, fake.detailsCalls.size)
            assertEquals(2, fake.chaptersCalls.size)
            assertEquals(SeriesPhase.Ready, state.phase)
            assertFalse(state.isRefreshing)
            assertNull(state.message)
        }

    @Test
    fun `refresh keeps what is shown while it runs`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest {
            fake.holdDetailsUntil(gate)
            fake.holdChaptersUntil(gate)

            send(SeriesEvent.Refresh)

            assertTrue(state.isRefreshing)
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("A Series", state.header?.title)
            assertEquals(30, state.chapters.rows.size)
            assertFalse(state.chapters.isLoading)

            gate.complete(Unit)
            settle()

            assertFalse(state.isRefreshing)
        }
    }

    @Test
    fun `refresh shows the new details and the new chapters`() {
        var title = "Old Title"
        var count = 3
        runSeriesTest(
            prepare = {
                detailsHandler = { Outcome.Success(testManga(mangaId = MANGA_ID, title = title)) }
                chaptersHandler = { Outcome.Success(chaptersOf(count)) }
            },
        ) {
            assertEquals("Old Title", state.header?.title)
            assertEquals(3, state.chapters.total)

            title = "New Title"
            count = 5
            send(SeriesEvent.Refresh)

            assertEquals("New Title", state.header?.title)
            assertEquals(5, state.chapters.total)
        }
    }

    @Test
    fun `a second refresh while one runs is ignored`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest {
            fake.holdDetailsUntil(gate)

            send(SeriesEvent.Refresh)
            send(SeriesEvent.Refresh)

            assertEquals(1, cache.invalidations)
            assertEquals(2, fake.detailsCalls.size)
            gate.complete(Unit)
        }
    }

    @Test
    fun `refresh is ignored while the first load runs`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdDetailsUntil(gate) }) {
            send(SeriesEvent.Refresh)

            assertEquals(0, cache.invalidations)
            assertEquals(1, fake.detailsCalls.size)
            gate.complete(Unit)
        }
    }

    @Test
    fun `a refresh that fails keeps the page and shows one error message`() =
        runSeriesTest {
            fake.detailsHandler = { Outcome.Failure(offline) }

            send(SeriesEvent.Refresh)

            assertEquals(SeriesPhase.Ready, state.phase)
            assertNull(state.error)
            assertEquals("A Series", state.header?.title)
            assertEquals(30, state.chapters.rows.size)
            assertNull(state.chapters.error)
            assertFalse(state.isRefreshing)
            assertEquals("You are offline.", state.message?.text)
            assertEquals(true, state.message?.isError)
        }

    @Test
    fun `a refresh that fails leaves the chapters it asked for out of the page`() {
        var count = 30
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Success(chaptersOf(count)) } }) {
            fake.detailsHandler = { Outcome.Failure(offline) }
            count = 31

            send(SeriesEvent.Refresh)

            assertEquals(30, state.chapters.total)
        }
    }

    @Test
    fun `a message clears only by its own id and a newer failure brings a newer message`() =
        runSeriesTest {
            fake.detailsHandler = { Outcome.Failure(offline) }
            send(SeriesEvent.Refresh)
            val first = assertNotNull(state.message)

            send(SeriesEvent.MessageShown(first.id + 100))
            assertEquals(first, state.message)

            send(SeriesEvent.Refresh)
            val second = assertNotNull(state.message)
            assertNotEquals(first.id, second.id)

            send(SeriesEvent.MessageShown(first.id))
            assertEquals(second, state.message)

            send(SeriesEvent.MessageShown(second.id))
            assertNull(state.message)
        }

    @Test
    fun `a refresh that cannot load the source shows a message too`() =
        runSeriesTest {
            runtime.loadFailures[SOURCE_ID] = AppError.Source("The script did not load.")

            send(SeriesEvent.Refresh)

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("The script did not load.", state.message?.text)
            assertEquals(30, state.chapters.rows.size)
        }

    @Test
    fun `a refresh whose chapters fail keeps the rows and shows the error beside them`() =
        runSeriesTest {
            fake.chaptersHandler = { Outcome.Failure(AppError.Http(503, "The source is down.")) }

            send(SeriesEvent.Refresh)

            assertEquals(SeriesPhase.Ready, state.phase)
            assertNull(state.message)
            assertEquals("The source is down.", state.chapters.error?.message)
            assertEquals(ErrorKind.Http, state.chapters.error?.kind)
            assertEquals(30, state.chapters.rows.size)
            assertEquals("A Series", state.header?.title)
            assertFalse(state.isRefreshing)
        }

    // The first load fails

    @Test
    fun `details that fail with no header kept are a failed page with a retry`() =
        runSeriesTest(prepare = { detailsHandler = { Outcome.Failure(offline) } }) {
            assertEquals(SeriesPhase.Failed, state.phase)
            assertEquals("You are offline.", state.error?.message)
            assertEquals(ErrorKind.Network, state.error?.kind)
            assertNull(state.header)
            assertNull(state.message)
            assertTrue(state.chapters.rows.isEmpty())
        }

    @Test
    fun `a source that cannot be loaded is a failed page`() =
        runSeriesTest(settle = false) {
            runtime.loadFailures[SOURCE_ID] = AppError.Source("The script did not load.")
            settle()

            assertEquals(SeriesPhase.Failed, state.phase)
            assertEquals("The script did not load.", state.error?.message)
            assertEquals(ErrorKind.Source, state.error?.kind)
        }

    @Test
    fun `a challenge keeps the origin the engine verified`() =
        runSeriesTest(prepare = { detailsHandler = { Outcome.Failure(AppError.Challenge("https://example.com", "Check needed.")) } }) {
            assertEquals(ErrorKind.Challenge, state.error?.kind)
            assertEquals("https://example.com", state.error?.challengeOrigin)
        }

    @Test
    fun `retry after a failed page loads again without emptying the cache`() {
        var fail = true
        runSeriesTest(
            prepare = {
                detailsHandler = { if (fail) Outcome.Failure(offline) else Outcome.Success(testManga(mangaId = MANGA_ID, title = "Back")) }
            },
        ) {
            assertEquals(SeriesPhase.Failed, state.phase)

            fail = false
            send(SeriesEvent.Retry)

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("Back", state.header?.title)
            assertNull(state.error)
            assertEquals(30, state.chapters.rows.size)
            assertEquals(0, cache.invalidations)
            assertEquals(2, fake.chaptersCalls.size)
        }
    }

    @Test
    fun `retry shows the page loading while it runs`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { detailsHandler = { Outcome.Failure(offline) } }) {
            fake.detailsHandler = {
                gate.await()
                Outcome.Success(testManga(mangaId = MANGA_ID))
            }

            send(SeriesEvent.Retry)

            assertEquals(SeriesPhase.Loading, state.phase)
            assertNull(state.error)

            gate.complete(Unit)
            settle()
            assertEquals(SeriesPhase.Ready, state.phase)
        }
    }

    @Test
    fun `retry that fails again is a failed page again`() =
        runSeriesTest(prepare = { detailsHandler = { Outcome.Failure(offline) } }) {
            send(SeriesEvent.Retry)

            assertEquals(SeriesPhase.Failed, state.phase)
            assertEquals(2, fake.detailsCalls.size)
        }

    @Test
    fun `refresh on a failed page loads it again and empties the cache`() {
        var fail = true
        runSeriesTest(
            prepare = {
                detailsHandler = { if (fail) Outcome.Failure(offline) else Outcome.Success(testManga(mangaId = MANGA_ID)) }
            },
        ) {
            fail = false
            send(SeriesEvent.Refresh)

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(1, cache.invalidations)
        }
    }

    @Test
    fun `retry on a page that did not fail does nothing`() =
        runSeriesTest {
            val calls = fake.detailsCalls.size

            send(SeriesEvent.Retry)

            assertEquals(calls, fake.detailsCalls.size)
            assertEquals(0, cache.invalidations)
        }

    // The chapter list fails

    @Test
    fun `chapters that fail keep the header and name the failure in the chapter area`() =
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Failure(AppError.Parse("Not a chapter list.")) } }) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertNull(state.error)
            assertNull(state.message)
            assertEquals("A Series", state.header?.title)
            assertEquals("Not a chapter list.", state.chapters.error?.message)
            assertEquals(ErrorKind.Parse, state.chapters.error?.kind)
            assertFalse(state.chapters.isLoading)
            assertTrue(state.chapters.rows.isEmpty())
            assertNull(state.resume)
        }

    @Test
    fun `retry after a chapter failure asks for the chapters alone`() {
        var fail = true
        runSeriesTest(
            prepare = { chaptersHandler = { if (fail) Outcome.Failure(offline) else Outcome.Success(chaptersOf(4)) } },
        ) {
            fail = false
            send(SeriesEvent.Retry)

            assertNull(state.chapters.error)
            assertEquals(4, state.chapters.rows.size)
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(2, fake.chaptersCalls.size)
            assertEquals(0, cache.invalidations)
        }
    }

    @Test
    fun `a retry of the chapters shows them loading and clears the old error`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Failure(offline) } }) {
            fake.chaptersHandler = {
                gate.await()
                Outcome.Success(chaptersOf(2))
            }

            send(SeriesEvent.Retry)

            assertTrue(state.chapters.isLoading)
            assertNull(state.chapters.error)
            assertEquals("A Series", state.header?.title)

            gate.complete(Unit)
            settle()
            assertEquals(2, state.chapters.rows.size)
        }
    }

    @Test
    fun `a retry of the chapters that fails again names the new failure`() =
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Failure(offline) } }) {
            fake.chaptersHandler = { Outcome.Failure(AppError.Source("Script error.")) }

            send(SeriesEvent.Retry)

            assertEquals("Script error.", state.chapters.error?.message)
            assertNull(state.message)
        }

    @Test
    fun `a retry of the chapters on a source that cannot load names that failure`() =
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Failure(offline) } }) {
            runtime.loadFailures[SOURCE_ID] = AppError.Source("The script did not load.")

            send(SeriesEvent.Retry)

            assertEquals("The script did not load.", state.chapters.error?.message)
            assertEquals(SeriesPhase.Ready, state.phase)
        }

    @Test
    fun `leaving while a load runs cancels it and publishes nothing more`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdChaptersUntil(gate) }) {
            val seen = recordStates()
            leave()
            val count = seen.size

            gate.complete(Unit)
            settle()

            assertEquals(count, seen.size)
        }
    }
}
