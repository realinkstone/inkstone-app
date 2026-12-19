package moe.boundless.data.library.backup.history

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.testing.FakeHistoryBackup
import kotlin.test.assertIs

/** A history record as a backup file holds it, with defaults a test overrides one at a time. */
internal fun row(
    manga: String = "m1",
    chapter: String = "c1",
    at: Long = 100L,
    source: String = "ext",
    time: Long = 0L,
    cover: String? = null,
    index: Int = 0,
    label: String = "Chapter $chapter",
    title: String = "Title $manga",
    number: Double? = 1.0,
    progress: Double = 0.5,
    novel: Boolean = false,
    updated: Long = at,
): HistoryRecord =
    HistoryRecord(
        series = SeriesRef(source, manga),
        chapterId = chapter,
        sourceLabel = "Source $source",
        title = title,
        chapterLabel = label,
        chapterIndex = index,
        chapterNumber = number,
        progressFraction = progress,
        timeReadMs = time,
        isNovel = novel,
        timestampEpochMillis = at,
        updatedAtEpochMillis = updated,
        coverUrl = cover,
    )

/** [count] rows of distinct titles with times [firstAt], [firstAt] + 1 and on. */
internal fun bulk(
    count: Int,
    firstAt: Long,
    time: Long = 10L,
    prefix: String = "m",
): List<HistoryRecord> = List(count) { index -> row(manga = "$prefix$index", at = firstAt + index, time = time) }

internal fun marks(
    manga: String,
    vararg chapters: String,
    source: String = "ext",
): ReadMarkGroup = ReadMarkGroup(SeriesRef(source, manga), chapters.toList())

internal fun numbers(
    manga: String,
    vararg keys: Long,
    source: String = "ext",
): ImportedNumbers = ImportedNumbers(SeriesRef(source, manga), keys.toList())

/** What the port holds, in the order an export gives it, so two states compare with one equals. */
internal data class Snapshot(
    val history: List<HistoryRecord>,
    val bank: Long,
    val marks: List<ReadMarkGroup>,
    val numbers: List<ImportedNumbers>,
)

internal suspend fun HistoryBackup.snapshot(): Snapshot = Snapshot(exportedHistory(), bankedMs().ok(), exportedMarks(), exportedNumbers())

internal suspend fun HistoryBackup.historyPages(): List<List<HistoryRecord>> =
    exportHistory().toList().map {
        assertIs<Outcome.Success<List<HistoryRecord>>>(it).value
    }

internal suspend fun HistoryBackup.exportedHistory(): List<HistoryRecord> = historyPages().flatten()

internal suspend fun HistoryBackup.markPages(): List<List<ReadMarkGroup>> =
    exportReadMarks().toList().map {
        assertIs<Outcome.Success<List<ReadMarkGroup>>>(it).value
    }

internal suspend fun HistoryBackup.exportedMarks(): List<ReadMarkGroup> = markPages().flatten()

internal suspend fun HistoryBackup.exportedNumbers(): List<ImportedNumbers> =
    exportImportedNumbers().toList().flatMap {
        assertIs<Outcome.Success<List<ImportedNumbers>>>(it).value
    }

internal fun <T> Outcome<T>.ok(): T = assertIs<Outcome.Success<T>>(this).value

/** The port the contract is written against, over a fresh state. */
internal interface HistoryHarness {
    val backup: HistoryBackup

    fun close()
}

/** The real port over the production schema in memory, on real dispatchers because a merge is a blocking transaction. */
internal class SqlHistoryHarness(
    cap: Int = HistoryBackup.MAX_ROWS,
) : HistoryHarness {
    val db = LibraryDb()
    val log = InMemoryErrorLog()
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    override val backup: HistoryBackup = SqlHistoryBackup(db.database, dispatchers, log, cap = cap)

    override fun close() = db.close()
}

/** The fake behind the same contract. */
internal class FakeHistoryHarness(
    cap: Int = HistoryBackup.MAX_ROWS,
) : HistoryHarness {
    override val backup: HistoryBackup = FakeHistoryBackup(cap)

    override fun close() = Unit
}
