package moe.boundless.data.library.backup.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.testing.scaledBudget
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The budgets of backup design 11 at the size it names, 10,000 titles, for the library half of a restore and an export. The
 * figures are this port's share of the whole budget (the history and the writing of the file take the rest). The JVM figures
 * stand for a phone and [scaledBudget] stretches them for a Kotlin/Native binary.
 */
class LibraryBackupBudgetTest {
    private val db = LibraryDb()
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    private val backup = SqlLibraryBackup(db.database, dispatchers, InMemoryErrorLog(), FixedClock(5_000L))

    @AfterTest
    fun close() = db.close()

    /** Ten thousand titles over eight sources with two of twenty shelves each, one shelf with a long own order. */
    private fun shelves(): List<BackupCategory> =
        List(SHELVES) { index ->
            shelf(
                id = uuid(index + 1),
                name = "Shelf $index",
                sortOrder = index,
                manualOrder = if (index == 0) ownOrder() else emptyList(),
            )
        }

    // The members of the first shelf, last to first, so the order differs from the key order.
    private fun ownOrder(): List<String> =
        (TITLES - 1 downTo 0)
            .filter {
                it % SHELVES == 0 || (it * 7 + 3) % SHELVES == 0
            }.map { "src${it % 8}:m$it" }

    private fun library(): Sequence<LibraryEntry> =
        (0 until TITLES).asSequence().map { i ->
            entry(
                manga = "m$i",
                source = "src${i % 8}",
                shelves = setOf(uuid(i % SHELVES + 1), uuid((i * 7 + 3) % SHELVES + 1)),
                known = i % 700,
                added = i.toLong() + 1,
                updated = i.toLong() + 1,
            )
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
    fun `ten thousand titles merge into an empty library within the budget`() =
        runTest {
            timed(MERGE_EMPTY, "merge into an empty library") { backup.merge(shelves(), library()).ok() }

            assertEquals(TITLES, backup.counts().titles)
        }

    @Test
    fun `a file that is already here merges within the budget and changes nothing`() =
        runTest {
            backup.merge(shelves(), library()).ok()
            val before = backup.exported()

            timed(MERGE_PRESENT, "merge of a file already here") {
                val merge = backup.merge(shelves(), library()).ok()
                assertEquals(TITLES, merge.titlesUnchanged)
            }

            assertEquals(before, backup.exported())
        }

    @Test
    fun `the preview of ten thousand titles is within the budget`() =
        runTest {
            timed(PREVIEW, "preview into an empty library") {
                assertEquals(TITLES, backup.preview(shelves(), library()).ok().toAdd)
            }
            backup.merge(shelves(), library()).ok()
            timed(PREVIEW, "preview of a file already here") {
                assertEquals(TITLES, backup.preview(shelves(), library()).ok().unchanged)
            }
        }

    @Test
    fun `the export of ten thousand titles is within the budget and holds one page at a time`() =
        runTest {
            backup.merge(shelves(), library()).ok()

            timed(EXPORT, "export of the pages and the shelves") {
                var titles = 0
                var largest = 0
                for (page in backup.exportedPages()) {
                    titles += page.size
                    largest = maxOf(largest, page.size)
                    assertTrue(page.all { it.categoryIds.size == 2 })
                }
                assertEquals(TITLES, titles)
                assertEquals(LibraryBackup.PAGE_SIZE, largest)
                assertEquals(ownOrder(), backup.shelvesNow().first().manualOrder)
            }
        }

    private companion object {
        const val TITLES: Int = 10_000
        const val SHELVES: Int = 20
        val MERGE_EMPTY = 1_500.milliseconds
        val MERGE_PRESENT = 750.milliseconds
        val PREVIEW = 500.milliseconds
        val EXPORT = 750.milliseconds
    }
}
