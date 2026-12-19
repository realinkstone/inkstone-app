package moe.boundless.feature.reader.session

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.session.chapters.RecordingAccount
import moe.boundless.feature.reader.session.chapters.RecordingAutoDelete
import moe.boundless.feature.reader.session.chapters.RecordingHandoff
import moe.boundless.feature.reader.session.chapters.RecordingPresence
import moe.boundless.feature.reader.session.chapters.RecordingTrackers
import moe.boundless.feature.reader.session.chapters.SwitchGate
import moe.boundless.feature.reader.session.chapters.runSessionTest
import moe.boundless.feature.reader.session.presence.PresenceReporter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Discord Rich Presence, Handoff and the reading gate: what they are told, when, and what a failing one cannot break. */
class SessionControllerPresenceTest {
    @Test
    fun `opening tells presence and handoff about the chapter once`() {
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            val shown = presence.shown.single()
            assertEquals("c2", shown.chapterId)
            assertEquals("Title m1", shown.title)
            assertEquals("Chapter 2", shown.chapterLabel)
            assertEquals("c2", handoff.published.single().chapterId)
        }
    }

    @Test
    fun `a chapter change tells them about the new chapter`() {
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff)
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(listOf("c2", "c3"), presence.shown.map { it.chapterId })
            assertEquals("c3", handoff.published.last().chapterId)
        }
    }

    @Test
    fun `stopping the screen takes the chapter off Discord and starting it shows it again`() {
        val presence = RecordingPresence()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(1, presence.stops)

            send(ReaderEvent.ScreenStarted)
            settle()
            assertEquals(2, presence.shown.size)

            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(2, presence.stops, "a stop with nothing showing tells nothing")
        }
    }

    @Test
    fun `closing stops presence and clears handoff`() {
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff)
            start()
            send(ReaderEvent.Close)
            settle()

            assertEquals(1, presence.stops)
            assertEquals(1, handoff.clears)
        }
    }

    @Test
    fun `handoff follows the position as it is written`() {
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.seams = ReaderSeams(handoff = handoff)
            start()
            moveTo(0.4)
            advance(4_000)

            assertEquals(0.4, handoff.published.last().progressFraction)
        }
    }

    @Test
    fun `incognito tells neither Discord nor handoff anything`() {
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.incognito.set(true)
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff)
            start()
            send(ReaderEvent.ScreenStarted)
            moveTo(0.4)
            advance(4_000)
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.Close)
            settle()

            assertTrue(presence.shown.isEmpty())
            assertTrue(handoff.published.isEmpty())
            assertEquals(0, presence.stops)
            assertEquals(0, handoff.clears)
        }
    }

    @Test
    fun `a source that is always incognito tells neither anything`() {
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        runSessionTest(source = testInstalled(SRC).copy(alwaysIncognito = true)) {
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()

            assertTrue(presence.shown.isEmpty())
            assertTrue(handoff.published.isEmpty())
        }
    }

    @Test
    fun `turning incognito on mid chapter takes the chapter off Discord and turning it off shows it again`() {
        val presence = RecordingPresence()
        val handoff = RecordingHandoff()
        runSessionTest {
            fixture.seams = ReaderSeams(presence = presence, handoff = handoff)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            fixture.incognito.set(true)
            settle()
            assertEquals(1, presence.stops)
            assertEquals(1, handoff.clears)

            fixture.incognito.set(false)
            settle()
            assertEquals(2, presence.shown.size)
            assertEquals("c2", presence.shown.last().chapterId)
            assertEquals(2, handoff.published.size)
        }
    }

    @Test
    fun `a gate that closes ends the reader with a message after writing what is pending`() {
        val gate = SwitchGate()
        val presence = RecordingPresence()
        runSessionTest {
            fixture.seams = ReaderSeams(gate = gate, presence = presence)
            start()
            moveTo(0.3)
            gate.close()
            settle()

            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
            assertEquals(PresenceReporter.GATE_MESSAGE, state.message?.text)
            assertEquals(0.3, row("c2")?.progressFraction)
            assertEquals(1, presence.stops)
        }
    }

    @Test
    fun `a gate that closed before the chapter opened opens nothing and writes no row`() {
        val gate = SwitchGate(initiallyOpen = false)
        runSessionTest {
            fixture.seams = ReaderSeams(gate = gate)
            start()

            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
            assertNull(row("c2"))
        }
    }

    @Test
    fun `a gate that stays open changes nothing`() {
        val gate = SwitchGate()
        runSessionTest {
            fixture.seams = ReaderSeams(gate = gate)
            start()
            advance(60_000)

            assertNull(state.navRequest)
            assertNull(state.message)
        }
    }

    @Test
    fun `a gate that closes after the reader left does not ask again`() {
        val gate = SwitchGate()
        runSessionTest {
            fixture.seams = ReaderSeams(gate = gate)
            start()
            send(ReaderEvent.Close)
            settle()
            val request = state.navRequest
            send(ReaderEvent.NavHandled(request!!.id))
            settle()

            gate.close()
            settle()

            assertNull(state.navRequest)
            assertNull(state.message)
        }
    }

    @Test
    fun `a failing seam does not stop reading`() {
        val account = RecordingAccount(failing = true)
        val trackers = RecordingTrackers(failing = true)
        val autoDelete = RecordingAutoDelete(failing = true)
        val presence = RecordingPresence(failing = true)
        val handoff = RecordingHandoff(failing = true)
        runSessionTest(settings = ReaderSettings(comics = ComicReaderSettings(autoDeleteReadChapters = true))) {
            fixture.seams =
                ReaderSeams(presence = presence, handoff = handoff, account = account, trackers = trackers, autoDelete = autoDelete)
            start()
            send(ReaderEvent.ScreenStarted)
            settle()
            moveTo(0.5)
            advance(4_000)
            assertEquals(0.5, row("c2")?.progressFraction)

            send(ReaderEvent.NextChapter)
            settle()
            assertEquals("c3", chapterId)
            assertIs<ReaderBody.Comic>(state.body)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
            assertEquals(1.0, row("c2")?.progressFraction)
            assertEquals(1, trackers.finished.size)
            assertEquals(1, autoDelete.finished.size)

            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.Close)
            settle()
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }
    }
}
