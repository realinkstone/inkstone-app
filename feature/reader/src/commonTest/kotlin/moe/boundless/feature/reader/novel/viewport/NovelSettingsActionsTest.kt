package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The novel buttons of the top bar: the type size, the layout and the page turn direction. */
class NovelSettingsActionsTest {
    @Test
    fun `the font steps by ten percent and is written`() =
        runNovelTest {
            start()

            send(ReaderEvent.StepFontSize(increase = true))
            assertEquals(110.0, stored.fontSize)
            assertEquals(110.0, state.novelSettings.fontSize)

            send(ReaderEvent.StepFontSize(increase = false))
            send(ReaderEvent.StepFontSize(increase = false))
            assertEquals(90.0, stored.fontSize)
        }

    @Test
    fun `the font step stays inside eighty to a hundred and sixty`() =
        runNovelTest {
            start()

            repeat(10) { send(ReaderEvent.StepFontSize(increase = true)) }
            assertEquals(160.0, stored.fontSize)

            repeat(20) { send(ReaderEvent.StepFontSize(increase = false)) }
            assertEquals(80.0, stored.fontSize)
        }

    @Test
    fun `a step at the limit writes nothing`() =
        runNovelTest(novel = NovelReaderSettings(fontSize = 160.0)) {
            start()
            val writes = fixture.preferences.writes

            send(ReaderEvent.StepFontSize(increase = true))

            assertEquals(writes, fixture.preferences.writes)
        }

    @Test
    fun `the layout toggle switches between Scroll and Paged`() =
        runNovelTest {
            start()

            send(ReaderEvent.ToggleNovelLayout)
            assertEquals(NovelReadingMode.PagedLtr, stored.readingMode)
            assertTrue(state.novelSettings.readingMode.isPaged)

            send(ReaderEvent.ToggleNovelLayout)
            assertEquals(NovelReadingMode.Scroll, stored.readingMode)
        }

    @Test
    fun `the layout toggle remembers the last paged direction`() =
        runNovelTest(novel = PagedNovel) {
            start()
            send(ReaderEvent.ToggleReadingDirection)
            assertEquals(NovelReadingMode.PagedRtl, stored.readingMode)
            assertTrue(stored.lastPagedRtl)

            send(ReaderEvent.ToggleNovelLayout)
            assertEquals(NovelReadingMode.Scroll, stored.readingMode)

            send(ReaderEvent.ToggleNovelLayout)
            assertEquals(NovelReadingMode.PagedRtl, stored.readingMode)
        }

    @Test
    fun `the direction toggle flips a paged novel both ways`() =
        runNovelTest(novel = PagedNovel) {
            start()

            send(ReaderEvent.ToggleReadingDirection)
            assertEquals(NovelReadingMode.PagedRtl, stored.readingMode)

            send(ReaderEvent.ToggleReadingDirection)
            assertEquals(NovelReadingMode.PagedLtr, stored.readingMode)
            assertFalse(stored.lastPagedRtl)
        }

    @Test
    fun `the direction toggle does nothing in Scroll`() =
        runNovelTest {
            start()
            val writes = fixture.preferences.writes

            send(ReaderEvent.ToggleReadingDirection)

            assertEquals(NovelReadingMode.Scroll, stored.readingMode)
            assertEquals(writes, fixture.preferences.writes)
        }

    @Test
    fun `a write the disk refuses is told to the reader`() =
        runNovelTest {
            start()
            fixture.preferences.failWith = IllegalStateException("disk full")

            send(ReaderEvent.StepFontSize(increase = true))

            assertEquals(ReadingSettingsViewModel.WRITE_FAILED, state.message?.text)
            assertTrue(state.message?.isError == true)
            assertEquals(100.0, state.novelSettings.fontSize)
        }
}
