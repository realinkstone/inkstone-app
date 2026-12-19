package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ReadingPosition
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.model.library.shouldRecordHistory
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.MemoryIncognitoSession
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.RecordResult

/**
 * The history in memory, behind both the read side ([ReadingHistory]) and the write side ([ReadingRecorder]) because they share
 * the rows. It keeps one row per chapter, newest first, trims to [cap] into a bank like the database, and applies the
 * incognito rule of [shouldRecordHistory].
 */
public class FakeReadingHistory(
    private val incognito: IncognitoSession = FakeIncognitoSession(),
    private val clock: () -> Long = { 1_000L },
    private val cap: Int = 3000,
    private val savedTitles: () -> Set<SeriesRef> = { emptySet() },
) : ReadingHistory,
    ReadingRecorder {
    private val rows = MutableStateFlow<List<HistoryRecord>>(emptyList())
    private val bank = MutableStateFlow(0L)

    /** When set, every write fails with this error and changes nothing. */
    public var failWith: AppError? = null

    /** Adds rows directly, as if they had been recorded. Newest first order is kept. */
    public fun seed(vararg records: HistoryRecord) {
        rows.value = (rows.value + records).sortedByDescending { it.timestampEpochMillis }
    }

    override val records: Flow<List<HistoryRecord>> = rows

    override val totalTimeReadMs: Flow<Long> = rows.map { list -> list.sumOf { it.timeReadMs } + bank.value }

    override fun observeAnchor(series: SeriesRef): Flow<ReadingAnchor?> = rows.map { anchorOf(it.filter { row -> row.series == series }) }

    override suspend fun anchorFor(series: SeriesRef): ReadingAnchor? = anchorOf(rows.value.filter { it.series == series })

    override suspend fun recordsFor(series: SeriesRef): List<HistoryRecord> = rows.value.filter { it.series == series }

    override suspend fun positionOf(chapter: ChapterRef): ReadingPosition? =
        rows.value
            .firstOrNull { it.series == chapter.series && it.chapterId == chapter.chapterId }
            ?.let { ReadingPosition(it.progressFraction, it.timeReadMs) }

    override suspend fun remove(record: HistoryRecord): Outcome<HistoryRemoval> =
        removeWhere {
            it.series == record.series &&
                it.chapterId == record.chapterId
        }

    override suspend fun removeTitle(series: SeriesRef): Outcome<HistoryRemoval> = removeWhere { it.series == series }

    override suspend fun clear(
        range: HistoryClearRange,
        nowEpochMillis: Long,
        startOfTodayEpochMillis: Long,
    ): Outcome<HistoryRemoval> {
        failWith?.let { return Outcome.Failure(it) }
        return when (range) {
            HistoryClearRange.Last2Hours -> {
                removeWhere { it.timestampEpochMillis >= nowEpochMillis - TWO_HOURS }
            }

            HistoryClearRange.Today -> {
                removeWhere { it.timestampEpochMillis >= startOfTodayEpochMillis }
            }

            HistoryClearRange.NotInLibrary -> {
                removeWhere { it.series !in savedTitles() }
            }

            HistoryClearRange.Everything -> {
                val zeroed = bank.value
                val removed = rows.value
                rows.value = emptyList()
                bank.value = 0L
                Outcome.Success(HistoryRemoval(removed, bankedTimeMs = 0L, zeroedBankMs = zeroed))
            }
        }
    }

    override suspend fun restore(removal: HistoryRemoval): Outcome<Int> {
        failWith?.let { return Outcome.Failure(it) }
        val now = clock()
        val known = rows.value.map { it.series to it.chapterId }.toSet()
        val back = removal.records.filter { (it.series to it.chapterId) !in known }.map { it.copy(updatedAtEpochMillis = now) }
        rows.value = (rows.value + back).sortedByDescending { it.timestampEpochMillis }
        bank.value = bank.value - removal.bankedTimeMs + removal.zeroedBankMs
        return Outcome.Success(back.size)
    }

    override suspend fun record(session: ReadingSession): Outcome<RecordResult> {
        failWith?.let { return Outcome.Failure(it) }
        if (!shouldRecordHistory(incognito.active.value, session.sourceAlwaysIncognito)) return Outcome.Success(RecordResult.Incognito)
        val now = clock()
        val previous = rows.value.firstOrNull { it.series == session.series && it.chapterId == session.chapterId }
        val row =
            HistoryRecord(
                series = session.series,
                chapterId = session.chapterId,
                sourceLabel = session.sourceLabel,
                title = session.title,
                chapterLabel = session.chapterLabel,
                chapterIndex = session.chapterIndex,
                chapterNumber = session.chapterNumber,
                progressFraction = session.progressFraction,
                timeReadMs = previous?.timeReadMs ?: 0L,
                isNovel = session.isNovel,
                timestampEpochMillis = now,
                updatedAtEpochMillis = now,
                coverUrl = session.coverUrl,
                contentRating = session.contentRating,
            )
        val all = (listOf(row) + rows.value.filterNot { it === previous }).sortedByDescending { it.timestampEpochMillis }
        val kept = all.take(cap)
        bank.value = bank.value + all.drop(cap).sumOf { it.timeReadMs }
        rows.value = kept
        return Outcome.Success(RecordResult.Recorded)
    }

    override suspend fun addReadingTime(
        chapter: ChapterRef,
        deltaMs: Long,
        sourceAlwaysIncognito: Boolean,
    ): Outcome<Long?> {
        failWith?.let { return Outcome.Failure(it) }
        if (deltaMs <= 0L || !shouldRecordHistory(incognito.active.value, sourceAlwaysIncognito)) return Outcome.Success(null)
        val row =
            rows.value.firstOrNull { it.series == chapter.series && it.chapterId == chapter.chapterId } ?: return Outcome.Success(null)
        val updated = row.copy(timeReadMs = row.timeReadMs + deltaMs)
        rows.value = rows.value.map { if (it === row) updated else it }
        return Outcome.Success(updated.timeReadMs)
    }

    private fun removeWhere(test: (HistoryRecord) -> Boolean): Outcome<HistoryRemoval> {
        failWith?.let { return Outcome.Failure(it) }
        val removed = rows.value.filter(test)
        if (removed.isEmpty()) return Outcome.Success(HistoryRemoval(emptyList(), 0L))
        rows.value = rows.value.filterNot(test)
        val banked = removed.sumOf { it.timeReadMs }
        bank.value = bank.value + banked
        return Outcome.Success(HistoryRemoval(removed, bankedTimeMs = banked))
    }

    /** The furthest row: highest chapter number, the newest of equals, a row with no number only when none has one. */
    private fun anchorOf(list: List<HistoryRecord>): ReadingAnchor? {
        val best =
            list.minWithOrNull(
                compareBy<HistoryRecord> { it.chapterNumber == null }
                    .thenByDescending { it.chapterNumber ?: 0.0 }
                    .thenByDescending { it.timestampEpochMillis }
                    .thenBy { it.chapterId },
            ) ?: return null
        return ReadingAnchor(
            chapterId = best.chapterId,
            chapterNumber = best.chapterNumber,
            chapterLabel = best.chapterLabel,
            chapterIndex = best.chapterIndex,
            progressFraction = best.progressFraction,
            timestampEpochMillis = best.timestampEpochMillis,
        )
    }

    private companion object {
        const val TWO_HOURS: Long = 2L * 60L * 60L * 1000L
    }
}

/** An [IncognitoSession] a test flips: the in memory session, switched on at the start when [initial] says so. */
public class FakeIncognitoSession(
    initial: Boolean = false,
    private val session: MemoryIncognitoSession = MemoryIncognitoSession(),
) : IncognitoSession by session {
    init {
        if (initial) session.set(true)
    }
}
