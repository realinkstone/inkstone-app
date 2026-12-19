package moe.boundless.feature.search.fanout

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.runtime.SourceRuntime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The most searches in flight at once. Every one is a script engine to load and a network request. */
internal const val MAX_SEARCHES_IN_FLIGHT: Int = 4

/** How long one source may take to answer before it fails and frees its slot. */
internal val SOURCE_ANSWER_TIMEOUT: Duration = 20.seconds

/** What one source made of the query. */
internal sealed interface SourceAnswer {
    val source: InstalledSource

    /** The source answered. [titles] are its results as it ranked them, before any matching or content rule. */
    data class Results(
        override val source: InstalledSource,
        val titles: List<SourceManga>,
    ) : SourceAnswer

    /** The source did not answer. [message] is safe to show as written. */
    data class Failure(
        override val source: InstalledSource,
        val message: String,
    ) : SourceAnswer
}

/**
 * One query asked of a list of sources (design section 5.6): at most [MAX_SEARCHES_IN_FLIGHT] searches at a time, taken in the
 * order given. A source whose rate lane is paused is passed over for now and taken when its pause ends, so the others go first;
 * when only paused ones remain the run waits for the earliest end. A paced source takes a slot like any other, because its own
 * lane spaces its requests. A source that does not answer within [timeout] fails and frees its slot. Each answer is handed on
 * the moment it lands.
 *
 * It never throws: a failure is a [SourceAnswer.Failure]. Cancelling the run stops it, and an answer that lands after that is
 * dropped. It uses no dispatcher of its own, so [run] works wherever it is called.
 */
internal class SearchFanOut(
    private val runtime: SourceRuntime,
    private val lanes: RateLaneStatuses,
    private val clock: Clock,
    private val timeout: Duration = SOURCE_ANSWER_TIMEOUT,
    private val catalog: CatalogStore? = null,
) {
    /** Asks every one of [sources] for [query] and calls [onAnswer] once for each, as it lands. Returns when all have answered. */
    suspend fun run(
        sources: List<InstalledSource>,
        query: String,
        onAnswer: (SourceAnswer) -> Unit,
    ) {
        if (sources.isEmpty()) return
        val queue = SourceQueue(sources, lanes, clock)
        coroutineScope {
            repeat(minOf(MAX_SEARCHES_IN_FLIGHT, sources.size)) {
                launch { worker(queue, query, onAnswer) }
            }
        }
    }

    private suspend fun worker(
        queue: SourceQueue,
        query: String,
        onAnswer: (SourceAnswer) -> Unit,
    ) {
        while (true) {
            val source = queue.next() ?: return
            val answer = ask(source, query)
            // A call that ignored the cancellation must not deliver into a run that was replaced.
            currentCoroutineContext().ensureActive()
            onAnswer(answer)
        }
    }

    private suspend fun ask(
        source: InstalledSource,
        query: String,
    ): SourceAnswer =
        try {
            when (val outcome = withTimeoutOrNull(timeout) { search(source.id, query) }) {
                null -> {
                    SourceAnswer.Failure(source, "Did not answer within ${timeout.inWholeSeconds} seconds.")
                }

                is Outcome.Success -> {
                    // Search results feed the merged catalogue too, so a title found once shows its other sources later.
                    // A catalogue that cannot be written to does not turn the answer into a failure.
                    try {
                        catalog?.record(source.id, outcome.value.results, source.medium)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (
                        @Suppress("TooGenericExceptionCaught") ignored: Exception,
                    ) {
                    }
                    SourceAnswer.Results(source, outcome.value.results)
                }

                is Outcome.Failure -> {
                    SourceAnswer.Failure(source, outcome.error.message)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            // The client contract is outcomes only. This keeps one misbehaving source from ending the whole search.
            SourceAnswer.Failure(source, "The source could not be searched.")
        }

    private suspend fun search(
        sourceId: String,
        query: String,
    ): Outcome<SourceSearchPage> =
        when (val loaded = runtime.clientFor(sourceId)) {
            is Outcome.Failure -> loaded
            is Outcome.Success -> loaded.value.search(SourceSearchQuery(title = query))
        }
}

/** The sources still to ask, in order. Hands out the first one whose lane is not paused. */
private class SourceQueue(
    sources: List<InstalledSource>,
    private val lanes: RateLaneStatuses,
    private val clock: Clock,
) {
    private val waiting = ArrayList(sources)
    private val lock = Mutex()

    /** The next source to ask, or null when none is left. While only paused ones remain it waits for the earliest pause to end. */
    suspend fun next(): InstalledSource? {
        while (true) {
            when (val step = lock.withLock { takeReady() }) {
                is Taken -> return step.source
                Empty -> return null
                is PausedFor -> delay(step.duration)
            }
        }
    }

    private fun takeReady(): Step {
        if (waiting.isEmpty()) return Empty
        val now = clock.now()
        var earliest: Duration? = null
        for (index in waiting.indices) {
            val until = lanes.statusOf(waiting[index].id).pausedUntil
            if (until == null || until <= now) return Taken(waiting.removeAt(index))
            val remaining = until - now
            if (earliest == null || remaining < earliest) earliest = remaining
        }
        return PausedFor(checkNotNull(earliest))
    }
}

private sealed interface Step

private data class Taken(
    val source: InstalledSource,
) : Step

private data object Empty : Step

private data class PausedFor(
    val duration: Duration,
) : Step
