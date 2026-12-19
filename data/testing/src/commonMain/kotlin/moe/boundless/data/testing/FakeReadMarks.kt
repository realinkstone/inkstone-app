package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.ReadState

/**
 * A [ReadMarks] a test sets per series with [set], and that also keeps its own marks: a write adds to or removes from the
 * read ids of the state, the resume anchor and in progress map staying as the test set them. A series it was not told about
 * has read nothing. Every write call is recorded in [calls], in order.
 */
public class FakeReadMarks : ReadMarks {
    private val states = MutableStateFlow<Map<SeriesRef, ReadState>>(emptyMap())

    /** What was asked of the writes, in order, as short text: `read ext:m1 c1,c2`, `unread ...`, `unreadAll ...`, `prune ...`. */
    public val calls: MutableList<String> = mutableListOf()

    /** When set, every write fails with this error and changes nothing. */
    public var failWith: moe.boundless.core.common.AppError? = null

    /** Sets what [series] has read. */
    public fun set(
        series: SeriesRef,
        state: ReadState,
    ) {
        states.value = states.value + (series to state)
    }

    override fun observe(series: SeriesRef): Flow<ReadState> = states.map { it[series] ?: ReadState.None }

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ): Outcome<Int> {
        calls += "read ${series.sourceId}:${series.mangaId} ${chapterIds.joinToString(",")}"
        failWith?.let { return Outcome.Failure(it) }
        val before = current(series)
        val added = chapterIds.toSet() - before.readChapterIds
        set(series, before.copy(readChapterIds = before.readChapterIds + added))
        return Outcome.Success(added.size)
    }

    override suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ): Outcome<Int> {
        calls += "unread ${series.sourceId}:${series.mangaId} ${chapterIds.joinToString(",")}"
        failWith?.let { return Outcome.Failure(it) }
        val before = current(series)
        val removed = chapterIds.toSet() intersect before.readChapterIds
        set(series, before.copy(readChapterIds = before.readChapterIds - removed))
        return Outcome.Success(removed.size)
    }

    override suspend fun markAllUnread(series: Collection<SeriesRef>): Outcome<Int> {
        calls += "unreadAll ${series.joinToString(",") { "${it.sourceId}:${it.mangaId}" }}"
        failWith?.let { return Outcome.Failure(it) }
        var removed = 0
        for (one in series) {
            val before = current(one)
            removed += before.readChapterIds.size
            set(one, before.copy(readChapterIds = emptySet()))
        }
        return Outcome.Success(removed)
    }

    override suspend fun prune(
        series: SeriesRef,
        liveChapterIds: Set<String>,
    ): Outcome<Int> {
        calls += "prune ${series.sourceId}:${series.mangaId}"
        failWith?.let { return Outcome.Failure(it) }
        if (liveChapterIds.isEmpty()) return Outcome.Success(0)
        val before = current(series)
        val kept = before.readChapterIds intersect liveChapterIds
        set(series, before.copy(readChapterIds = kept))
        return Outcome.Success(before.readChapterIds.size - kept.size)
    }

    private fun current(series: SeriesRef): ReadState = states.value[series] ?: ReadState.None
}
