package moe.boundless.data.testing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.backup.format.BackupHistory
import moe.boundless.data.library.backup.history.HistoryBackup
import moe.boundless.data.library.backup.history.HistoryBackupCounts
import moe.boundless.data.library.backup.history.HistoryMerge
import moe.boundless.data.library.backup.history.ReadMarkTimes

/**
 * The history half of a backup in memory, following the same rules as the SQL port (backup design 6.3), so a feature test can
 * restore and export without a database. A merge works on a copy and keeps it only when it ends, so a failure or a cancellation
 * leaves the state as it was. The contract test of `data/library` runs against this and against the real thing.
 */
public class FakeHistoryBackup(
    private val cap: Int = HistoryBackup.MAX_ROWS,
) : HistoryBackup {
    private var state = State()

    // When each chapter was marked read, for the marks seeded with a time; the rest read as 0, not known.
    private val readTimes = HashMap<Pair<SeriesRef, String>, Long>()

    /** When set, every call fails with this error (an export ends with it) and changes nothing. */
    public var failWith: AppError? = null

    /** The history rows now, newest first. */
    public val history: List<HistoryRecord> get() = state.newestFirst()

    /** The banked reading time now. */
    public val bank: Long get() = state.bank

    /** The chapters read now, by title. */
    public val readMarks: Map<SeriesRef, Set<String>> get() = state.marks.mapValues { it.value.toSet() }

    /** The imported chapter numbers now, by title. */
    public val importedNumbers: Map<SeriesRef, Set<Long>> get() = state.numbers.mapValues { it.value.toSet() }

    /** Puts rows straight into the state, as if they had been recorded there. */
    public fun seed(
        history: List<HistoryRecord> = emptyList(),
        bankedMs: Long = 0L,
        readMarks: Map<SeriesRef, Set<String>> = emptyMap(),
        importedNumbers: Map<SeriesRef, Set<Long>> = emptyMap(),
        readTimes: Map<Pair<SeriesRef, String>, Long> = emptyMap(),
    ) {
        for (row in history) state.rows[row.keyOf()] = row
        state.bank = bankedMs
        for ((series, ids) in readMarks) state.marks.getOrPut(series) { HashSet() } += ids
        for ((series, keys) in importedNumbers) state.numbers.getOrPut(series) { HashSet() } += keys
        this.readTimes += readTimes
    }

    override suspend fun counts(): HistoryBackupCounts =
        if (failWith != null) {
            HistoryBackupCounts(0, 0, 0)
        } else {
            HistoryBackupCounts(state.rows.size, state.marks.values.sumOf { it.size }, state.numbers.values.sumOf { it.size })
        }

    override suspend fun bankedMs(): Outcome<Long> = failWith?.let { Outcome.Failure(it) } ?: Outcome.Success(state.bank)

    override fun exportHistory(): Flow<Outcome<List<HistoryRecord>>> = pages { state.newestFirst().chunked(HistoryBackup.PAGE_SIZE) }

    override fun exportReadMarks(): Flow<Outcome<List<ReadMarkGroup>>> =
        pages {
            state.marks.entries
                .filter { it.value.isNotEmpty() }
                .sortedWith(BY_TITLE)
                .map { ReadMarkGroup(it.key, it.value.sorted()) }
                .chunked(HistoryBackup.TITLES_PER_PAGE)
        }

    override fun exportReadMarkTimes(): Flow<Outcome<List<ReadMarkTimes>>> =
        pages {
            state.marks.entries
                .filter { it.value.isNotEmpty() }
                .sortedWith(BY_TITLE)
                .map { (series, ids) -> ReadMarkTimes(series, ids.sorted().associateWith { readTimes[series to it] ?: 0L }) }
                .chunked(HistoryBackup.TITLES_PER_PAGE)
        }

    override fun exportImportedNumbers(): Flow<Outcome<List<ImportedNumbers>>> =
        pages {
            state.numbers.entries
                .filter { it.value.isNotEmpty() }
                .sortedWith(BY_TITLE)
                .map { ImportedNumbers(it.key, it.value.sorted()) }
                .chunked(HistoryBackup.TITLES_PER_PAGE)
        }

    override suspend fun preview(
        history: Sequence<HistoryRecord>,
        readMarks: Sequence<ReadMarkGroup>,
        importedNumbers: Sequence<ImportedNumbers>,
        bankedMs: Long,
    ): Outcome<SectionPreview> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        val merge = state.copy().restore(cap, history, readMarks, importedNumbers, bankedMs, {}) { job?.isActive != false }
        return Outcome.Success(merge.asPreview())
    }

    override suspend fun merge(
        history: Sequence<HistoryRecord>,
        readMarks: Sequence<ReadMarkGroup>,
        importedNumbers: Sequence<ImportedNumbers>,
        bankedMs: Long,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<HistoryMerge> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        val working = state.copy()
        val merge = working.restore(cap, history, readMarks, importedNumbers, bankedMs, onProgress) { job?.isActive != false && isActive() }
        state = working
        return Outcome.Success(merge)
    }

    private fun <T> pages(source: () -> List<List<T>>): Flow<Outcome<List<T>>> =
        flow {
            failWith?.let {
                emit(Outcome.Failure(it))
                return@flow
            }
            for (page in source()) emit(Outcome.Success(page))
        }

    private class State(
        val rows: MutableMap<Key, HistoryRecord> = HashMap(),
        var bank: Long = 0L,
        val marks: MutableMap<SeriesRef, MutableSet<String>> = HashMap(),
        val numbers: MutableMap<SeriesRef, MutableSet<Long>> = HashMap(),
    ) {
        fun copy(): State =
            State(
                HashMap(rows),
                bank,
                marks.mapValuesTo(HashMap()) { HashSet(it.value) },
                numbers.mapValuesTo(HashMap()) { HashSet(it.value) },
            )

        fun newestFirst(): List<HistoryRecord> = rows.values.sortedWith(NEWEST_FIRST)

        @Suppress("LongMethod", "CyclomaticComplexMethod")
        fun restore(
            cap: Int,
            history: Sequence<HistoryRecord>,
            readMarks: Sequence<ReadMarkGroup>,
            importedNumbers: Sequence<ImportedNumbers>,
            bankedMs: Long,
            onProgress: (Int) -> Unit,
            isActive: () -> Boolean,
        ): HistoryMerge {
            var done = 0
            var reported = 0

            fun check() {
                if (!isActive()) throw CancellationException("The history backup was cancelled.")
                if (done != reported) {
                    reported = done
                    onProgress(done)
                }
            }

            fun step() {
                done++
                if (done % HistoryBackup.CHECKPOINT == 0) check()
            }
            check()
            if (bankedMs > bank) bank = bankedMs
            val local = rows.keys.toSet()
            // Per key only the file brought: its records as [added, replaced, kept], so a dropped key takes them all back.
            val fates = HashMap<Key, IntArray>()
            var added = 0
            var updated = 0
            var unchanged = 0
            var unreadable = 0
            for (record in history) {
                step()
                if (record.chapterId == BackupHistory.NO_CHAPTER_ID) {
                    unreadable++
                    continue
                }
                val key = Key(record.series, record.chapterId)
                val have = rows[key]
                when {
                    have == null -> {
                        rows[key] =
                            record.copy(
                                progressFraction = record.progressFraction.asFraction(),
                                timeReadMs = record.timeReadMs.coerceAtLeast(0L),
                                contentRating = null,
                            )
                        fates[key] = IntArray(2)
                        added++
                    }

                    record.timestampEpochMillis > have.timestampEpochMillis -> {
                        rows[key] =
                            have.copy(
                                sourceLabel = record.sourceLabel,
                                title = record.title,
                                chapterLabel = record.chapterLabel,
                                chapterNumber = record.chapterNumber,
                                progressFraction = record.progressFraction.asFraction(),
                                timeReadMs = maxOf(have.timeReadMs, record.timeReadMs.coerceAtLeast(0L)),
                                isNovel = record.isNovel,
                                timestampEpochMillis = record.timestampEpochMillis,
                                updatedAtEpochMillis = record.updatedAtEpochMillis,
                            )
                        fates[key]?.let { it[0]++ }
                        updated++
                    }

                    else -> {
                        fates[key]?.let { it[1]++ }
                        unchanged++
                    }
                }
            }
            var droppedKeys = 0
            var droppedReplaces = 0
            var droppedKeeps = 0
            var banked = 0L
            for (row in newestFirst().drop(cap)) {
                val key = row.keyOf()
                if (key in local) {
                    banked += row.timeReadMs
                } else {
                    droppedKeys++
                    droppedReplaces += fates.getValue(key)[0]
                    droppedKeeps += fates.getValue(key)[1]
                }
                rows.remove(key)
            }
            bank += banked
            var marksAdded = 0
            var marksUnchanged = 0
            for (group in readMarks) {
                val blank = group.series.sourceId.isEmpty() || group.series.mangaId.isEmpty()
                if (blank) {
                    unreadable += group.chapterIds.size
                    continue
                }
                for (id in group.chapterIds) {
                    step()
                    when {
                        id.isEmpty() -> unreadable++
                        marks.getOrPut(group.series) { HashSet() }.add(id) -> marksAdded++
                        else -> marksUnchanged++
                    }
                }
            }
            var numbersAdded = 0
            var numbersUnchanged = 0
            for (group in importedNumbers) {
                val blank = group.series.sourceId.isEmpty() || group.series.mangaId.isEmpty()
                if (blank) {
                    unreadable += group.numberKeys.size
                    continue
                }
                for (key in group.numberKeys) {
                    step()
                    if (numbers.getOrPut(group.series) { HashSet() }.add(key)) numbersAdded++ else numbersUnchanged++
                }
            }
            check()
            return HistoryMerge(
                historyAdded = added - droppedKeys,
                historyUpdated = updated - droppedReplaces,
                historyUnchanged = unchanged - droppedKeeps,
                historyDropped = droppedKeys + droppedReplaces + droppedKeeps,
                readMarksAdded = marksAdded,
                readMarksUnchanged = marksUnchanged,
                numbersAdded = numbersAdded,
                numbersUnchanged = numbersUnchanged,
                unreadable = unreadable,
            )
        }
    }

    private companion object {
        val NEWEST_FIRST: Comparator<HistoryRecord> =
            compareByDescending<HistoryRecord> { it.timestampEpochMillis }
                .thenBy { it.series.sourceId }
                .thenBy { it.series.mangaId }
                .thenBy { it.chapterId }

        val BY_TITLE: Comparator<Map.Entry<SeriesRef, *>> =
            compareBy<Map.Entry<SeriesRef, *>> { it.key.sourceId }.thenBy { it.key.mangaId }
    }
}

private fun Double.asFraction(): Double = if (isNaN()) 0.0 else coerceIn(0.0, 1.0)

private data class Key(
    val series: SeriesRef,
    val chapterId: String,
)

private fun HistoryRecord.keyOf(): Key = Key(series, chapterId)
