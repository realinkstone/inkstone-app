package moe.boundless.data.testing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.TrackerNames
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.data.library.backup.history.TrackingLinks
import moe.boundless.data.library.backup.history.TrackingMerge

/**
 * The tracker links in memory, following the same rules as the SQL port (backup design 6.3), so a feature test can restore and
 * export without a database. A merge works on a copy and keeps it only when it ends. The contract test of `data/library` runs
 * against this and against the real thing.
 */
public class FakeTrackingLinks : TrackingLinks {
    private val state = MutableStateFlow<Map<Key, TrackingLink>>(emptyMap())

    /** When set, every call fails with this error (an export ends with it) and changes nothing. */
    public var failWith: AppError? = null

    /** The links now, in key order. */
    public val links: List<TrackingLink> get() = sorted(state.value)

    /** Puts links straight into the state, as if they had been restored there. */
    public fun seed(vararg links: TrackingLink) {
        state.value = state.value + links.associateBy { it.keyOf() }
    }

    override fun observe(): Flow<List<TrackingLink>> = state.map(::sorted)

    override suspend fun forTitle(series: SeriesRef): Outcome<List<TrackingLink>> =
        failWith?.let { Outcome.Failure(it) } ?: Outcome.Success(links.filter { it.series == series })

    override suspend fun linkedTitles(): Outcome<Set<SeriesRef>> =
        failWith?.let { Outcome.Failure(it) } ?: Outcome.Success(links.mapTo(HashSet()) { it.series })

    override suspend fun count(): Int = if (failWith != null) 0 else state.value.size

    override fun export(): Flow<Outcome<List<TrackingLink>>> =
        flow {
            failWith?.let {
                emit(Outcome.Failure(it))
                return@flow
            }
            for (page in links.chunked(TrackingLinks.PAGE_SIZE)) emit(Outcome.Success(page))
        }

    override suspend fun preview(links: Sequence<TrackingLink>): Outcome<SectionPreview> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        return Outcome.Success(restore(state.value, links, {}) { job?.isActive != false }.second.asPreview())
    }

    override suspend fun merge(
        links: Sequence<TrackingLink>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<TrackingMerge> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        val (next, merge) = restore(state.value, links, onProgress) { job?.isActive != false && isActive() }
        state.value = next
        return Outcome.Success(merge)
    }

    private fun restore(
        start: Map<Key, TrackingLink>,
        file: Sequence<TrackingLink>,
        onProgress: (Int) -> Unit,
        isActive: () -> Boolean,
    ): Pair<Map<Key, TrackingLink>, TrackingMerge> {
        var done = 0
        var reported = 0

        fun check() {
            if (!isActive()) throw CancellationException("The tracker link backup was cancelled.")
            if (done != reported) {
                reported = done
                onProgress(done)
            }
        }
        check()
        val next = HashMap(start)
        var added = 0
        var kept = 0
        var unreadable = 0
        for (link in file) {
            done++
            if (done % TrackingLinks.CHECKPOINT == 0) check()
            val readable =
                link.series.sourceId.isNotEmpty() &&
                    link.series.mangaId.isNotEmpty() &&
                    link.trackerMediaId.isNotEmpty() &&
                    TrackerNames.isKnown(link.tracker)
            when {
                !readable -> {
                    unreadable++
                }

                link.keyOf() in next -> {
                    kept++
                }

                else -> {
                    next[link.keyOf()] = link
                    added++
                }
            }
        }
        check()
        return next to TrackingMerge(added = added, kept = kept, unreadable = unreadable)
    }

    private fun sorted(map: Map<Key, TrackingLink>): List<TrackingLink> =
        map.values.sortedWith(
            compareBy({
                it.series.sourceId
            }, { it.series.mangaId }, { it.tracker }),
        )

    private data class Key(
        val series: SeriesRef,
        val tracker: String,
    )

    private fun TrackingLink.keyOf(): Key = Key(series, tracker)
}
