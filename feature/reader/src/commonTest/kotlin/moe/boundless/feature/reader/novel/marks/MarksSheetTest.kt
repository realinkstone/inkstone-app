package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.MarksArrangement
import moe.boundless.core.model.reader.novel.MarksChapter
import moe.boundless.data.library.ReadState
import moe.boundless.data.reader.NovelMarkChange
import moe.boundless.data.testing.testChapter
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `OpenMarks`: the sheet of the title's marks and chapters, kept true to the store while it is open. */
class MarksSheetTest {
    @Test
    fun `the sheet carries every mark of the title and none of another title`() =
        runMarksTest {
            val one = seed("paragraph number 1", chapter = "c1")
            val three = seed("paragraph number 3", chapter = "c3", kind = MarkKind.Bookmark)
            seed("paragraph number 4", series = SERIES.copy(mangaId = "another"))
            start()
            laidOut()

            send(ReaderEvent.OpenMarks)

            assertEquals(listOf(one, three), assertNotNull(marksSheet).marks)
        }

    @Test
    fun `a title with no marks opens an empty sheet`() =
        runMarksTest {
            start()

            send(ReaderEvent.OpenMarks)

            assertEquals(emptyList(), assertNotNull(marksSheet).marks)
        }

    @Test
    fun `the sheet carries the title's chapters in reading order`() =
        runMarksTest {
            start()

            send(ReaderEvent.OpenMarks)

            assertEquals(
                (1..5).map { MarksChapter("c$it", "Chapter $it") },
                assertNotNull(marksSheet).chapters,
            )
        }

    @Test
    fun `a source that lists its newest chapter first still gives reading order`() =
        runMarksTest(chapters = chaptersOf(5).reversed()) {
            start()

            send(ReaderEvent.OpenMarks)

            assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), assertNotNull(marksSheet).chapters.map { it.id })
        }

    @Test
    fun `a chapter is labelled as the dock labels it`() =
        runMarksTest(
            chapters =
                listOf(
                    testChapter(id = "c4", name = "Four", number = 4.0),
                    testChapter(id = "c3", name = "", number = 3.0),
                    testChapter(id = "c5", name = "Five", number = 5.0),
                    testChapter(id = "c2", name = "Two", number = 2.0),
                    testChapter(id = "c1", name = "One", number = 1.0),
                ),
            opened = ChapterRef(SERIES, "c3"),
        ) {
            start()

            send(ReaderEvent.OpenMarks)

            val listed = assertNotNull(marksSheet).chapters.first { it.id == "c3" }
            assertEquals(state.chapter?.label, listed.label)
            assertEquals("Chapter 2", listed.label)
            assertEquals(listOf("One", "Two", "Chapter 2", "Four", "Five"), assertNotNull(marksSheet).chapters.map { it.label })
        }

    @Test
    fun `a chapter id the source repeats is listed once`() =
        runMarksTest(chapters = chaptersOf(3) + testChapter(id = "c2", name = "Chapter 2 again", number = 2.5)) {
            seed("paragraph number 1", chapter = "c2")
            seed("paragraph number 1", chapter = "c2")
            start()

            send(ReaderEvent.OpenMarks)

            val sheet = assertNotNull(marksSheet)
            assertEquals(listOf("c1", "c2", "c3"), sheet.chapters.map { it.id })
            assertEquals("Chapter 2", sheet.chapters[1].label)
            assertEquals(
                2,
                sheet.marks
                    .map { it.id }
                    .toSet()
                    .size,
            )
        }

    @Test
    fun `a chapter the reader's list leaves out cannot be named or opened from the sheet`() =
        runMarksTest(navigation = ChapterNavigationSettings(skipReadChapters = true)) {
            fixture.readMarks.set(SERIES, ReadState(readChapterIds = setOf("c4")))
            val skipped = seed("paragraph number 1", chapter = "c4")
            start()

            send(ReaderEvent.OpenMarks)

            val sheet = assertNotNull(marksSheet)
            assertEquals(listOf(skipped), sheet.marks)
            assertNull(MarksArrangement.chapterLabel("c4", sheet.chapters))
            assertEquals(listOf("c1", "c2", "c3", "c5"), sheet.chapters.map { it.id })
        }

    @Test
    fun `the sheet follows marks added edited and removed elsewhere`() =
        runMarksTest {
            start()
            send(ReaderEvent.OpenMarks)
            assertEquals(emptyList(), assertNotNull(marksSheet).marks)

            val added = seed("paragraph number 1", chapter = "c1")
            settle()
            assertEquals(listOf(added), assertNotNull(marksSheet).marks)

            store.edit(added.id, NovelMarkChange(color = MarkColor.Green))
            settle()
            assertEquals(MarkColor.Green, assertNotNull(marksSheet).marks.single().color)

            store.remove(added.id)
            settle()
            assertEquals(emptyList(), assertNotNull(marksSheet).marks)
        }

    @Test
    fun `the sheet follows what the reader does in the text`() =
        runMarksTest {
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)
            send(ReaderEvent.ToggleBookmark)

            assertEquals(listOf(MarkKind.Bookmark), assertNotNull(marksSheet).marks.map { it.kind })
        }

    @Test
    fun `the sheet keeps its chapters while its marks change`() =
        runMarksTest {
            start()
            send(ReaderEvent.OpenMarks)
            val chapters = assertNotNull(marksSheet).chapters

            seed("paragraph number 1", chapter = "c1")
            settle()

            assertEquals(chapters, assertNotNull(marksSheet).chapters)
        }

    @Test
    fun `a closed sheet is not followed and does not open again`() =
        runMarksTest {
            start()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.CloseSheet)
            seed("paragraph number 1", chapter = "c1")
            settle()

            assertNull(state.sheet)
        }

    @Test
    fun `a sheet closed before the store answered does not open`() =
        runMarksTest {
            seed("paragraph number 1", chapter = "c1")
            start()

            fixture.send(ReaderEvent.OpenMarks)
            fixture.send(ReaderEvent.CloseSheet)
            settle()

            assertNull(state.sheet)
        }

    @Test
    fun `a sheet that was replaced is not brought back`() =
        runMarksTest {
            start()
            send(ReaderEvent.OpenMarks)
            host.update { it.copy(sheet = ReaderSheet.QuickSettings) }

            seed("paragraph number 1", chapter = "c1")
            settle()

            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }

    @Test
    fun `the sheet does not open over another sheet`() =
        runMarksTest {
            start()
            host.update { it.copy(sheet = ReaderSheet.QuickSettings) }

            send(ReaderEvent.OpenMarks)
            seed("paragraph number 1", chapter = "c1")
            settle()

            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }

    @Test
    fun `the sheet takes the place of the find bar`() =
        runMarksTest {
            start()
            laidOut()
            send(ReaderEvent.OpenFind)
            assertTrue(state.sheet is ReaderSheet.Find)

            send(ReaderEvent.OpenMarks)

            assertNotNull(marksSheet)
        }

    @Test
    fun `asking for the sheet twice keeps the one`() =
        runMarksTest {
            seed("paragraph number 1", chapter = "c1")
            start()
            send(ReaderEvent.OpenMarks)
            val first = state.sheet

            send(ReaderEvent.OpenMarks)

            assertEquals(first, state.sheet)
        }

    @Test
    fun `incognito does not stop the sheet`() =
        runMarksTest {
            fixture.incognito.set(true)
            seed("paragraph number 1", chapter = "c1")
            start()

            send(ReaderEvent.OpenMarks)

            assertEquals(1, assertNotNull(marksSheet).marks.size)
        }
}
