package moe.boundless.data.reader

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.testing.FakeClock
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** The cases of the Flutter `NovelMarksStore` over the production schema. */
class SqlNovelMarksTest {
    private val driver = createInMemoryDriver()
    private val database = BoundlessDatabase(driver)
    private val clock = FakeClock()
    private val dispatcher = StandardTestDispatcher()
    private val dispatchers =
        object : DispatcherProvider {
            override val io = dispatcher
            override val default = dispatcher
            override val main = dispatcher
        }
    private val marks: NovelMarks = SqlNovelMarks(database, dispatchers, clock)
    private val series = SeriesRef("src", "book")

    @AfterTest
    fun close() = driver.close()

    private fun draft(
        quote: String = "a line",
        chapterId: String = "c1",
        note: String = "",
        kind: MarkKind = MarkKind.Highlight,
    ) = NovelMarkDraft(
        chapterId = chapterId,
        quote = quote,
        prefix = "before ",
        occurrence = 1,
        paragraph = 3,
        progress = 0.4,
        note = note,
        kind = kind,
    )

    private suspend fun add(d: NovelMarkDraft = draft()): NovelMark = (marks.add(series, d) as Outcome.Success).value

    @Test
    fun `a new highlight keeps its anchor and gets an id and the time`() =
        runTest(dispatcher) {
            val mark = add()

            assertEquals("a line", mark.quote)
            assertEquals("before ", mark.prefix)
            assertEquals(1, mark.occurrence)
            assertEquals(3, mark.paragraph)
            assertEquals(0.4, mark.progress)
            assertEquals(MarkKind.Highlight, mark.kind)
            assertEquals(clock.now().toEpochMilliseconds(), mark.createdAtEpochMillis)
            assertTrue(mark.id.contains('-'))
            assertEquals(mark, marks.markById(mark.id))
        }

    @Test
    fun `a mark with a note is a note and a bookmark stays a bookmark`() =
        runTest(dispatcher) {
            assertEquals(MarkKind.Note, add(draft(note = "remember this")).kind)
            assertEquals(MarkKind.Highlight, add(draft(note = "   ")).kind)
            assertEquals(MarkKind.Bookmark, add(draft(note = "x", kind = MarkKind.Bookmark)).kind)
        }

    @Test
    fun `a note is clipped and progress is held to range`() =
        runTest(dispatcher) {
            val long = add(draft(note = "n".repeat(NovelMark.NOTE_MAX + 50)).copy(progress = 4.0))

            assertEquals(NovelMark.NOTE_MAX, long.note.length)
            assertEquals(1.0, long.progress)
        }

    @Test
    fun `ids never repeat`() =
        runTest(dispatcher) {
            val ids = (1..40).map { add().id }.toSet()

            assertEquals(40, ids.size)
        }

    @Test
    fun `a title that is full refuses another mark`() =
        runTest(dispatcher) {
            driver.execute(
                null,
                """
                WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < ${NovelMark.MAX_PER_TITLE - 1})
                INSERT INTO novelMarkEntity (sourceId, mangaId, id, chapterId, kind, color, style, createdAtEpochMillis, updatedAtEpochMillis)
                SELECT 'src', 'book', 'seed' || i, 'c1', 'highlight', 'yellow', 'highlighter', 1, 1 FROM n
                """.trimIndent(),
                0,
            )

            val result = marks.add(series, draft())

            assertIs<AppError.InvalidInput>((result as Outcome.Failure).error)
            assertEquals(NovelMark.MAX_PER_TITLE, marks.observeTitle(series).first().size)
        }

    @Test
    fun `the chapter list is in reading order and the title list in creation order`() =
        runTest(dispatcher) {
            clock.advance(1.seconds)
            val late = add(draft(chapterId = "c2", quote = "late"))
            clock.advance(1.seconds)
            val early = add(draft(chapterId = "c1", quote = "early").copy(paragraph = 1))
            clock.advance(1.seconds)
            val middle = add(draft(chapterId = "c1", quote = "middle").copy(paragraph = 2))

            assertEquals(listOf(late, early, middle).map { it.id }, marks.observeTitle(series).first().map { it.id })
            assertEquals(listOf(early, middle).map { it.id }, marks.observeChapter(ChapterRef(series, "c1")).first().map { it.id })
            assertEquals(emptyList(), marks.observeChapter(ChapterRef(SeriesRef("src", "other"), "c1")).first())
        }

    @Test
    fun `editing the colour and style keeps the kind and moves the update time forward`() =
        runTest(dispatcher) {
            val mark = add()
            val edited =
                (
                    marks.edit(
                        mark.id,
                        NovelMarkChange(color = MarkColor.Pink, style = MarkStyle.WavyUnderline),
                    ) as Outcome.Success
                ).value!!

            assertEquals(MarkColor.Pink, edited.color)
            assertEquals(MarkStyle.WavyUnderline, edited.style)
            assertEquals(MarkKind.Highlight, edited.kind)
            assertTrue(edited.updatedAtEpochMillis > mark.updatedAtEpochMillis)
            assertEquals(edited, marks.markById(mark.id))
        }

    @Test
    fun `writing a note turns a highlight into a note and clearing it turns it back`() =
        runTest(dispatcher) {
            val mark = add()
            val noted = (marks.edit(mark.id, NovelMarkChange(note = "why")) as Outcome.Success).value!!
            val cleared = (marks.edit(mark.id, NovelMarkChange(note = "  ")) as Outcome.Success).value!!

            assertEquals(MarkKind.Note, noted.kind)
            assertEquals(MarkKind.Highlight, cleared.kind)
            assertNotEquals(noted.updatedAtEpochMillis, cleared.updatedAtEpochMillis)
        }

    @Test
    fun `a bookmark stays a bookmark whatever its note says`() =
        runTest(dispatcher) {
            val bookmark = add(draft(kind = MarkKind.Bookmark))
            val edited = (marks.edit(bookmark.id, NovelMarkChange(note = "x")) as Outcome.Success).value!!

            assertEquals(MarkKind.Bookmark, edited.kind)
            assertEquals("x", edited.note)
        }

    @Test
    fun `editing a mark that is not there changes nothing`() =
        runTest(dispatcher) {
            assertNull((marks.edit("missing", NovelMarkChange(color = MarkColor.Blue)) as Outcome.Success).value)
        }

    @Test
    fun `removing a mark reports whether there was one`() =
        runTest(dispatcher) {
            val mark = add()

            assertEquals(true, (marks.remove(mark.id) as Outcome.Success).value)
            assertEquals(false, (marks.remove(mark.id) as Outcome.Success).value)
            assertNull(marks.markById(mark.id))
        }

    @Test
    fun `removing a title takes its marks and no other title's`() =
        runTest(dispatcher) {
            add()
            add()
            val other = (marks.add(SeriesRef("src", "other"), draft()) as Outcome.Success).value

            assertEquals(2, (marks.removeTitle(series) as Outcome.Success).value)
            assertEquals(emptyList(), marks.observeTitle(series).first())
            assertEquals(other, marks.markById(other.id))
            assertEquals(listOf(SeriesRef("src", "other")), marks.titlesWithMarks())
        }

    @Test
    fun `a watcher hears of an added mark and not of an unrelated title`() =
        runTest(dispatcher) {
            marks.observeTitle(series).test {
                assertEquals(emptyList(), awaitItem())

                marks.add(SeriesRef("src", "other"), draft())
                val mark = add()

                assertEquals(listOf(mark.id), awaitItem().map { it.id })
                cancelAndIgnoreRemainingEvents()
            }
        }
}
