package moe.boundless.data.library

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.sql.SqlReadMarks
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The real read marks over the production schema in memory: marking, observing, counts and the resume anchor. */
class ReadMarksTest {
    private val db = LibraryDb()
    private val clock = FixedClock(5_000L)
    private val series = SeriesRef("src", "m1")
    private val other = SeriesRef("src", "m2")

    // Real dispatchers: SQLDelight's flows need a thread, and these tests wait for the first value of each.
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    private val marks: ReadMarks = SqlReadMarks(db.database, dispatchers, clock)

    @AfterTest
    fun close() = db.close()

    private fun <T> Outcome<T>.value(): T = assertIs<Outcome.Success<T>>(this).value

    private fun storedStats(series: SeriesRef) =
        db.database.libraryEntryEntityQueries
            .selectByKey(series.sourceId, series.mangaId)
            .executeAsOne()

    @Test
    fun `marking chapters read counts only the new ones`() =
        runTest {
            assertEquals(2, marks.markRead(series, listOf("c1", "c2")).value())
            assertEquals(1, marks.markRead(series, listOf("c2", "c3", "c3")).value())
            assertEquals(0, marks.markRead(series, listOf("c1")).value())
        }

    @Test
    fun `marking chapters unread counts only the ones that were read`() =
        runTest {
            marks.markRead(series, listOf("c1", "c2", "c3"))

            assertEquals(2, marks.markUnread(series, listOf("c1", "c2", "c9")).value())
            assertEquals(0, marks.markUnread(series, listOf("c1")).value())
        }

    @Test
    fun `a title that is not saved can still be read`() =
        runTest {
            marks.markRead(series, listOf("c1"))

            assertEquals(setOf("c1"), marks.observe(series).first().readChapterIds)
        }

    @Test
    fun `marks of one series never show in another`() =
        runTest {
            marks.markRead(series, listOf("c1"))
            marks.markRead(other, listOf("c2"))

            marks.observe(series).test {
                assertEquals(setOf("c1"), awaitItem().readChapterIds)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `observing a series with nothing read gives the empty state`() =
        runTest {
            marks.observe(series).test {
                assertEquals(ReadState.None, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `observing gives a new state after a mark`() =
        runTest {
            marks.observe(series).test {
                assertEquals(ReadState.None, awaitItem())
                marks.markRead(series, listOf("c1"))
                assertEquals(setOf("c1"), awaitItem().readChapterIds)
                marks.markUnread(series, listOf("c1"))
                assertEquals(emptySet(), awaitItem().readChapterIds)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a saved title keeps its read count unread count and progress in step`() =
        runTest {
            db.save(series, known = 10)

            marks.markRead(series, listOf("c1", "c2", "c3", "c4"))

            val row = storedStats(series)
            assertEquals(4L, row.readCount)
            assertEquals(6L, row.unreadCount)
            assertEquals(400L, row.progressPermille)

            marks.markUnread(series, listOf("c1"))

            assertEquals(3L, storedStats(series).readCount)
            assertEquals(7L, storedStats(series).unreadCount)
        }

    @Test
    fun `a saved title with no known total has no unread count and no progress`() =
        runTest {
            db.save(series, known = null)

            marks.markRead(series, listOf("c1", "c2"))

            val row = storedStats(series)
            assertEquals(2L, row.readCount)
            assertEquals(0L, row.unreadCount)
            assertNull(row.progressPermille)
        }

    @Test
    fun `the open chapter adds its share to progress until it is finished`() =
        runTest {
            db.save(series, known = 10)
            db.opened(series, "c5", number = 5.0, at = 100, progress = 0.5)
            marks.markRead(series, listOf("c1", "c2", "c3", "c4"))

            assertEquals(450L, storedStats(series).progressPermille)

            marks.markRead(series, listOf("c5"))

            assertEquals(500L, storedStats(series).progressPermille)
        }

    @Test
    fun `the last read time of a saved title follows the newest history row`() =
        runTest {
            db.save(series, known = 10)
            db.opened(series, "c1", number = 1.0, at = 700)
            db.opened(series, "c2", number = 2.0, at = 300)

            marks.markRead(series, listOf("c1"))

            assertEquals(700L, storedStats(series).lastReadAtEpochMillis)
        }

    @Test
    fun `marking every chapter of a series unread clears the marks and the counts`() =
        runTest {
            db.save(series, known = 4)
            db.save(other, known = 4)
            marks.markRead(series, listOf("c1", "c2", "c3"))
            marks.markRead(other, listOf("c1"))

            val removed = marks.markAllUnread(listOf(series, other, SeriesRef("src", "never"))).value()

            assertEquals(4, removed)
            assertEquals(0L, storedStats(series).readCount)
            assertEquals(4L, storedStats(series).unreadCount)
            assertEquals(0L, storedStats(other).readCount)
        }

    @Test
    fun `pruning drops the marks of chapters the source no longer lists`() =
        runTest {
            marks.markRead(series, listOf("c1", "c2", "c3"))

            assertEquals(2, marks.prune(series, setOf("c1", "c9")).value())

            marks.observe(series).test {
                assertEquals(setOf("c1"), awaitItem().readChapterIds)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `an empty live list prunes nothing because it is usually a failed fetch`() =
        runTest {
            marks.markRead(series, listOf("c1", "c2"))

            assertEquals(0, marks.prune(series, emptySet()).value())
            assertEquals(2, marks.markUnread(series, listOf("c1", "c2")).value())
        }

    @Test
    fun `a backfilled mark has no read time and a reader mark has one`() =
        runTest {
            marks.markRead(series, listOf("fromReader"), ReadOrigin.Reader)
            marks.markRead(series, listOf("fromBackup"), ReadOrigin.Backfill)
            marks.markRead(series, listOf("byHand"), ReadOrigin.Manual)

            val times =
                db.database.readChapterEntityQueries
                    .selectIdsForSeries(series.sourceId, series.mangaId)
                    .executeAsList()
            assertEquals(3, times.size)
            val at = { id: String ->
                db.driver
                    .executeQuery(
                        null,
                        "SELECT readAtEpochMillis FROM readChapterEntity WHERE chapterId = '$id'",
                        { cursor ->
                            cursor.next()
                            app.cash.sqldelight.db.QueryResult
                                .Value(cursor.getLong(0))
                        },
                        0,
                    ).value
            }
            assertEquals(5_000L, at("fromReader"))
            assertEquals(0L, at("fromBackup"))
            assertEquals(5_000L, at("byHand"))
        }

    @Test
    fun `the anchor is the furthest chapter opened and the resume id follows it`() =
        runTest {
            db.opened(series, "c3", number = 3.0, at = 100, progress = 0.4, label = "Chapter 3")
            db.opened(series, "c1", number = 1.0, at = 900, progress = 1.0)

            marks.observe(series).test {
                val state = awaitItem()
                assertEquals("c3", state.resumeChapterId)
                assertEquals("c3", state.anchor?.chapterId)
                assertEquals(0.4, state.anchor?.progressFraction)
                assertEquals("Chapter 3", state.anchor?.chapterLabel)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `chapters opened but not finished are in progress and finished ones are not`() =
        runTest {
            db.opened(series, "c1", number = 1.0, at = 100, progress = 0.333)
            db.opened(series, "c2", number = 2.0, at = 200, progress = 0.99)
            db.opened(series, "c3", number = 3.0, at = 300, progress = 0.0)
            db.opened(series, "c4", number = 4.0, at = 400, progress = 0.5)
            marks.markRead(series, listOf("c4"))

            marks.observe(series).test {
                assertEquals(mapOf("c1" to 0.33), awaitItem().inProgress)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the anchor in memory is the row the sql query picks`() =
        runTest {
            db.opened(series, "a", number = null, at = 900)
            db.opened(series, "b", number = 2.0, at = 100)
            db.opened(series, "c", number = 2.0, at = 500)
            db.opened(series, "d", number = 1.0, at = 800)

            val sql =
                db.database.readingHistoryEntityQueries
                    .selectFurthestForSeries(series.sourceId, series.mangaId)
                    .executeAsOne()
            val rows =
                db.database.readingHistoryEntityQueries
                    .selectForSeries(series.sourceId, series.mangaId)
                    .executeAsList()

            assertEquals("c", sql.chapterId)
            assertEquals(
                sql.chapterId,
                moe.boundless.data.library.sql
                    .furthest(rows)
                    ?.chapterId,
            )
            assertTrue(rows.size == 4)
        }

    @Test
    fun `a read, an unread and a bulk unread are announced and a backfill is not`() =
        runTest {
            marks.changes.test {
                marks.markRead(series, listOf("c1", "c2"))
                assertEquals(ReadMarkChange(series, listOf("c1", "c2"), read = true, atEpochMillis = 5_000L), awaitItem())

                marks.markRead(series, listOf("c3"), ReadOrigin.Backfill)
                marks.markUnread(series, listOf("c1", "c9"))
                assertEquals(ReadMarkChange(series, listOf("c1"), read = false, atEpochMillis = 5_000L), awaitItem())

                marks.markAllUnread(listOf(series, other))
                assertEquals(listOf("c2", "c3"), awaitItem().chapterIds.sorted())
                expectNoEvents()
            }
        }

    @Test
    fun `a read from another device is stored quietly and an unread removes only an older mark`() =
        runTest {
            marks.markRead(series, listOf("c1"))
            marks.markRead(series, listOf("c2"), ReadOrigin.Backfill)

            marks.changes.test {
                val changed =
                    marks
                        .applyRemote(
                            series,
                            listOf(
                                RemoteMark("c3", read = true, atEpochMillis = 9_000L),
                                RemoteMark("c1", read = false, atEpochMillis = 4_000L),
                                RemoteMark("c2", read = false, atEpochMillis = 100L),
                                RemoteMark("c9", read = false, atEpochMillis = 9_000L),
                            ),
                        ).value()

                assertEquals(2, changed)
                expectNoEvents()
            }
            val read = marks.observe(series).first().readChapterIds
            assertEquals(setOf("c1", "c3"), read)
        }
}
