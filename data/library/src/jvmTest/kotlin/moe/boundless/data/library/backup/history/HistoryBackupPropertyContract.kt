package moe.boundless.data.library.backup.history

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Properties 5 to 7 of backup design 13 for the history data: 200 seeded random files over a cap of 8 rows, so the cap and the
 * bank are crossed often, the seed in every message, run against the real port and against the fake.
 */
abstract class HistoryBackupPropertyContract {
    internal abstract fun newHarness(cap: Int): HistoryHarness

    private suspend fun <T> withBackup(block: suspend (HistoryBackup) -> T): T {
        val harness = newHarness(CAP)
        try {
            return block(harness.backup)
        } finally {
            harness.close()
        }
    }

    private suspend fun HistoryBackup.mergeFile(file: RandomFile) =
        merge(file.history.asSequence(), file.marks.asSequence(), file.numbers.asSequence(), file.bank).ok()

    private suspend fun HistoryBackup.previewFile(file: RandomFile) =
        preview(file.history.asSequence(), file.marks.asSequence(), file.numbers.asSequence(), file.bank).ok()

    @Test
    fun `restoring a random file twice is restoring it once`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val base = RandomHistory(seed * 2).file()
                val file = RandomHistory(seed * 2 + 1).file()
                withBackup { backup ->
                    backup.mergeFile(base)
                    backup.mergeFile(file)
                    val once = backup.snapshot()

                    val again = backup.mergeFile(file)

                    assertEquals(once, backup.snapshot(), context)
                    assertEquals(0, again.historyAdded + again.historyUpdated + again.readMarksAdded + again.numbersAdded, context)
                    assertTrue(once.history.size <= CAP, context)
                }
            }
        }

    @Test
    fun `the preview of a random file is what the merge then reports and a preview after has nothing to add`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val base = RandomHistory(seed * 2).file()
                val file = RandomHistory(seed * 2 + 1).file()
                withBackup { backup ->
                    backup.mergeFile(base)
                    val before = backup.snapshot()

                    val preview = backup.previewFile(file)
                    assertEquals(before, backup.snapshot(), context)
                    val merge = backup.mergeFile(file)

                    assertEquals(merge.asPreview(), preview, context)
                    assertEquals(
                        file.history.size,
                        merge.historyAdded + merge.historyDropped + merge.historyUpdated + merge.historyUnchanged +
                            file.history.count { it.chapterId == NO_CHAPTER_ID },
                        context,
                    )
                    val after = backup.previewFile(file)
                    assertTrue(!after.hasChanges, "$context $after")
                }
            }
        }

    @Test
    fun `restoring two files in either order gives the same rows when their times are all different`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val times = (1L..TIME_POOL).shuffled(kotlin.random.Random(seed)).toMutableList()
                val first = RandomHistory(seed * 2).distinctRows(times)
                val second = RandomHistory(seed * 2 + 1).distinctRows(times)
                val forward =
                    withBackup { backup ->
                        backup.merge(first.asSequence()).ok()
                        backup.merge(second.asSequence()).ok()
                        backup.exportedHistory()
                    }
                val backward =
                    withBackup { backup ->
                        backup.merge(second.asSequence()).ok()
                        backup.merge(first.asSequence()).ok()
                        backup.exportedHistory()
                    }

                assertEquals(forward, backward, context)
            }
        }

    @Test
    fun `a merge never lowers the total reading time a reader had`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val base = RandomHistory(seed * 2).file()
                val file = RandomHistory(seed * 2 + 1).file()
                withBackup { backup ->
                    backup.mergeFile(base)
                    val before = backup.snapshot()

                    backup.mergeFile(file)
                    val after = backup.snapshot()

                    assertTrue(after.bank >= before.bank, context)
                    val keptTotal = before.history.sumOf { it.timeReadMs } + before.bank
                    val laterTotal =
                        after.history
                            .filter { later ->
                                before.history.any { it.series == later.series && it.chapterId == later.chapterId }
                            }.sumOf { it.timeReadMs } +
                            after.bank
                    assertTrue(laterTotal >= keptTotal, "$context $laterTotal < $keptTotal")
                }
            }
        }

    private companion object {
        const val ITERATIONS = 200
        const val CAP = 8
        const val TIME_POOL = 400L
    }
}
