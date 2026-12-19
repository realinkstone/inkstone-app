package moe.boundless.feature.reader.session

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.platform.AccountProgressSink
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.platform.TrackerSink
import moe.boundless.feature.reader.session.chapters.RecordingHandoff
import moe.boundless.feature.reader.session.chapters.RecordingPresence
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A step that waits on a seam when the reader closes: the chapter it was heading for is never opened. */
class SessionControllerClosingTest {
    @Test
    fun `closing while a tracker answers opens nothing for the next chapter`() {
        val gate = CompletableDeferred<Unit>()
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff, trackers = HeldTrackers(gate))
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.Close)
            settle()
            val shown = presence.shown.size
            val published = handoff.published.size

            gate.complete(Unit)
            settle()
            advance(10_000)

            assertNull(row("c3"), "no row for a chapter reached after the reader closed")
            assertEquals(shown, presence.shown.size, "Discord is not told about it")
            assertEquals(published, handoff.published.size, "Handoff is not offered it")
            assertEquals(1, handoff.clears)
            assertEquals("c2", chapterId)
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }
    }

    @Test
    fun `closing while the account hears the position left opens nothing for the chapter before`() {
        val gate = CompletableDeferred<Unit>()
        val account = HeldAccount(gate)
        runSessionTest {
            fixture.seams = ReaderSeams(account = account)
            start()
            moveTo(0.4)
            advance(4_000)
            account.holding = true
            send(ReaderEvent.PreviousChapter)
            settle()
            send(ReaderEvent.Close)
            settle()

            gate.complete(Unit)
            settle()
            advance(10_000)

            assertNull(row("c1"), "no row for a chapter reached after the reader closed")
            assertEquals("c2", chapterId)
        }
    }
}

/** A tracker sink that does not answer until the gate opens. */
private class HeldTrackers(
    private val gate: CompletableDeferred<Unit>,
) : TrackerSink {
    override suspend fun finished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int,
    ) {
        gate.await()
    }
}

/** An account sink whose pushes wait for the gate once [holding] is set. */
private class HeldAccount(
    private val gate: CompletableDeferred<Unit>,
) : AccountProgressSink {
    var holding: Boolean = false

    override suspend fun progress(
        chapter: ChapterRef,
        fraction: Double,
    ) {
        if (holding) gate.await()
    }

    override suspend fun finished(chapter: ChapterRef) = Unit
}
