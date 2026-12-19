package moe.boundless.data.testing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.data.reader.backup.NovelMarkRecord
import moe.boundless.data.reader.backup.NovelMarksBackup
import moe.boundless.data.reader.backup.NovelMarksMerge

/**
 * The novel marks in memory, following the same rules as the SQL port (backup design 6.3), so a feature test can restore and
 * export without a database. A merge works on a copy and keeps it only when it ends. The contract test of `data/reader` runs
 * against this and against the real thing.
 */
public class FakeNovelMarksBackup : NovelMarksBackup {
    private var state: Map<String, NovelMarkRecord> = emptyMap()

    /** When set, every call fails with this error and changes nothing. */
    public var failWith: AppError? = null

    /** The marks now, in key order. */
    public val marks: List<NovelMarkRecord> get() = sorted(state)

    /** Puts marks straight into the state, as if they had been restored there. */
    public fun seed(vararg records: NovelMarkRecord) {
        state = state + records.associateBy { it.mark.id }
    }

    override suspend fun count(): Int = if (failWith != null) 0 else state.size

    override suspend fun export(): Outcome<Sequence<NovelMarkRecord>> =
        failWith?.let { Outcome.Failure(it) } ?: Outcome.Success(marks.asSequence())

    override suspend fun preview(marks: Sequence<NovelMarkRecord>): Outcome<SectionPreview> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        return Outcome.Success(restore(state, marks, {}) { job?.isActive != false }.second.asPreview())
    }

    override suspend fun merge(
        marks: Sequence<NovelMarkRecord>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<NovelMarksMerge> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        val (next, merge) = restore(state, marks, onProgress) { job?.isActive != false && isActive() }
        state = next
        return Outcome.Success(merge)
    }

    private fun restore(
        start: Map<String, NovelMarkRecord>,
        file: Sequence<NovelMarkRecord>,
        onProgress: (Int) -> Unit,
        isActive: () -> Boolean,
    ): Pair<Map<String, NovelMarkRecord>, NovelMarksMerge> {
        var done = 0
        var reported = 0

        fun check() {
            if (!isActive()) throw CancellationException("The note and highlight backup was cancelled.")
            if (done != reported) {
                reported = done
                onProgress(done)
            }
        }
        check()
        val next = HashMap(start)
        val handled = HashSet<String>()
        val inTitle = HashMap<SeriesRef, Int>()
        var added = 0
        var updated = 0
        var kept = 0
        var unreadable = 0
        for (record in file) {
            done++
            if (done % NovelMarksBackup.CHECKPOINT == 0) check()
            val mark = fitted(record.mark)
            val local = next[mark.id]
            when {
                record.series.sourceId.isEmpty() || record.series.mangaId.isEmpty() || mark.id.isEmpty() -> {
                    unreadable++
                }

                !handled.add(mark.id) -> {
                    kept++
                }

                local == null -> {
                    val count = inTitle.getOrPut(record.series) { next.values.count { it.series == record.series } }
                    if (count >= NovelMark.MAX_PER_TITLE) {
                        unreadable++
                    } else {
                        inTitle[record.series] = count + 1
                        next[mark.id] = NovelMarkRecord(record.series, mark)
                        added++
                    }
                }

                mark.updatedAtEpochMillis > local.mark.updatedAtEpochMillis -> {
                    next[mark.id] = NovelMarkRecord(local.series, mark)
                    updated++
                }

                else -> {
                    kept++
                }
            }
        }
        check()
        return next to NovelMarksMerge(added = added, updated = updated, kept = kept, unreadable = unreadable)
    }

    private fun fitted(mark: NovelMark): NovelMark =
        mark.copy(
            occurrence = mark.occurrence.coerceAtLeast(0),
            paragraph = mark.paragraph.coerceAtLeast(0),
            progress = if (mark.progress.isNaN()) 0.0 else mark.progress.coerceIn(0.0, 1.0),
            note = mark.note.take(NovelMark.NOTE_MAX),
        )

    private fun sorted(map: Map<String, NovelMarkRecord>): List<NovelMarkRecord> =
        map.values.sortedWith(
            compareBy({
                it.series.sourceId
            }, { it.series.mangaId }, { it.mark.id }),
        )
}
