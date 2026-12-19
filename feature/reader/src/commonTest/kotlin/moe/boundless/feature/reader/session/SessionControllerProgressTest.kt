package moe.boundless.feature.reader.session

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.session.chapters.RecordingAccount
import moe.boundless.feature.reader.session.chapters.SENTINEL_FRACTION
import moe.boundless.feature.reader.session.chapters.runSessionTest
import moe.boundless.feature.reader.session.chapters.sentinelSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** When the position is written, what a flush writes, the account cadence, completion, and the lookahead the movement starts. */
class SessionControllerProgressTest {
    private val paged = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr))

    @Test
    fun `a position is written four seconds after the viewport moves and not before`() =
        runSessionTest {
            start()
            moveTo(0.5)

            advance(3_999)
            assertEquals(0.0, row("c2")?.progressFraction)

            advance(1)
            assertEquals(0.5, row("c2")?.progressFraction)
        }

    @Test
    fun `movement inside the delay is written once with the latest position`() =
        runSessionTest {
            start()
            moveTo(0.1)
            advance(2_000)
            moveTo(0.3)
            advance(2_000)

            assertEquals(0.3, row("c2")?.progressFraction)
        }

    @Test
    fun `a move smaller than half a percent is not worth a write`() =
        runSessionTest {
            start()
            moveTo(0.003)
            advance(5_000)

            assertEquals(0.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a reader that does not move never writes again`() =
        runSessionTest {
            start()
            fixture.history.record(sentinelSession())
            advance(60_000)

            assertEquals(SENTINEL_FRACTION, row("c2")?.progressFraction)
        }

    @Test
    fun `a seed is held in place of an unlanded zero until the view lands`() =
        runSessionTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4))
            start()
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals(0.4, row("c2")?.progressFraction)

            moveTo(0.0)
            advance(4_000)
            assertEquals(0.4, row("c2")?.progressFraction)

            send(ReaderEvent.LandingHandled(landing.id))
            settle()
            moveTo(0.0)
            advance(4_000)
            assertEquals(0.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a jump holds the saved place of the chapter until the view lands`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c4", progress = 0.5))
            start()
            onLane { steps.open("c4", null) }
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals(2, landing.page)
            assertEquals(0.5, row("c4")?.progressFraction, "the open itself writes the saved place and not zero")

            moveTo(0.0)
            advance(4_000)
            assertEquals(0.5, row("c4")?.progressFraction)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(0.5, row("c4")?.progressFraction, "a flush before the view lands does not write the unlanded zero")

            send(ReaderEvent.ScreenStarted)
            send(ReaderEvent.LandingHandled(landing.id))
            settle()
            moveTo(0.0)
            advance(4_000)
            assertEquals(0.0, row("c4")?.progressFraction)
        }

    @Test
    fun `a next step holds the saved place of the chapter until the view lands`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c3", progress = 0.5))
            start()
            send(ReaderEvent.NextChapter)
            settle()
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals("c3", landing.chapterId)
            assertEquals(0.5, row("c3")?.progressFraction, "the open itself writes the saved place and not zero")

            moveTo(0.0)
            advance(4_000)
            assertEquals(0.5, row("c3")?.progressFraction)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(0.5, row("c3")?.progressFraction, "a flush before the view lands does not write the unlanded zero")

            send(ReaderEvent.ScreenStarted)
            send(ReaderEvent.LandingHandled(landing.id))
            settle()
            moveTo(0.0)
            advance(4_000)
            assertEquals(0.0, row("c3")?.progressFraction)
        }

    @Test
    fun `closing before the view of a stepped chapter has landed never overwrites its saved place`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c3", progress = 0.5))
            start()
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.Close)
            settle()

            assertEquals(0.5, row("c3")?.progressFraction)
        }

    @Test
    fun `a real move before the view lands ends the hold`() =
        runSessionTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4))
            start()
            moveTo(0.6)
            advance(4_000)

            assertEquals(0.6, row("c2")?.progressFraction)
        }

    @Test
    fun `leaving before the view has landed never overwrites the resume`() =
        runSessionTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.7))
            start()
            send(ReaderEvent.Close)
            settle()

            assertEquals(0.7, row("c2")?.progressFraction)
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }

    @Test
    fun `opening a resume records its position and not zero`() =
        runSessionTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.6))
            start()

            assertEquals(0.6, row("c2")?.progressFraction)
        }

    @Test
    fun `stopping the screen writes the position at once`() =
        runSessionTest {
            start()
            moveTo(0.3)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(0.3, row("c2")?.progressFraction)
        }

    @Test
    fun `closing the reader writes the position at once`() =
        runSessionTest {
            start()
            moveTo(0.45)
            send(ReaderEvent.Close)
            settle()

            assertEquals(0.45, row("c2")?.progressFraction)
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }

    @Test
    fun `opening the series from the missing chapter screen writes what is pending too`() =
        runSessionTest {
            start()
            moveTo(0.45)
            send(ReaderEvent.OpenSeries)
            settle()

            assertEquals(0.45, row("c2")?.progressFraction)
        }

    @Test
    fun `a stop with nothing moved since the last write writes nothing`() =
        runSessionTest {
            start()
            fixture.history.record(sentinelSession())
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(SENTINEL_FRACTION, row("c2")?.progressFraction)
        }

    @Test
    fun `a stop that follows a start writes what moved in between`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            moveTo(0.2)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(0.2, row("c2")?.progressFraction)

            send(ReaderEvent.ScreenStarted)
            moveTo(0.35)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(0.35, row("c2")?.progressFraction)
        }

    @Test
    fun `the account hears the position at most every forty five seconds while the reader moves`() {
        lateinit var account: RecordingAccount
        runSessionTest {
            account = RecordingAccount(now = { fixture.clock.now().toEpochMilliseconds() })
            fixture.seams = ReaderSeams(account = account)
            start()

            // Writes land every four seconds, at 4 and on to 52 seconds. The open itself was the first push.
            for (step in 1..13) {
                moveTo(step * 0.05)
                advance(4_000)
            }

            assertEquals(2, account.pushes.size)
            val (first, second) = account.pushes
            assertEquals("c2", first.first.chapterId)
            assertEquals(0.0, first.second)
            assertTrue(second.third - first.third >= 45_000L)
            assertEquals(12 * 0.05, second.second)
        }
    }

    @Test
    fun `a flush always pushes to the account`() {
        lateinit var account: RecordingAccount
        runSessionTest {
            account = RecordingAccount()
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.1)
            advance(4_000)
            assertEquals(1, account.pushes.size, "the write four seconds after the open is too soon after the first push")

            moveTo(0.2)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(2, account.pushes.size)
            assertEquals(0.2, account.pushes.last().second)
        }
    }

    @Test
    fun `the delay writes again after a stop that dropped it`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            moveTo(0.3)
            advance(1_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(0.3, row("c2")?.progressFraction)

            send(ReaderEvent.ScreenStarted)
            settle()
            moveTo(0.6)
            advance(4_000)

            assertEquals(0.6, row("c2")?.progressFraction)
        }

    @Test
    fun `the delay writes again after the chapter on screen was finished`() =
        runSessionTest {
            start()
            moveTo(0.3)
            advance(1_000)
            onLane { progress.finished("c2") }
            assertEquals(1.0, row("c2")?.progressFraction)

            moveTo(0.6)
            advance(4_000)

            assertEquals(0.6, row("c2")?.progressFraction)
        }

    @Test
    fun `a write armed before a stitch lands and the delay writes again once the strip is one chapter`() =
        runSessionTest {
            start()
            moveTo(0.3)
            advance(1_000)
            onLane { progress.stitched(true) }
            advance(5_000)
            assertEquals(0.3, row("c2")?.progressFraction, "the share was the one chapter's")

            onLane { progress.stitched(false) }
            moveTo(0.6)
            advance(4_000)

            assertEquals(0.6, row("c2")?.progressFraction)
        }

    @Test
    fun `a stop pushes the position the cadence held back to the account`() {
        val account = RecordingAccount()
        runSessionTest {
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.4)
            advance(4_000)
            assertEquals(0.4, row("c2")?.progressFraction)
            assertEquals(listOf(0.0), account.pushes.map { it.second })

            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(listOf(0.0, 0.4), account.pushes.map { it.second })
        }
    }

    @Test
    fun `a close pushes the position the cadence held back to the account`() {
        val account = RecordingAccount()
        runSessionTest {
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.4)
            advance(4_000)
            send(ReaderEvent.Close)
            settle()

            assertEquals(listOf(0.0, 0.4), account.pushes.map { it.second })
        }
    }

    @Test
    fun `a position the cadence held back is pushed once`() {
        val account = RecordingAccount()
        runSessionTest {
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.4)
            advance(4_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            send(ReaderEvent.ScreenStarted)
            settle()
            send(ReaderEvent.ScreenStopped)
            settle()
            send(ReaderEvent.Close)
            settle()

            assertEquals(listOf(0.0, 0.4), account.pushes.map { it.second })
        }
    }

    @Test
    fun `stepping back pushes the position the cadence held back in the chapter left`() {
        val account = RecordingAccount()
        runSessionTest {
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.4)
            advance(4_000)
            send(ReaderEvent.PreviousChapter)
            settle()
            assertEquals("c1", chapterId)
            assertEquals(
                listOf("c2" to 0.0, "c2" to 0.4, "c1" to 0.0),
                account.pushes.map { it.first.chapterId to it.second },
            )

            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(3, account.pushes.size, "the chapter left is not pushed again")
        }
    }

    @Test
    fun `a finished chapter is not pushed afterwards with the position held back before it`() {
        val account = RecordingAccount()
        runSessionTest {
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.4)
            advance(4_000)
            onLane { progress.finished("c2") }
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(listOf(0.0), account.pushes.map { it.second })
            assertEquals(1, account.finished.size)
        }
    }

    @Test
    fun `a position the cadence held back is not pushed once history is paused`() {
        val account = RecordingAccount()
        runSessionTest {
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.4)
            advance(4_000)
            fixture.incognito.set(true)
            settle()
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(listOf(0.0), account.pushes.map { it.second })
        }
    }
}
