package moe.boundless.data.library.sql

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import migrations.ReadingHistoryEntity
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ResumeResolver
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.ReadState
import moe.boundless.data.library.RemoteMark
import kotlin.math.round
import kotlin.time.Clock

/**
 * [ReadMarks] over the `readChapterEntity` table: one row per finished chapter, so marking one chapter writes one row and
 * reading a series is a range scan of its primary key, whatever the size of the library (design section 8). The state of a
 * series joins the marks with the history rows of the same series, which are few.
 */
internal class SqlReadMarks(
    private val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val stats: SeriesStats = SeriesStats(database),
) : ReadMarks {
    private val marks = database.readChapterEntityQueries
    private val history = database.readingHistoryEntityQueries
    private val announced = MutableSharedFlow<ReadMarkChange>(extraBufferCapacity = ANNOUNCE_BUFFER)

    override val changes: Flow<ReadMarkChange> = announced.asSharedFlow()

    override fun observe(series: SeriesRef): Flow<ReadState> {
        val ids = marks.selectIdsForSeries(series.sourceId, series.mangaId).asFlow().mapToList(dispatchers.io)
        val opened = history.selectForSeries(series.sourceId, series.mangaId).asFlow().mapToList(dispatchers.io)
        return combine(ids, opened) { read, rows -> readStateOf(read.toSet(), rows) }.distinctUntilChanged()
    }

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ): Outcome<Int> =
        write {
            val readAt = if (origin == ReadOrigin.Backfill) 0L else clock.now().toEpochMilliseconds()
            val before = count(series)
            for (id in chapterIds.distinct()) marks.insertRead(series.sourceId, series.mangaId, id, readAt)
            val added = (count(series) - before).toInt()
            if (added != 0) stats.refresh(series)
            added
        }.also { done ->
            if (origin != ReadOrigin.Backfill && done is Outcome.Success && chapterIds.isNotEmpty()) {
                announced.tryEmit(
                    ReadMarkChange(series, chapterIds.distinct(), read = true, atEpochMillis = clock.now().toEpochMilliseconds()),
                )
            }
        }

    override suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ): Outcome<Int> =
        write {
            val before = count(series)
            val was = chapterIds.distinct().filter { marks.isRead(series.sourceId, series.mangaId, it).executeAsOne() > 0L }
            for (id in chapterIds.distinct()) marks.deleteOne(series.sourceId, series.mangaId, id)
            val removed = (before - count(series)).toInt()
            if (removed != 0) stats.refresh(series)
            removed to was
        }.let { done ->
            when (done) {
                is Outcome.Failure -> {
                    done
                }

                is Outcome.Success -> {
                    val (removed, was) = done.value
                    if (was.isNotEmpty()) {
                        announced.tryEmit(
                            ReadMarkChange(series, was, read = false, atEpochMillis = clock.now().toEpochMilliseconds()),
                        )
                    }
                    Outcome.Success(removed)
                }
            }
        }

    override suspend fun markAllUnread(series: Collection<SeriesRef>): Outcome<Int> =
        write {
            var removed = 0
            val undone = ArrayList<ReadMarkChange>()
            val at = clock.now().toEpochMilliseconds()
            for (one in series.distinct()) {
                val before = count(one)
                if (before == 0L) continue
                val ids = marks.selectIdsForSeries(one.sourceId, one.mangaId).executeAsList()
                marks.deleteForSeries(one.sourceId, one.mangaId)
                stats.refresh(one)
                removed += before.toInt()
                undone += ReadMarkChange(one, ids, read = false, atEpochMillis = at)
            }
            removed to undone
        }.let { done ->
            when (done) {
                is Outcome.Failure -> {
                    done
                }

                is Outcome.Success -> {
                    val (removed, undone) = done.value
                    for (change in undone) announced.tryEmit(change)
                    Outcome.Success(removed)
                }
            }
        }

    override suspend fun applyRemote(
        series: SeriesRef,
        marks: List<RemoteMark>,
    ): Outcome<Int> =
        write {
            var changed = 0
            for (mark in marks) {
                val localAt = this.marks.selectReadAt(series.sourceId, series.mangaId, mark.chapterId).executeAsOneOrNull()
                when {
                    mark.read && localAt == null -> {
                        this.marks.insertRead(series.sourceId, series.mangaId, mark.chapterId, 0L)
                        changed++
                    }

                    !mark.read && localAt != null && localAt < mark.atEpochMillis -> {
                        this.marks.deleteOne(series.sourceId, series.mangaId, mark.chapterId)
                        changed++
                    }
                }
            }
            if (changed != 0) stats.refresh(series)
            changed
        }

    override suspend fun prune(
        series: SeriesRef,
        liveChapterIds: Set<String>,
    ): Outcome<Int> {
        if (liveChapterIds.isEmpty()) return Outcome.Success(0)
        return write {
            val gone = marks.selectIdsForSeries(series.sourceId, series.mangaId).executeAsList().filter { it !in liveChapterIds }
            for (id in gone) marks.deleteOne(series.sourceId, series.mangaId, id)
            if (gone.isNotEmpty()) stats.refresh(series)
            gone.size
        }
    }

    private fun count(series: SeriesRef): Long = marks.countForSeries(series.sourceId, series.mangaId).executeAsOne()

    private suspend fun <T> write(block: () -> T): Outcome<T> =
        withContext(dispatchers.io) {
            storage { database.transactionWithResult { block() } }
        }
}

/** The state of a series from its read ids and its history rows (newest first). */
internal fun readStateOf(
    read: Set<String>,
    rows: List<ReadingHistoryEntity>,
): ReadState {
    if (read.isEmpty() && rows.isEmpty()) return ReadState.None
    val anchor = furthest(rows)?.toAnchor()
    val inProgress = HashMap<String, Double>()
    for (row in rows) {
        if (row.chapterId in read) continue
        val fraction = row.progressFraction
        if (fraction > 0.0 && fraction < ResumeResolver.FINISHED_FRACTION) inProgress[row.chapterId] = percent(fraction)
    }
    return ReadState(readChapterIds = read, resumeChapterId = anchor?.chapterId, anchor = anchor, inProgress = inProgress)
}

/**
 * The row Continue resumes from: the highest chapter number, the newest of equals, a row with no number only when none has
 * one. The same order as the SQL of `selectFurthestForSeries`, which a test holds this to.
 */
internal fun furthest(rows: List<ReadingHistoryEntity>): ReadingHistoryEntity? {
    var best: ReadingHistoryEntity? = null
    for (row in rows) {
        val current = best
        best =
            when {
                current == null -> row
                beats(row, current) -> row
                else -> current
            }
    }
    return best
}

private fun beats(
    row: ReadingHistoryEntity,
    current: ReadingHistoryEntity,
): Boolean {
    val a = row.chapterNumber
    val b = current.chapterNumber
    return when {
        a == null && b != null -> false
        a != null && b == null -> true
        a != null && b != null && a != b -> a > b
        row.timestampEpochMillis != current.timestampEpochMillis -> row.timestampEpochMillis > current.timestampEpochMillis
        else -> row.chapterId < current.chapterId
    }
}

private fun ReadingHistoryEntity.toAnchor(): ReadingAnchor =
    ReadingAnchor(
        chapterId = chapterId,
        chapterNumber = chapterNumber,
        chapterLabel = subtitle,
        chapterIndex = chapterIndex.toInt(),
        progressFraction = percent(progressFraction),
        timestampEpochMillis = timestampEpochMillis,
    )

private fun percent(fraction: Double): Double = round(fraction.coerceIn(0.0, 1.0) * PERCENT) / PERCENT

private const val PERCENT: Double = 100.0

/** How many announcements wait for a collector that is busy, before the oldest is dropped. */
private const val ANNOUNCE_BUFFER = 512
