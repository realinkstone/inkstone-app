package moe.boundless.core.model.migration

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.HistoryRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MigrationCarryTest {
    private fun chapter(
        id: String,
        number: Double,
        name: String = "Ch $number",
    ) = SourceChapter(id, name, number, null, null, null)

    private fun row(
        chapterId: String,
        number: Double?,
        progress: Double = 0.4,
    ) = HistoryRecord(
        series = SeriesRef("old", "m"),
        chapterId = chapterId,
        sourceLabel = "Old",
        title = "T",
        chapterLabel = "L",
        chapterIndex = 0,
        chapterNumber = number,
        progressFraction = progress,
        timeReadMs = 900,
        isNovel = false,
        timestampEpochMillis = 5,
        updatedAtEpochMillis = 5,
        coverUrl = null,
    )

    @Test
    fun `read keys come from chapters history and imports`() {
        val keys =
            MigrationCarry.readNumberKeys(
                oldChapters = listOf(chapter("a", 1.0), chapter("b", 2.0), chapter("z", 0.0)),
                history = listOf(row("h", 7.5), row("unread", 9.0)),
                isRead = { it in setOf("a", "z", "h") },
                importedKeys = setOf(3_000),
            )

        assertEquals(setOf(1_000, 7_500, 3_000), keys)
    }

    @Test
    fun `the new chapters that carry a number are all marked`() {
        val fresh = listOf(chapter("n1", 1.0), chapter("n1b", 1.0), chapter("n2", 2.0))
        assertEquals(listOf("n1", "n1b"), MigrationCarry.chaptersForNumberKeys(setOf(1_000), fresh).map { it.id })
        assertEquals(emptyList(), MigrationCarry.chaptersForNumberKeys(emptySet(), fresh))
    }

    @Test
    fun `the carried history row points at the same number on the new source`() {
        val fresh = listOf(chapter("n1", 1.0), chapter("n5", 5.0, name = "Five"))

        val carried =
            MigrationCarry.carriedHistory(
                source = row("old5", 5.0, progress = 0.7),
                oldChapterNumber = null,
                timestampEpochMillis = 99,
                newChapters = fresh,
                target = SeriesRef("new", "nm"),
                targetLabel = "New",
                title = "T2",
                coverUrl = "cover",
            )

        assertEquals("n5", carried?.chapterId)
        assertEquals(1, carried?.chapterIndex)
        assertEquals("Five", carried?.chapterLabel)
        assertEquals(0.7, carried?.progressFraction)
        assertEquals(0L, carried?.timeReadMs)
        assertEquals(SeriesRef("new", "nm"), carried?.series)
    }

    @Test
    fun `a row with no number uses the number found in the old list and none maps nowhere`() {
        val fresh = listOf(chapter("n5", 5.0))
        val fromList =
            MigrationCarry.carriedHistory(row("o", null), 5.0, 1, fresh, SeriesRef("n", "m"), "N", "T", null)
        assertEquals("n5", fromList?.chapterId)
        assertNull(MigrationCarry.carriedHistory(row("o", null), null, 1, fresh, SeriesRef("n", "m"), "N", "T", null))
        assertNull(MigrationCarry.carriedHistory(row("o", 8.0), null, 1, fresh, SeriesRef("n", "m"), "N", "T", null))
    }

    @Test
    fun `a summary tells what moved`() {
        val summary =
            MigrationSummary()
                .plus(TitleCarryResult(chaptersMarkedRead = 5, historyCarried = true))
                .plus(TitleCarryResult(progressSkipped = true))
        assertEquals(2, summary.moved)
        assertEquals(
            "Moved 2 titles to New. Marked 5 chapters read. Reading progress could not be carried for 1 title.",
            summary.describe("New"),
        )
        assertEquals("Moved 1 title to New.", MigrationSummary().plus(TitleCarryResult()).describe("New"))
    }

    @Test
    fun `what a move needs from the new source follows the options`() {
        val data = OldTitleData(setOf(1_000), 1, null, null, null, emptyList())
        assertEquals(true, data.needsNewChapters(MigrationOptions()))
        assertEquals(false, data.needsNewChapters(MigrationOptions(carryReadProgress = false)))
        assertEquals(false, OldTitleData(emptySet(), 0, null, null, null, emptyList()).needsNewChapters(MigrationOptions()))
    }
}
