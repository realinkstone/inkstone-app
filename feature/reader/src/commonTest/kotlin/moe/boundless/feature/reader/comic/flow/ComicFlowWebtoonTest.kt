package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SRC
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Auto Detect Webtoon over the aspects the renderer reports (`webtoon_detector_test` and `_maybeAutoDetectWebtoon`). */
class ComicFlowWebtoonTest {
    private val key = ReaderSettings.titleKey(SRC, MANGA)
    private val detecting = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, autoDetectWebtoon = true)

    @Test
    fun `four tall pages turn a paged title into a long strip and write its own mode once`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()

            for (page in 1..4) decoded(page, aspect = 0.3)

            assertEquals(ComicReadingMode.LongStrip, fixture.preferences.current.titleReadingModeOverrides[key])
            assertEquals(1, fixture.preferences.writes)
            assertEquals(ComicReadingMode.LongStrip, state.comicSettings.readingMode, "the open reader changes with the setting")
        }

    @Test
    fun `it judges once however many pages decode afterwards`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()
            for (page in 1..4) decoded(page, aspect = 0.3)

            for (page in 1..7) decoded(page, aspect = 0.3)

            assertEquals(1, fixture.preferences.writes)
        }

    @Test
    fun `it waits until all four samples have decoded`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()

            for (page in 1..3) decoded(page, aspect = 0.3)
            assertNull(fixture.preferences.current.titleReadingModeOverrides[key])

            decoded(4, aspect = 0.3)
            assertEquals(ComicReadingMode.LongStrip, fixture.preferences.current.titleReadingModeOverrides[key])
        }

    @Test
    fun `the first page is not a sample however tall it is`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()

            decoded(0, aspect = 0.1)
            for (page in 1..4) decoded(page, aspect = 0.7)

            assertNull(fixture.preferences.current.titleReadingModeOverrides[key])
            assertEquals(0, fixture.preferences.writes)
        }

    @Test
    fun `ordinary pages leave the layout alone`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()

            for (page in 1..4) decoded(page, aspect = 0.7)

            assertEquals(0, fixture.preferences.writes)
            assertEquals(ComicReadingMode.PagedLtr, state.comicSettings.readingMode)
        }

    @Test
    fun `the median decides and one wide page among tall ones does not stop it`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()

            decoded(1, aspect = 0.3)
            decoded(2, aspect = 1.6)
            decoded(3, aspect = 0.35)
            decoded(4, aspect = 0.4)

            assertEquals(ComicReadingMode.LongStrip, fixture.preferences.current.titleReadingModeOverrides[key])
        }

    @Test
    fun `a median of exactly point four five is a strip and a little more is not`() {
        runFlowTest(comic = detecting, pages = 8) {
            start()
            for (page in 1..4) decoded(page, aspect = 0.45)
            assertEquals(1, fixture.preferences.writes)
        }
        runFlowTest(comic = detecting, pages = 8) {
            start()
            for (page in 1..4) decoded(page, aspect = 0.46)
            assertEquals(0, fixture.preferences.writes)
        }
    }

    @Test
    fun `a chapter with fewer than two pages after the first says nothing`() {
        runFlowTest(comic = detecting, pages = 2) {
            start()
            for (page in 0..1) decoded(page, aspect = 0.2)
            assertEquals(0, fixture.preferences.writes)
        }
        runFlowTest(comic = detecting, pages = 3) {
            start()
            for (page in 0..2) decoded(page, aspect = 0.2)
            assertEquals(1, fixture.preferences.writes, "pages two and three are two samples, which is enough to say")
        }
    }

    @Test
    fun `a size that is not a number is no sample`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()

            decoded(1, aspect = 0.3)
            decoded(2, aspect = 0.0)
            decoded(3, aspect = 0.3)
            decoded(4, aspect = 0.3)

            assertEquals(0, fixture.preferences.writes)
        }

    @Test
    fun `it does nothing with the setting off or on a title that already reads as a strip`() {
        runFlowTest(comic = detecting.copy(autoDetectWebtoon = false), pages = 8) {
            start()
            for (page in 1..4) decoded(page, aspect = 0.3)
            assertEquals(0, fixture.preferences.writes)
        }
        runFlowTest(comic = detecting.copy(readingMode = ComicReadingMode.LongStrip), pages = 8) {
            start()
            for (page in 1..4) decoded(page, aspect = 0.7)
            assertEquals(0, fixture.preferences.writes, "it never turns a strip into pages")
        }
    }

    @Test
    fun `a title the reader gave a mode of its own is left alone`() =
        runFlowTest(
            settings =
                ReaderSettings(
                    comics = detecting,
                    titleReadingModeOverrides = mapOf(key to ComicReadingMode.PagedRtl),
                ),
            pages = 8,
        ) {
            start()

            for (page in 1..4) decoded(page, aspect = 0.3)

            assertEquals(0, fixture.preferences.writes)
            assertEquals(ComicReadingMode.PagedRtl, fixture.preferences.current.titleReadingModeOverrides[key])
        }

    @Test
    fun `a source mode does not stop the detection and the title mode is written beside it`() =
        runFlowTest(
            settings =
                ReaderSettings(
                    comics = detecting.copy(readingMode = ComicReadingMode.LongStrip),
                    readingModeOverrides = mapOf(SRC to ComicReadingMode.PagedRtl),
                ),
            pages = 8,
        ) {
            start()

            for (page in 1..4) decoded(page, aspect = 0.3)

            assertEquals(ComicReadingMode.LongStrip, fixture.preferences.current.titleReadingModeOverrides[key])
            assertEquals(ComicReadingMode.PagedRtl, fixture.preferences.current.readingModeOverrides[SRC])
        }

    @Test
    fun `a failing write is not an error the reader sees`() =
        runFlowTest(comic = detecting, pages = 8) {
            fixture.preferences.failWith = IllegalStateException("disk")
            start()

            for (page in 1..4) decoded(page, aspect = 0.3)

            assertNull(state.message)
            assertEquals(ComicReadingMode.PagedLtr, state.comicSettings.readingMode)
        }

    @Test
    fun `the next chapter of the title is judged again when the first said no`() =
        runFlowTest(comic = detecting, pages = 8) {
            start()
            for (page in 1..4) decoded(page, aspect = 0.7)
            assertEquals(0, fixture.preferences.writes)

            fixture.send(ReaderEvent.NextChapter)
            settle()
            for (page in 1..4) decoded(page, aspect = 0.3)

            assertEquals(1, fixture.preferences.writes)
        }
}
