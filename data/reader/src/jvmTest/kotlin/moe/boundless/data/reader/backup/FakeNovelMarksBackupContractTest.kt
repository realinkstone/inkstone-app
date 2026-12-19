package moe.boundless.data.reader.backup

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.FakeNovelMarksBackup
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeMarksHarness : MarksHarness {
    override val backup: NovelMarksBackup = FakeNovelMarksBackup()

    override fun close() = Unit
}

/** The contract against the fake that feature tests use, so the fake is held to what the real port does. */
class FakeNovelMarksBackupContractTest : NovelMarksBackupContract() {
    override fun newHarness(): MarksHarness = FakeMarksHarness()

    @Test
    fun `a fake that fails answers every call with its error and changes nothing`() =
        runTest {
            val fake = FakeNovelMarksBackup()
            fake.failWith = AppError.Storage("disk")

            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.merge(sequenceOf(record("a"))))
            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.preview(sequenceOf(record("a"))))
            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.export())
            assertEquals(0, fake.count())
            assertEquals(emptyList(), fake.marks)
        }

    @Test
    fun `a seeded fake lists what it was given`() =
        runTest {
            val fake = FakeNovelMarksBackup()
            fake.seed(record("b"), record("a"))

            assertEquals(listOf("a", "b"), fake.marks.map { it.mark.id })
            assertEquals(2, fake.count())
        }
}
