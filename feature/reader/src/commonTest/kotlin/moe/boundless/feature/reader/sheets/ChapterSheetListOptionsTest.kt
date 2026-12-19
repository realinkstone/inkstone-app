package moe.boundless.feature.reader.sheets

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.library.ReadState
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val OLDEST_FIRST =
    ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, chapterOrder = ChapterOrder.OldestFirst))

/** Hide Read and the thumbnail options: the series list's own switch and the choices it shares with the sheet. */
class ChapterSheetListOptionsTest {
    // Ten chapters with the sixth open, as the Flutter list options test sets them up.
    private val ten = chaptersOf(10)
    private val sixth = ChapterRef(SERIES, "c6")

    @Test
    fun `hide read removes the read rows before the open chapter only`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2", "c3", "c4", "c5", "c6", "c9")))
            start()
            assertEquals(10, openChapters().rows.size)

            send(ReaderEvent.SheetHideRead(true))

            assertEquals(listOf("c6", "c7", "c8", "c9", "c10"), rowIds)
            assertTrue(chapters.hideRead)
            assertEquals(0, chapters.currentRow)
            assertTrue(chapterList.settings.first().hideRead)
        }

    @Test
    fun `a row opened after hiding is the chapter of that row`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2", "c3", "c4", "c5")))
            start()
            openChapters()
            send(ReaderEvent.SheetHideRead(true))
            assertEquals("c6", rowIds.first())

            send(ReaderEvent.OpenChapterOf("c8"))

            assertEquals("c8", chapterId)
        }

    @Test
    fun `turning hide read off brings the rows back`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2", "c3")))
            start()
            openChapters()
            send(ReaderEvent.SheetHideRead(true))
            assertEquals(7, chapters.rows.size)

            send(ReaderEvent.SheetHideRead(false))

            assertEquals(10, chapters.rows.size)
            assertFalse(chapters.hideRead)
            assertFalse(chapterList.settings.first().hideRead)
        }

    @Test
    fun `a stored hide read applies when the sheet opens`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2", "c3")))
            chapterList.setHideRead(true)
            start()

            val sheet = openChapters()

            assertTrue(sheet.hideRead)
            assertEquals(listOf("c4", "c5", "c6", "c7", "c8", "c9", "c10"), rowIds)
        }

    @Test
    fun `a change made by the series page reaches the open sheet`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2", "c3")))
            start()
            openChapters()
            assertEquals(10, chapters.rows.size)

            onLane { chapterList.setHideRead(true) }

            assertTrue(chapters.hideRead)
            assertEquals(7, chapters.rows.size)
        }

    @Test
    fun `the open chapter stays listed whatever hide read says`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            readMarks.set(SERIES, ReadState(readChapterIds = ten.map { it.id }.toSet()))
            start()
            openChapters()

            send(ReaderEvent.SheetHideRead(true))

            // Every chapter is read: those before the open one go, it and those after it stay.
            assertEquals(listOf("c6", "c7", "c8", "c9", "c10"), rowIds)
            assertEquals(0, chapters.currentRow)
        }

    @Test
    fun `reading a chapter while the sheet is open updates its row`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            start()
            openChapters()
            assertFalse(chapters.rows.first { it.chapterId == "c8" }.isRead)

            markRead("c8")

            assertTrue(chapters.rows.first { it.chapterId == "c8" }.isRead)
        }

    @Test
    fun `hide read and a search narrow the list together`() =
        runSheetsTest(chapters = ten, settings = OLDEST_FIRST, opened = sixth) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2", "c3", "c4", "c5", "c9")))
            start()
            openChapters()

            send(ReaderEvent.SheetHideRead(true))
            send(ReaderEvent.SheetQuery("chapter 1"))

            // "Chapter 1" and "Chapter 10": c1 is read and before the open chapter, so only c10 is left.
            assertEquals(listOf("c10"), rowIds)
            assertEquals(-1, chapters.currentRow)
        }

    @Test
    fun `the thumbnail options are stored and shown`() =
        runSheetsTest(settings = OLDEST_FIRST) {
            start()
            val first = openChapters()
            assertEquals(PageThumbSize.Medium, first.thumbSize)
            assertEquals(PageThumbAspect.Portrait, first.thumbAspect)

            send(ReaderEvent.SheetThumbSize(PageThumbSize.Large))
            send(ReaderEvent.SheetThumbAspect(PageThumbAspect.Square))

            assertEquals(PageThumbSize.Large, chapters.thumbSize)
            assertEquals(PageThumbAspect.Square, chapters.thumbAspect)
            val stored = chapterList.settings.first()
            assertEquals(PageThumbSize.Large, stored.pageThumbSize)
            assertEquals(PageThumbAspect.Square, stored.pageThumbAspect)
        }

    @Test
    fun `stored thumbnail options are what the sheet opens with`() =
        runSheetsTest(settings = OLDEST_FIRST) {
            chapterList.setPageThumbSize(PageThumbSize.Small)
            chapterList.setPageThumbAspect(PageThumbAspect.Tall)
            start()

            val sheet = openChapters()

            assertEquals(PageThumbSize.Small, sheet.thumbSize)
            assertEquals(PageThumbAspect.Tall, sheet.thumbAspect)
        }

    @Test
    fun `the choices of the sheet do not touch the series page choices beyond their own`() =
        runSheetsTest(settings = OLDEST_FIRST) {
            start()
            openChapters()

            send(ReaderEvent.SheetHideRead(true))
            send(ReaderEvent.SheetThumbSize(PageThumbSize.Small))

            assertEquals(
                ChapterListSettings(hideRead = true, pageThumbSize = PageThumbSize.Small),
                chapterList.settings.first(),
            )
        }

    @Test
    fun `list events with no sheet open change nothing`() =
        runSheetsTest(settings = OLDEST_FIRST) {
            start()

            send(ReaderEvent.SheetHideRead(true))
            send(ReaderEvent.SheetThumbSize(PageThumbSize.Large))
            send(ReaderEvent.SheetQuery("x"))

            assertEquals(ChapterListSettings(), chapterList.settings.first())
            assertEquals(null, state.sheet)
        }
}
