package moe.boundless.feature.reader.session

import moe.boundless.core.common.Outcome
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.session.chapters.RecordingAccount
import moe.boundless.feature.reader.session.chapters.RecordingHandoff
import moe.boundless.feature.reader.session.chapters.RecordingPresence
import moe.boundless.feature.reader.session.chapters.SENTINEL_FRACTION
import moe.boundless.feature.reader.session.chapters.runSessionTest
import moe.boundless.feature.reader.session.chapters.sentinelSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A link or a shell request can pop the reader right after ScreenStopped, before the stop was handled, and the screen's scope
 * is cancelled with the holder. The destroy hook writes what is still pending, and nothing twice.
 */
class SessionControllerDestroyTest {
    @Test
    fun `a pop right after the stop still writes the last position and the reading time once`() =
        runSessionTest {
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(30_000)
            moveTo(0.5)
            send(ReaderEvent.ScreenStopped)
            fixture.close()
            fixture.runPending()

            val row = row("c2")
            assertEquals(0.5, row?.progressFraction)
            assertEquals(30_000L, row?.timeReadMs)
        }

    @Test
    fun `a second hook after a stop writes nothing more`() {
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        val account = RecordingAccount()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff, account = account)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            advance(30_000)
            moveTo(0.5)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(0.5, row("c2")?.progressFraction)
            val pushes = account.pushes.size

            // A sentinel stands for a write: it would be replaced by the position if the hook wrote again.
            fixture.history.record(sentinelSession())
            fixture.close()
            fixture.runPending()

            assertEquals(SENTINEL_FRACTION, row("c2")?.progressFraction)
            assertEquals(30_000L, row("c2")?.timeReadMs)
            assertEquals(pushes, account.pushes.size)
            assertEquals(1, presence.stops, "the stop already told Discord")
            assertEquals(1, handoff.clears, "the pop clears Handoff, the one thing a stop leaves")
        }
    }

    @Test
    fun `a pop after a close writes nothing more`() {
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.seams = ReaderSeams(handoff = handoff)
            start()
            moveTo(0.5)
            send(ReaderEvent.Close)
            settle()
            assertEquals(0.5, row("c2")?.progressFraction)

            fixture.history.record(sentinelSession())
            fixture.close()
            fixture.runPending()

            assertEquals(SENTINEL_FRACTION, row("c2")?.progressFraction)
            assertEquals(1, handoff.clears)
        }
    }

    @Test
    fun `a pop with nothing pending writes nothing`() =
        runSessionTest {
            start()
            fixture.history.record(sentinelSession())
            fixture.close()
            fixture.runPending()

            assertEquals(SENTINEL_FRACTION, row("c2")?.progressFraction)
        }

    @Test
    fun `a pop stops the presence the stop had not reached`() {
        val presence = RecordingPresence()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            fixture.close()
            fixture.runPending()

            assertEquals(1, presence.stops)
        }
    }

    @Test
    fun `a pop before any chapter opened does nothing`() {
        runSessionTest(configure = { detailsHandler = { Outcome.Failure(FAILURE) } }) {
            start()
            fixture.close()
            fixture.runPending()

            assertEquals(0, fixture.history.recordsFor(SERIES).size)
        }
    }
}
