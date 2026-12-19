package moe.boundless.feature.reader.session

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceManga
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The reading clock: when it runs, when it is credited to a chapter, and when its time is dropped. */
class SessionControllerTimeTest {
    private val tap = ReaderEvent.Tap(0.5, 0.5)

    @Test
    fun `time is credited to the chapter every two minutes while the reader is in front`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            advance(119_999)
            assertEquals(0L, row("c2")?.timeReadMs)
            advance(1)
            assertEquals(120_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `with Collect Reading Statistics off no time is credited but the chapter keeps its row`() =
        runSessionTest {
            fixture.statistics.update { it.copy(collectEnabled = false) }
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            advance(240_000)

            assertEquals(0L, row("c2")?.timeReadMs)
            assertNotNull(row("c2"))
        }

    @Test
    fun `switching Collect Reading Statistics back on counts from there`() =
        runSessionTest {
            fixture.statistics.update { it.copy(collectEnabled = false) }
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(120_000)
            assertEquals(0L, row("c2")?.timeReadMs)

            fixture.statistics.update { it.copy(collectEnabled = true) }
            send(tap)
            advance(120_000)

            assertEquals(120_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `idle time past the cap is not credited`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            advance(240_000)

            assertEquals(180_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `input keeps the clock counting`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            advance(100_000)
            send(tap)
            advance(100_000)
            send(tap)
            advance(40_000)

            assertEquals(240_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `a viewport report counts as input so a reader who only scrolls is not cut off`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            for (minute in 1..6) {
                advance(60_000)
                send(ReaderEvent.ComicViewport("c2", page = 0, cell = 0, cellCount = 0, extent = 1000.0, offset = minute * 100.0))
                settle()
            }

            assertEquals(360_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `a page decoding is not the reader doing anything`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            advance(170_000)
            send(ReaderEvent.PageDecoded("c2", 0, 0.7))
            advance(70_000)

            assertEquals(180_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `nothing counts while the screen is stopped`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(60_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(60_000L, row("c2")?.timeReadMs)

            advance(600_000)
            assertEquals(60_000L, row("c2")?.timeReadMs)

            send(ReaderEvent.ScreenStarted)
            settle()
            advance(30_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(90_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `no time counts before the view says the reader is in front`() =
        runSessionTest {
            start()
            advance(300_000)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(0L, row("c2")?.timeReadMs)
        }

    @Test
    fun `a chapter change credits the time to the chapter left`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(90_000)
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(90_000L, row("c2")?.timeReadMs)
            assertEquals(0L, row("c3")?.timeReadMs)

            advance(30_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(90_000L, row("c2")?.timeReadMs)
            assertEquals(30_000L, row("c3")?.timeReadMs)
        }

    @Test
    fun `a chapter that comes into view in a strip gets the time from there and the one left keeps what came before`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            onLane { progress.stitched(true) }
            advance(50_000)
            moveTo(0.2, chapterId = "c3")

            assertEquals("c3", chapterId)
            assertEquals(50_000L, row("c2")?.timeReadMs)
            assertEquals(0L, row("c3")?.timeReadMs)

            advance(30_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(50_000L, row("c2")?.timeReadMs)
            assertEquals(30_000L, row("c3")?.timeReadMs)
        }

    @Test
    fun `a jump credits the time to the chapter left too`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(45_000)
            onLane { steps.open("c5", null) }

            assertEquals(45_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `closing credits the last stretch`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(75_000)
            send(ReaderEvent.Close)
            settle()

            assertEquals(75_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `a stop does not credit the same time again`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(75_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            send(ReaderEvent.Close)
            settle()

            assertEquals(75_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `reading time and the position both survive a position write that replaces the row`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(60_000)
            moveTo(0.5)
            advance(4_000)

            val row = assertNotNull(row("c2"))
            assertEquals(0.5, row.progressFraction)
            assertEquals(0L, row.timeReadMs, "the clock is credited on its own beat, a position write does not reset it")

            advance(56_000)
            assertEquals(120_000L, row("c2")?.timeReadMs)
            assertEquals(0.5, row("c2")?.progressFraction)
        }

    @Test
    fun `auto scroll counts as reading with no touches`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            onLane { host.update { it.copy(autoScroll = ReaderAutoScroll(playing = true, pointsPerSecond = 40.0)) } }

            advance(600_000)

            assertEquals(600_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `a screen that started before the chapter opened counts from the open and not from the start`() {
        val gate = CompletableDeferred<Outcome<SourceManga>>()
        runSessionTest(configure = { detailsHandler = { gate.await() } }) {
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(60_000)
            gate.complete(Outcome.Success(testManga(MANGA)))
            settle()
            assertNotNull(row("c2"))

            advance(30_000)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(30_000L, row("c2")?.timeReadMs)
        }
    }

    @Test
    fun `a stop before the chapter opened writes nothing and counts nothing`() {
        val gate = CompletableDeferred<Outcome<SourceManga>>()
        runSessionTest(configure = { detailsHandler = { gate.await() } }) {
            send(ReaderEvent.ScreenStopped)
            settle()
            assertNull(row("c2"))

            gate.complete(Outcome.Success(testManga(MANGA)))
            settle()
            advance(300_000)

            assertEquals(0L, row("c2")?.timeReadMs)
        }
    }

    @Test
    fun `a title that failed to open starts counting when the retry opens it`() {
        var failing = true
        runSessionTest(
            configure = {
                detailsHandler = { if (failing) Outcome.Failure(FAILURE) else Outcome.Success(testManga(MANGA)) }
            },
        ) {
            send(ReaderEvent.ScreenStarted)
            settle()
            assertNull(row("c2"))

            failing = false
            send(ReaderEvent.Retry)
            settle()
            advance(45_000)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(45_000L, row("c2")?.timeReadMs)
        }
    }
}
