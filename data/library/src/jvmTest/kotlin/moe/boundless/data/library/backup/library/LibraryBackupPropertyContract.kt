package moe.boundless.data.library.backup.library

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Property tests 4 to 6 of backup design 13 for the library half: 200 seeded random files, the seed in every message, run
 * against the real port and against the fake.
 */
abstract class LibraryBackupPropertyContract {
    protected abstract fun newHarness(): BackupHarness

    private suspend fun <T> withHarness(block: suspend (LibraryBackup) -> T): T {
        val harness = newHarness()
        try {
            return block(harness.backup)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `the preview of a random file is what the merge then reports`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val before = RandomBackups(seed * 2).file()
                val file = RandomBackups(seed * 2 + 1).file()
                withHarness { backup ->
                    backup.merge(before.shelves, before.library.asSequence()).ok()
                    val titlesBefore = backup.exported()
                    val shelvesBefore = backup.shelvesNow()

                    val preview = backup.preview(file.shelves, file.library.asSequence()).ok()
                    assertEquals(titlesBefore, backup.exported(), context)
                    assertEquals(shelvesBefore, backup.shelvesNow(), context)
                    val merge = backup.merge(file.shelves, file.library.asSequence()).ok()

                    assertEquals(merge.asPreview(), preview, context)
                    val blankShelves = file.shelves.count { !it.deleted && it.category.name.isBlank() }
                    assertEquals(
                        file.library.size,
                        merge.titlesAdded + merge.titlesUpdated + merge.titlesUnchanged + merge.unreadable - blankShelves,
                        context,
                    )
                    val after = backup.preview(file.shelves, file.library.asSequence()).ok()
                    assertTrue(!after.hasChanges, "$context $after")
                }
            }
        }

    @Test
    fun `a random file merged twice is a random file merged once`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val before = RandomBackups(seed * 2).file()
                val file = RandomBackups(seed * 2 + 1).file()
                withHarness { backup ->
                    backup.merge(before.shelves, before.library.asSequence()).ok()
                    backup.merge(file.shelves, file.library.asSequence()).ok()
                    val once = backup.exported()
                    val onceShelves = backup.shelvesNow()

                    val again = backup.merge(file.shelves, file.library.asSequence()).ok()

                    assertEquals(once, backup.exported(), context)
                    assertEquals(onceShelves, backup.shelvesNow(), context)
                    assertEquals(0, again.titlesAdded + again.titlesUpdated + again.categoriesAdded, context)
                }
            }
        }

    @Test
    fun `a merge never loses a title a shelf or a shelf of a title`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val before = RandomBackups(seed * 2).file()
                val file = RandomBackups(seed * 2 + 1).file()
                withHarness { backup ->
                    backup.merge(before.shelves, before.library.asSequence()).ok()
                    val titlesBefore = backup.exported().associateBy { it.series }
                    val shelvesBefore = backup.shelvesNow()

                    backup.merge(file.shelves, file.library.asSequence()).ok()

                    val titlesAfter = backup.exported().associateBy { it.series }
                    for ((series, old) in titlesBefore) {
                        val now = titlesAfter.getValue(series)
                        assertTrue(old.categoryIds.all { it in now.categoryIds }, "$context $series")
                        assertEquals(
                            old.copy(categoryIds = emptySet(), updatedAtEpochMillis = 0L),
                            now.copy(categoryIds = emptySet(), updatedAtEpochMillis = 0L),
                            "$context $series",
                        )
                    }
                    val shelvesAfter = backup.shelvesNow().associateBy { it.category.id }
                    for (old in shelvesBefore) assertEquals(old, shelvesAfter[old.category.id], context)
                }
            }
        }

    @Test
    fun `an export restored into an empty library exports the same document`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val file = RandomBackups(seed).file()
                val source = newHarness()
                val target = newHarness()
                try {
                    source.backup.merge(file.shelves, file.library.asSequence()).ok()
                    val titles = source.backup.exported()
                    val shelves = source.backup.shelvesNow()

                    target.backup.merge(shelves, titles.asSequence()).ok()

                    assertEquals(titles, target.backup.exported(), context)
                    assertEquals(shelves, target.backup.shelvesNow(), context)
                } finally {
                    source.close()
                    target.close()
                }
            }
        }

    private companion object {
        const val ITERATIONS: Int = 200
    }
}
