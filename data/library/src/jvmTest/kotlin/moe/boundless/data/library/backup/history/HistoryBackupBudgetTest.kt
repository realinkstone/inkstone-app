package moe.boundless.data.library.backup.history

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.data.testing.scaledBudget
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * The budgets of backup design 11 for the history half of a restore: 3,000 history rows and 100,000 read marks merge in under
 * two seconds on the JVM host, and a file already here is quicker. The JVM figures stand for a phone and [scaledBudget]
 * stretches them for a Kotlin/Native binary.
 */
class HistoryBackupBudgetTest {
    private val harness = SqlHistoryHarness()
    private val backup = harness.backup

    @AfterTest
    fun close() = harness.close()

    private fun history() = bulk(HistoryBackup.MAX_ROWS, firstAt = 1_000L)

    // A thousand titles of a hundred chapters each: the shape of a library moved from another reader.
    private fun marks(): Sequence<ReadMarkGroup> =
        (0 until TITLES).asSequence().map { title ->
            marks("t$title", *Array(MARKS_PER_TITLE) { "chapter-$it" }, source = "src${title % 4}")
        }

    private suspend fun timed(
        budget: Duration,
        what: String,
        block: suspend () -> Unit,
    ) {
        val start = TimeSource.Monotonic.markNow()
        block()
        val took = start.elapsedNow()
        println("$what took $took")
        assertTrue(took < scaledBudget(budget), "$what took $took, the budget is ${scaledBudget(budget)}")
    }

    @Test
    fun `three thousand rows and a hundred thousand marks merge into an empty library within the budget`() =
        runTest {
            timed(MERGE_EMPTY, "merge into an empty library") {
                val merge = backup.merge(history().asSequence(), marks()).ok()
                assertEquals(HistoryBackup.MAX_ROWS, merge.historyAdded)
                assertEquals(TITLES * MARKS_PER_TITLE, merge.readMarksAdded)
            }

            assertEquals(HistoryBackupCounts(HistoryBackup.MAX_ROWS, TITLES * MARKS_PER_TITLE, 0), backup.counts())
        }

    @Test
    fun `a file that is already here merges within the budget and changes nothing`() =
        runTest {
            backup.merge(history().asSequence(), marks()).ok()
            val before = backup.exportedHistory()

            timed(MERGE_PRESENT, "merge of a file already here") {
                val merge = backup.merge(history().asSequence(), marks()).ok()
                assertEquals(HistoryBackup.MAX_ROWS, merge.historyUnchanged)
                assertEquals(TITLES * MARKS_PER_TITLE, merge.readMarksUnchanged)
            }

            assertEquals(before, backup.exportedHistory())
        }

    @Test
    fun `the preview of the same file is within the budget`() =
        runTest {
            timed(PREVIEW, "preview into an empty library") {
                assertEquals(HistoryBackup.MAX_ROWS, backup.preview(history().asSequence(), marks()).ok().toAdd)
            }
            backup.merge(history().asSequence(), marks()).ok()
            timed(PREVIEW, "preview of a file already here") {
                assertEquals(HistoryBackup.MAX_ROWS, backup.preview(history().asSequence(), marks()).ok().unchanged)
            }
        }

    @Test
    fun `the export of the rows and the marks is within the budget and holds one page at a time`() =
        runTest {
            backup.merge(history().asSequence(), marks()).ok()

            timed(EXPORT, "export of the history and the marks") {
                assertEquals(HistoryBackup.MAX_ROWS, backup.exportedHistory().size)
                val pages = backup.markPages()
                assertEquals(TITLES, pages.sumOf { it.size })
                assertEquals(HistoryBackup.TITLES_PER_PAGE, pages.maxOf { it.size })
            }
        }

    private companion object {
        const val TITLES = 1_000
        const val MARKS_PER_TITLE = 100
        val MERGE_EMPTY = 2.seconds
        val MERGE_PRESENT = 1_500.milliseconds
        val PREVIEW = 1_500.milliseconds
        val EXPORT = 1_500.milliseconds
    }
}
