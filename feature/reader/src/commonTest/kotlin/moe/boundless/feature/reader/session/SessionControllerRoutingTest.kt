package moe.boundless.feature.reader.session

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.runReaderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Which events the session answers and which it leaves to the controllers behind it (design 17.9). */
class SessionControllerRoutingTest {
    private class Behind : ReaderController {
        val seen = mutableListOf<ReaderEvent>()

        override suspend fun handle(event: ReaderEvent): Boolean {
            seen += event
            return false
        }
    }

    @Test
    fun `the session answers next previous retry and unlocked and offers nothing else on`() {
        lateinit var behind: Behind
        runReaderTest(
            controllers = { host ->
                behind = Behind()
                listOf(SessionController(host), behind)
            },
        ) {
            settle()
            send(ReaderEvent.NextChapter)
            send(ReaderEvent.PreviousChapter)
            send(ReaderEvent.Retry)
            send(ReaderEvent.Unlocked)
            settle()

            assertTrue(behind.seen.isEmpty(), "nothing the session answers reaches the next controller: ${behind.seen}")
        }
    }

    @Test
    fun `everything else goes on to the controllers behind it`() {
        lateinit var behind: Behind
        runReaderTest(
            controllers = { host ->
                behind = Behind()
                listOf(SessionController(host), behind)
            },
        ) {
            settle()
            val others =
                listOf(
                    ReaderEvent.Tap(0.5, 0.5),
                    ReaderEvent.ScrubTo(0.5),
                    ReaderEvent.OpenChapterOf("c3"),
                    ReaderEvent.ReloadChapter,
                    ReaderEvent.ComicViewport("c2", page = 0, cell = 0, cellCount = 0),
                    ReaderEvent.PageDecoded("c2", 0, 0.7),
                    ReaderEvent.NovelViewport(0, 0, 0.0, -1, 0),
                )
            others.forEach { send(it) }
            settle()

            assertEquals(others, behind.seen)
        }
    }

    @Test
    fun `the screen going and coming reaches the controllers behind whatever the session did`() {
        lateinit var behind: Behind
        runReaderTest(
            controllers = { host ->
                behind = Behind()
                listOf(SessionController(host), behind)
            },
        ) {
            settle()
            send(ReaderEvent.ScreenStarted)
            send(ReaderEvent.ScreenStopped)
            settle()

            assertEquals(listOf(ReaderEvent.ScreenStarted, ReaderEvent.ScreenStopped), behind.seen)
        }
    }

    @Test
    fun `building the session installs it as the steps and the progress sink`() {
        runReaderTest(
            controllers = { host ->
                assertSame(NoChapterSteps, host.steps)
                assertSame(NoProgress, host.progress)
                val session = SessionController(host)
                assertNotSame(NoChapterSteps, host.steps)
                assertNotSame(NoProgress, host.progress)
                listOf(session)
            },
        ) {
            settle()
        }
    }
}
