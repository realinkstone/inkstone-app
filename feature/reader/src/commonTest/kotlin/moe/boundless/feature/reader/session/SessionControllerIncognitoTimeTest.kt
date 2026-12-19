package moe.boundless.feature.reader.session

import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Reading time while history is paused, by the session switch or by a source that is always incognito. */
class SessionControllerIncognitoTimeTest {
    @Test
    fun `incognito writes no row and discards the time`() =
        runSessionTest {
            fixture.incognito.set(true)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(300_000)
            moveTo(0.5)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertNull(row("c2"))
            fixture.incognito.set(false)
            settle()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(30_000)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(30_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `a source that is always incognito writes no row and no time`() =
        runSessionTest(source = testInstalled(SRC).copy(alwaysIncognito = true)) {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(300_000)
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.Close)
            settle()

            assertNull(row("c2"))
            assertNull(row("c3"))
        }

    @Test
    fun `turning incognito on drops the time not yet credited and what follows`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(120_000)
            advance(30_000)
            assertEquals(120_000L, row("c2")?.timeReadMs)

            fixture.incognito.set(true)
            settle()
            advance(60_000)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(120_000L, row("c2")?.timeReadMs)
        }

    @Test
    fun `turning incognito off again does not credit the paused stretch`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            fixture.incognito.set(true)
            settle()
            advance(60_000)
            fixture.incognito.set(false)
            settle()
            advance(30_000)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(30_000L, row("c2")?.timeReadMs)
        }
}
