package moe.boundless.data.library.backup.library

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.FakeLibraryBackup
import kotlin.test.Test
import kotlin.test.assertEquals

/** The same contract against the fake that feature tests use, so the fake is held to what the real port does. */
class FakeLibraryBackupContractTest : LibraryBackupContract() {
    override fun newHarness(): BackupHarness = fakeHarness()

    @Test
    fun `a fake that fails answers every call with its error and changes nothing`() =
        runTest {
            val fake = FakeLibraryBackup()
            fake.failWith = AppError.Storage("disk")

            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.merge(emptyList(), sequenceOf(entry("a"))))
            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.categories())
            assertEquals(listOf(Outcome.Failure(AppError.Storage("disk"))), fake.export().toList())
            assertEquals(emptyList(), fake.titles)
        }

    @Test
    fun `a seeded fake exports what it was given`() =
        runTest {
            val fake = FakeLibraryBackup()
            fake.seed(titles = listOf(entry("b"), entry("a")))

            assertEquals(listOf("a", "b"), fake.exported().map { it.series.mangaId })
        }
}

/** The fake behind the harness the contract is written against, with a clock the test moves. */
internal fun fakeHarness(): BackupHarness {
    var now = 0L
    val fake = FakeLibraryBackup(clock = { now })
    return object : BackupHarness {
        override val backup: LibraryBackup = fake

        override fun setNow(millis: Long) {
            now = millis
        }

        override fun close() = Unit
    }
}
