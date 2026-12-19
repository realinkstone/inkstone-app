package moe.boundless.feature.reader.sheets

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.testChapter
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun comics(
    order: ChapterOrder = ChapterOrder.OldestFirst,
    duplicates: Boolean = false,
    subChapters: Boolean = false,
    skipRead: Boolean = false,
) = ReaderSettings(
    comics =
        ComicReaderSettings(
            readingMode = ComicReadingMode.PagedLtr,
            chapterOrder = order,
            skipDuplicatedChapters = duplicates,
            skipSubChapters = subChapters,
            chapterNavigation = ChapterNavigationSettings(skipReadChapters = skipRead),
        ),
)

/** The rows `OpenChapterSheet` builds from the reader's chapter list, the read marks and the settings. */
class ChapterSheetRowsTest {
    @Test
    fun `the sheet lists the chapters oldest first`() =
        runSheetsTest(settings = comics(ChapterOrder.OldestFirst)) {
            start()
            val sheet = openChapters()

            assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), rowIds)
            assertEquals(ChapterOrder.OldestFirst, sheet.order)
        }

    @Test
    fun `newest first reverses the rows and the current row follows`() =
        runSheetsTest(settings = comics(ChapterOrder.NewestFirst)) {
            start()
            val sheet = openChapters()

            assertEquals(listOf("c5", "c4", "c3", "c2", "c1"), rowIds)
            assertEquals(ChapterOrder.NewestFirst, sheet.order)
            assertEquals(3, sheet.currentRow)
        }

    @Test
    fun `a source that lists its newest chapter first still gives reading order`() =
        runSheetsTest(chapters = chaptersOf(5).reversed(), settings = comics()) {
            start()
            openChapters()

            assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), rowIds)
        }

    @Test
    fun `the open chapter is the current row and only it is marked current`() =
        runSheetsTest(settings = comics()) {
            start()
            val sheet = openChapters()

            assertEquals(1, sheet.currentRow)
            assertEquals(listOf("c2"), sheet.rows.filter { it.isCurrent }.map { it.chapterId })
        }

    @Test
    fun `read chapters are marked read and the rest are not`() =
        runSheetsTest(settings = comics()) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c4")))
            start()
            openChapters()

            assertEquals(listOf(true, false, false, true, false), chapters.rows.map { it.isRead })
        }

    @Test
    fun `a row carries its number text its scanlator and its time`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "One", number = 1.0, scanlator = "Group A", timeEpochMillis = 1_700_000_000_000),
                    testChapter(id = "c2", name = "Two and a half", number = 2.5),
                    testChapter(id = "c3", name = "Three", number = 3.0, scanlator = " "),
                ),
            settings = comics(),
        ) {
            start()
            openChapters()

            val rows = chapters.rows
            assertEquals(listOf("1", "2.5", "3"), rows.map { it.numberText })
            assertEquals("Group A", rows[0].scanlator)
            assertEquals(1_700_000_000_000, rows[0].timeEpochMillis)
            assertNull(rows[1].scanlator)
            assertNull(rows[1].timeEpochMillis)
            assertNull(rows[2].scanlator)
        }

    @Test
    fun `a chapter with a blank name is labelled by its place in the source list`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "One", number = 1.0),
                    testChapter(id = "c2", name = "", number = 2.0),
                    testChapter(id = "c3", name = "Three", number = 3.0),
                ),
            settings = comics(),
        ) {
            start()
            openChapters()

            assertEquals(listOf("One", "Chapter 2", "Three"), chapters.rows.map { it.label })
        }

    @Test
    fun `an early access chapter shows a clean label and its countdown text`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "Chapter 5 (Locked, unlocks in 5h 3m)", number = 5.0),
                    testChapter(id = "c2", name = "Chapter 6 (Locked, unlocks in a while)", number = 6.0),
                    testChapter(id = "c3", name = "Chapter 7 (Extra)", number = 7.0),
                ),
            settings = comics(),
            opened = ChapterRef(SERIES, "c3"),
        ) {
            start()
            openChapters()

            assertEquals(listOf("Chapter 5", "Chapter 6", "Chapter 7 (Extra)"), chapters.rows.map { it.label })
            assertEquals(listOf("5h 3m", "a while", null), chapters.rows.map { it.lockedCountdown })
        }

    @Test
    fun `skip duplicated keeps the last release of a number`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "a", name = "Chapter 2 A", number = 2.0),
                    testChapter(id = "b", name = "Chapter 2 B", number = 2.0),
                    testChapter(id = "c", name = "Chapter 3", number = 3.0),
                ),
            settings = comics(duplicates = true),
            opened = ChapterRef(SERIES, "c"),
        ) {
            start()
            openChapters()

            assertEquals(listOf("b", "c"), rowIds)
        }

    @Test
    fun `the open chapter that merging left out has no current row`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "a", name = "Chapter 2 A", number = 2.0),
                    testChapter(id = "b", name = "Chapter 2 B", number = 2.0),
                ),
            settings = comics(duplicates = true),
            opened = ChapterRef(SERIES, "a"),
        ) {
            start()
            val sheet = openChapters()

            assertEquals(listOf("b"), rowIds)
            assertEquals(-1, sheet.currentRow)
        }

    @Test
    fun `skip sub chapters lets a whole number win its group over a point five sibling`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "sub", name = "Chapter 12.5", number = 12.5),
                    testChapter(id = "whole", name = "Chapter 12", number = 12.0),
                    testChapter(id = "next", name = "Chapter 13", number = 13.0),
                ),
            settings = comics(subChapters = true),
            opened = ChapterRef(SERIES, "next"),
        ) {
            start()
            openChapters()

            assertEquals(listOf("whole", "next"), rowIds)
        }

    @Test
    fun `sub chapters take over from duplicates rather than stacking with them`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "w", name = "Chapter 5", number = 5.0),
                    testChapter(id = "s1", name = "Chapter 5.1", number = 5.1),
                    testChapter(id = "s2", name = "Chapter 5.2", number = 5.2),
                    testChapter(id = "six", name = "Chapter 6", number = 6.0),
                ),
            settings = comics(duplicates = true, subChapters = true),
            opened = ChapterRef(SERIES, "six"),
        ) {
            start()
            openChapters()

            assertEquals(listOf("w", "six"), rowIds)
        }

    @Test
    fun `the reader skip rules shape the list the sheet shows`() =
        runSheetsTest(settings = comics(skipRead = true)) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c3")))
            start()
            openChapters()

            // c1 and c3 are read and dropped from the reader's list; c2 is open and bypasses the skip.
            assertEquals(listOf("c2", "c4", "c5"), rowIds)
        }

    @Test
    fun `a chapter list that repeats an id lists the chapter once at its first place`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "One", number = 1.0),
                    testChapter(id = "dup", name = "Two", number = 2.0),
                    testChapter(id = "dup", name = "Two again", number = 3.0),
                    testChapter(id = "c4", name = "Four", number = 4.0),
                ),
            settings = comics(),
            opened = ChapterRef(SERIES, "c4"),
        ) {
            start()
            val sheet = openChapters()

            assertEquals(listOf("c1", "dup", "c4"), rowIds)
            assertEquals(listOf("One", "Two", "Four"), sheet.rows.map { it.label })
            assertEquals(2, sheet.currentRow)
        }

    @Test
    fun `the latest chapter is the last of the reader list whatever the order and the search`() =
        runSheetsTest(settings = comics(ChapterOrder.NewestFirst)) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("Chapter 1"))

            assertEquals("c5", chapters.latestChapterId)
        }

    @Test
    fun `a chapter name search ignores case`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "Chapter 1", number = 1.0),
                    testChapter(id = "c2", name = "Special Chapter", number = 2.0),
                    testChapter(id = "c3", name = "Chapter 3", number = 3.0),
                ),
            settings = comics(),
        ) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("sPECIAL"))

            assertEquals(listOf("c2"), rowIds)
            assertEquals("sPECIAL", chapters.query)
        }

    @Test
    fun `a search by number matches that number only`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "Prologue", number = 1.0),
                    testChapter(id = "c12", name = "Twelve", number = 12.0),
                    testChapter(id = "c125", name = "Twelve and a half", number = 12.5),
                    testChapter(id = "c13", name = "Thirteen", number = 13.0),
                ),
            settings = comics(),
            opened = ChapterRef(SERIES, "c13"),
        ) {
            start()
            openChapters()

            send(ReaderEvent.SheetQuery("12"))
            assertEquals(listOf("c12"), rowIds)

            send(ReaderEvent.SheetQuery("12.5"))
            assertEquals(listOf("c125"), rowIds)
        }

    @Test
    fun `a search finds a scanlator ignoring case`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "One", number = 1.0, scanlator = "Night Owls"),
                    testChapter(id = "c2", name = "Two", number = 2.0, scanlator = "Day Crew"),
                    testChapter(id = "c3", name = "Three", number = 3.0),
                ),
            settings = comics(),
        ) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("  owls "))

            assertEquals(listOf("c1"), rowIds)
        }

    @Test
    fun `a blank search lists everything again`() =
        runSheetsTest(settings = comics()) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("Chapter 4"))
            assertEquals(listOf("c4"), rowIds)

            send(ReaderEvent.SheetQuery("   "))

            assertEquals(5, chapters.rows.size)
        }

    @Test
    fun `a search that hides the open chapter leaves no current row`() =
        runSheetsTest(settings = comics()) {
            start()
            openChapters()

            send(ReaderEvent.SheetQuery("Chapter 4"))

            assertEquals(-1, chapters.currentRow)
            assertTrue(chapters.rows.none { it.isCurrent })
        }

    @Test
    fun `a search with nothing in it leaves an empty list`() =
        runSheetsTest(settings = comics()) {
            start()
            openChapters()

            send(ReaderEvent.SheetQuery("zzz"))

            assertEquals(emptyList(), chapters.rows)
            assertEquals(-1, chapters.currentRow)
        }

    @Test
    fun `a search and merging and the order combine`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "a1", name = "Arc A part 1", number = 1.0),
                    testChapter(id = "a2", name = "Arc A part 1 retake", number = 1.0),
                    testChapter(id = "b1", name = "Arc B part 2", number = 2.0),
                    testChapter(id = "a3", name = "Arc A part 3", number = 3.0),
                ),
            settings = comics(order = ChapterOrder.NewestFirst, duplicates = true),
            opened = ChapterRef(SERIES, "a3"),
        ) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("arc a"))

            // The retake wins number 1 among the matches, the arc B chapter does not match, and the newest comes first.
            assertEquals(listOf("a3", "a2"), rowIds)
            assertEquals(0, chapters.currentRow)
        }

    @Test
    fun `a second request while the sheet is open changes nothing`() =
        runSheetsTest(settings = comics()) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("Chapter 3"))
            val before = chapters

            send(ReaderEvent.OpenChapterSheet)

            assertEquals(before, chapters)
        }

    @Test
    fun `closing the sheet clears it and opening again starts from a clean search`() =
        runSheetsTest(settings = comics()) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("Chapter 3"))

            send(ReaderEvent.CloseSheet)
            assertNull(state.sheet)

            val again = openChapters()
            assertEquals("", again.query)
            assertEquals(5, again.rows.size)
        }

    @Test
    fun `nothing opens before the reader is open`() =
        runSheetsTest(settings = comics()) {
            fixture.client.chaptersHandler = { Outcome.Failure(FAILURE) }
            start()

            send(ReaderEvent.OpenChapterSheet)

            assertNull(state.sheet)
        }
}
