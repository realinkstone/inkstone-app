package moe.boundless.data.reader.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.data.reader.SqlNovelMarks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val anyThread =
    object : DispatcherProvider {
        override val io = Dispatchers.Default
        override val default = Dispatchers.Default
        override val main = Dispatchers.Default
    }

private class SqlMarksHarness : MarksHarness {
    val driver = createInMemoryDriver()
    val database = BoundlessDatabase(driver)
    val log = InMemoryErrorLog()
    override val backup: NovelMarksBackup = SqlNovelMarksBackup(database, anyThread, log)

    override fun close() = driver.close()
}

/** The contract against the SQL port over the production schema. */
class SqlNovelMarksBackupContractTest : NovelMarksBackupContract() {
    override fun newHarness(): MarksHarness = SqlMarksHarness()
}

/** What only the SQL port does: its tables, its failures and the reader that shares them. */
class SqlNovelMarksBackupTest {
    @Test
    fun `a restored mark shows in the reader and a mark the reader made is exported`() =
        runTest {
            val harness = SqlMarksHarness()
            val reader = SqlNovelMarks(harness.database, anyThread, FakeClock())
            val series = SeriesRef("ext", "book")
            harness.backup.merge(sequenceOf(record("restored", series, note = "from a file"))).ok()
            val made = (reader.add(series, NovelMarkDraft(chapterId = "c2", quote = "a line")) as Outcome.Success).value

            assertEquals(
                setOf("restored", made.id),
                reader
                    .observeTitle(series)
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(
                setOf("restored", made.id),
                harness.backup
                    .exported()
                    .map { it.mark.id }
                    .toSet(),
            )
            harness.close()
        }

    @Test
    fun `a Flutter blob restores and exports back to the same marks`() =
        runTest {
            val blob =
                Json
                    .parseToJsonElement(
                        """{"titles":{"ext|book":[{"id":"a","chapterId":"c1","kind":"note","quote":"q","prefix":"p","occurrence":1,
                    |"paragraph":2,"progress":0.5,"color":"pink","style":"wavyUnderline","note":"n","createdAt":10,"updatedAt":20}],
                    |"ext2|other":[{"id":"b","chapterId":"c3","kind":"bookmark","quote":"x","prefix":"","occurrence":0,"paragraph":0,
                    |"progress":1.0,"color":"yellow","style":"highlighter","note":"","createdAt":1,"updatedAt":2}]},
                    |"removed":{"gone":99}}
                        """.trimMargin(),
                    ).jsonObject
            val harness = SqlMarksHarness()

            val parsed = NovelMarksBlob.parse(blob)
            harness.backup.merge(parsed.records.asSequence()).ok()

            assertEquals(0, parsed.unreadable)
            val exported = NovelMarksBlob.toBlob(harness.backup.exported().asSequence())
            assertEquals(blob.filterKeys { it == "titles" }, exported.filterKeys { it == "titles" })
            harness.close()
        }

    @Test
    fun `a database that refuses is a storage failure and goes to the error log`() =
        runTest {
            val harness = SqlMarksHarness()
            harness.driver.close()

            val merge = harness.backup.merge(sequenceOf(record("m")))
            val export = harness.backup.export()
            val preview = harness.backup.preview(sequenceOf(record("m")))

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(merge).error)
            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(export).error)
            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(preview).error)
            assertEquals(0, harness.backup.count())
            assertTrue(harness.log.entries.isNotEmpty() && harness.log.entries.all { it.level == LogLevel.Error })
        }

    @Test
    fun `the sentence of a failure is safe to show`() =
        runTest {
            val harness = SqlMarksHarness()
            harness.driver.close()

            val error = assertIs<Outcome.Failure>(harness.backup.merge(sequenceOf(record("m")))).error

            assertEquals("Your notes and highlights could not be restored from the backup. Try again.", error.message)
        }
}
