package moe.boundless.feature.reader.novel.viewport

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.novel.NovelController
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the novel controller does when the reader opens again and when it is gone. */
class NovelLifecycleTest {
    @Test
    fun `a settings change after the screen is gone lands nowhere`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.4)
            val before = state

            fixture.close()
            fixture.preferences.update { it.copy(novels = it.novels.copy(fontSize = 140.0)) }
            fixture.runPending()

            assertEquals(before.body, state.body)
        }

    @Test
    fun `the first chapter of the reader starts with nothing remembered`() =
        runNovelTest {
            start()

            assertNull(state.sheet)
            assertEquals(false, state.autoScroll.playing)
            assertNull(command)
        }

    @Test
    fun `an event for a comic is left alone`() =
        runNovelTest {
            start()
            host.update { it.copy(kind = ReaderKind.Comic) }

            val answered = NovelController(host).handle(ReaderEvent.StepFontSize(increase = true))

            assertEquals(false, answered)
            assertEquals(100.0, stored.fontSize)
        }
}
