package moe.boundless.data.library.backup.history

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.backup.format.BackupHistory
import moe.boundless.data.testing.FakeHistoryBackup
import kotlin.test.Test
import kotlin.test.assertEquals

/** The contract against the real port. */
class SqlHistoryBackupContractTest : HistoryBackupContract() {
    override fun newHarness(cap: Int): HistoryHarness = SqlHistoryHarness(cap)
}

/** The contract against the fake that feature tests use, so the fake is held to what the real port does. */
class FakeHistoryBackupContractTest : HistoryBackupContract() {
    override fun newHarness(cap: Int): HistoryHarness = FakeHistoryHarness(cap)

    @Test
    fun `a fake that fails answers every call with its error and changes nothing`() =
        runTest {
            val fake = FakeHistoryBackup()
            fake.failWith = AppError.Storage("disk")

            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.merge(sequenceOf(row("a"))))
            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.bankedMs())
            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.preview(sequenceOf(row("a"))))
            assertEquals(listOf(Outcome.Failure(AppError.Storage("disk"))), fake.exportHistory().toList())
            assertEquals(emptyList(), fake.history)
        }

    @Test
    fun `a seeded fake exports what it was given`() =
        runTest {
            val fake = FakeHistoryBackup()
            fake.seed(history = listOf(row("old", at = 1L), row("new", at = 2L)), bankedMs = 9L)

            assertEquals(listOf("new", "old"), fake.exportedHistory().map { it.series.mangaId })
            assertEquals(9L, fake.bank)
        }
}

class HistoryChapterIdTest {
    @Test
    fun `the id the reader gives a row without a chapter is the one the port drops`() {
        assertEquals(BackupHistory.NO_CHAPTER_ID, NO_CHAPTER_ID)
    }
}
