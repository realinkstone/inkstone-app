package moe.boundless.feature.reader

import moe.boundless.feature.reader.session.ReaderController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * A pop that comes right after ScreenStopped cancels the screen's scope before the stop was handled, so the last write would be
 * lost. The holder tells every part when it is cleared, on the lane and not cancellable, and a part writes what is pending then.
 */
class ReaderDestroyTest {
    private class Throwing : ReaderController {
        var told = 0

        override suspend fun handle(event: ReaderEvent): Boolean = false

        override suspend fun onDestroyed() {
            told += 1
            error("the write failed")
        }
    }

    @Test
    fun `a stop that the pop cancelled is still followed by the destroy hook`() {
        lateinit var recorder: RecordingController
        runReaderTest(controllers = { host -> listOf(RecordingController(host).also { recorder = it }) }) {
            settle()
            send(ReaderEvent.ScreenStopped)
            close()
            runPending()

            assertFalse(ReaderEvent.ScreenStopped in recorder.seen, "the screen's scope was cancelled before the event ran")
            assertEquals(1, recorder.destroyed)
        }
    }

    @Test
    fun `a holder cleared with nothing pending still tells every part once`() {
        lateinit var first: RecordingController
        lateinit var second: RecordingController
        runReaderTest(
            controllers = { host ->
                first = RecordingController(host)
                second = RecordingController(host)
                listOf(first, second)
            },
        ) {
            settle()
            close()
            runPending()

            assertEquals(1, first.destroyed)
            assertEquals(1, second.destroyed)
        }
    }

    @Test
    fun `a part that fails while writing does not stop the parts after it`() {
        lateinit var throwing: Throwing
        lateinit var recorder: RecordingController
        runReaderTest(
            controllers = { host ->
                throwing = Throwing()
                recorder = RecordingController(host)
                listOf(throwing, recorder)
            },
        ) {
            settle()
            close()
            runPending()

            assertEquals(1, throwing.told)
            assertEquals(1, recorder.destroyed)
        }
    }
}
