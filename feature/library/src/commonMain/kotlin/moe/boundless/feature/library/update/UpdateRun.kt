package moe.boundless.feature.library.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.UpdateCandidate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * One check, from the first title asked to the last result applied. A single coordinator owns every counter, every lane and
 * the pending batch; the titles run as child coroutines that report back through a channel, so no state is shared between
 * threads. A title is asked in a child, its answer is turned into a [ChapterObservation] there (the cadence estimate is the
 * one costly part) and only that crosses back, so the run holds the batch and not the chapter lists.
 */
internal class UpdateRun(
    private val services: UpdateServices,
    private val request: LibraryUpdateRequest,
    private val settings: LibraryUpdateSettings,
    private val plan: UpdatePlan,
    private val sources: Map<String, InstalledSource>,
    private val content: ContentRules,
    private val startedAt: Instant,
    private val progress: MutableStateFlow<LibraryUpdateProgress>,
) {
    private sealed interface Event

    /** The engine of a source loaded, so its lane may fill up to its cap. */
    private class ClientReady(
        val lane: UpdateLane,
    ) : Event

    private class TitleSettled(
        val lane: UpdateLane,
        val title: UpdateCandidate,
        val answer: TitleAnswer,
        val elapsedMs: Long,
    ) : Event

    private class FlushDue(
        val generation: Int,
    ) : Event

    private class Wake(
        val at: Instant,
    ) : Event

    private val limits = services.limits
    private val fetcher = TitleFetcher(services)
    private val reporter = UpdateReporter(services, request, settings, plan, sources, content, startedAt)
    private val lanes = plan.lanes
    private val events = Channel<Event>(Channel.UNLIMITED)
    private val pending = PendingBatch()
    private val arrivals = ArrayList<NewChapterArrival>()

    // The titles put back after a throttle reply, so each is asked again once and no more.
    private val askedAgain = HashSet<SeriesRef>()
    private val deadline: Instant? = request.budget?.let { startedAt + it }
    private lateinit var scope: CoroutineScope

    // The lanes being worked on, at most [UpdateLimits.openCap]: a source outside it costs no engine until it is let in.
    private val open = ArrayList<UpdateLane>()
    private var current: UpdateLane? = null
    private var openCursor = 0
    private var active = 0
    private var settled = 0
    private var attempted = 0
    private var failed = 0
    private var updated = 0
    private var unreachable = 0
    private var flushGeneration = 0
    private var flushTimer: Job? = null
    private var wakeTimer: Job? = null
    private var wakeAt: Instant? = null

    /**
     * Runs the check to its end. Cancelling the caller stops it between titles and applies what was staged, and then a status
     * and a report are not made: the check did not finish.
     */
    suspend fun execute(): LibraryUpdateReport {
        var finished = false
        try {
            coroutineScope {
                scope = this
                publish()
                pump()
                while (!isFinished()) {
                    handle(events.receive())
                    pump()
                }
                flushTimer?.cancel()
                wakeTimer?.cancel()
                flush()
            }
            finished = true
        } finally {
            withContext(NonCancellable) {
                flush()
                // The flush moved the known counts, so the report that would carry these arrivals is never made: they go out here.
                if (!finished) withTimeoutOrNull(15.seconds) { services.tellNewChapters(arrivals.toList()) }
            }
        }
        return reporter.finish(lanes, UpdateTotals(attempted, failed, updated, unreachable, arrivals))
    }

    private fun isFinished(): Boolean = active == 0 && (isDeadlineReached(services.clock.now()) || lanes.none { it.hasQueued })

    private fun isDeadlineReached(now: Instant): Boolean = deadline != null && now >= deadline

    private suspend fun handle(event: Event) {
        when (event) {
            is ClientReady -> event.lane.loaded = true
            is TitleSettled -> settle(event)
            is FlushDue -> if (event.generation == flushGeneration) flush()
            is Wake -> if (event.at == wakeAt) wakeAt = null
        }
    }

    // Starts every title a free slot allows, then makes sure the check wakes up for a lane that is waiting on a pause.
    private fun pump() {
        val now = services.clock.now()
        // A check with a deadline already ends its wait there; one without would wait as long as a source asks.
        if (deadline == null) leaveOutSlowPauses(now)
        val stopped = isDeadlineReached(now)
        while (!stopped && active < limits.globalCap) {
            val lane = nextLane(now) ?: break
            start(lane)
        }
        if (!stopped) scheduleWake(now)
    }

    // A source rate limited for longer than the check is willing to wait (a 429 with a long retry) is left out of this check, counted
    // as unreachable, so the progress finishes at once instead of sitting on its last few titles; the next check asks it again.
    private fun leaveOutSlowPauses(now: Instant) {
        for (lane in lanes) {
            if (!lane.hasQueued || lane.tripped) continue
            val until = services.lanes.statusOf(lane.sourceId).pausedUntil ?: continue
            if (until - now > limits.maxPauseWait) trip(lane)
        }
    }

    // Round robin from the lane after the last one served, inside the open lanes only: a slow source cannot hold the others up, and
    // a lane stays open until it has drained, so its titles run on the engine it already holds.
    private fun nextLane(now: Instant): UpdateLane? {
        refillOpen(now)
        if (open.isEmpty()) return null
        val from = current?.let { open.indexOf(it) + 1 } ?: 0
        for (step in open.indices) {
            val lane = open[(from + step) % open.size]
            if (!lane.hasQueued || lane.active >= capOf(lane)) continue
            if (isPaused(lane, now)) continue
            current = lane
            return lane
        }
        return null
    }

    // A lane leaves the open set when it has drained and its last titles are back, or when it tripped, and a paused one when another
    // source is waiting for its place; the free places go to the next lanes in the order of the plan that are not paused.
    private fun refillOpen(now: Instant) {
        open.removeAll { (!it.hasQueued && it.active == 0) || it.tripped }
        val cap = limits.openCap
        while (true) {
            val next = nextClosed(now) ?: return
            if (open.size >= cap) {
                val paused = open.firstOrNull { isPaused(it, now) } ?: return
                open.remove(paused)
            }
            open += next
        }
    }

    // The next lane in plan order, after the last one opened, that is outside the open set and could start a title now.
    private fun nextClosed(now: Instant): UpdateLane? {
        for (step in lanes.indices) {
            val index = (openCursor + step) % lanes.size
            val lane = lanes[index]
            if (lane in open || !lane.hasQueued || lane.tripped || isPaused(lane, now)) continue
            openCursor = (index + 1) % lanes.size
            return lane
        }
        return null
    }

    // One title until the engine is loaded (the first call loads it, and only then is its rate limit known), then one for a
    // source whose lane spaces its requests, else the per source cap.
    private fun capOf(lane: UpdateLane): Int =
        when {
            !lane.loaded -> 1
            services.lanes.statusOf(lane.sourceId).isPaced -> 1
            else -> limits.perSourceCap
        }

    private fun isPaused(
        lane: UpdateLane,
        now: Instant,
    ): Boolean =
        services.lanes
            .statusOf(lane.sourceId)
            .pausedUntil
            ?.let { it > now } == true

    private fun start(lane: UpdateLane) {
        val title = lane.take()
        lane.active++
        active++
        val announce = !lane.loaded
        scope.launch {
            val fetched = ask(lane, title, announce)
            events.send(TitleSettled(lane, title, fetched.answer, fetched.elapsedMs))
        }
    }

    // A title always settles, or the check would wait for it for ever. A cancellation that is not the run's own (this job is
    // still active) counts the title as failed; the run's own cancellation is rethrown.
    private suspend fun ask(
        lane: UpdateLane,
        title: UpdateCandidate,
        announce: Boolean,
    ): TitleFetch =
        try {
            fetcher.fetch(lane.sourceId, title.series, announce) { events.send(ClientReady(lane)) }
        } catch (stray: CancellationException) {
            currentCoroutineContext().ensureActive()
            TitleFetch(TitleAnswer.Failed, 0L)
        }

    // Wakes the coordinator when the earliest pause among the lanes that still have titles ends, or when the deadline comes
    // first, so a check whose every lane is paused waits for exactly that long and no longer.
    private fun scheduleWake(now: Instant) {
        var earliest: Instant? = null
        for (lane in lanes) {
            if (!lane.hasQueued || lane.tripped) continue
            val until = services.lanes.statusOf(lane.sourceId).pausedUntil ?: continue
            if (until > now && (earliest == null || until < earliest)) earliest = until
        }
        val target = earliest ?: return
        val at = if (deadline != null && deadline < target) deadline else target
        val waiting = wakeAt
        if (waiting != null && waiting <= at) return
        wakeTimer?.cancel()
        wakeAt = at
        wakeTimer =
            scope.launch {
                services.sleep((at - services.clock.now()).coerceAtLeast(Duration.ZERO))
                events.send(Wake(at))
            }
    }

    private suspend fun settle(done: TitleSettled) {
        val lane = done.lane
        lane.active--
        active--
        lane.elapsedMs += done.elapsedMs
        if (done.answer is TitleAnswer.Failed && asksAgain(lane, done.title)) return
        attempted++
        lane.attempted++
        settled++
        when (val answer = done.answer) {
            is TitleAnswer.Fetched -> {
                lane.consecutiveFailures = 0
                pending.add(answer.observation)
            }

            TitleAnswer.Failed -> {
                failed++
                lane.failed++
                pending.addFailed(done.title.series)
                lane.consecutiveFailures++
                if (lane.consecutiveFailures >= limits.breakerAfter && !lane.tripped) trip(lane)
            }
        }
        publish()
        if (pending.size >= limits.batchSize) flush() else armFlushTimer()
    }

    // A title that failed while its source asks for a pause most likely drew the throttle reply itself. It goes back in its lane
    // and is asked once more after the pause, where before it was a failed title that waited for the next check, hours away: a
    // source with no declared rate limit lost a couple of titles that way on every check. A lane left out of the check takes nothing
    // back, or the check would wait for a title nobody will ask.
    private fun asksAgain(
        lane: UpdateLane,
        title: UpdateCandidate,
    ): Boolean {
        val now = services.clock.now()
        if (lane.tripped || isDeadlineReached(now)) return false
        val until = services.lanes.statusOf(lane.sourceId).pausedUntil ?: return false
        if (until <= now || !askedAgain.add(title.series)) return false
        lane.putBack(title)
        return true
    }

    // The rest of a source that stopped answering is left out of this check, and counted as settled so the progress completes.
    private fun trip(lane: UpdateLane) {
        lane.tripped = true
        val cut = lane.cutRest()
        unreachable += cut
        settled += cut
    }

    private fun armFlushTimer() {
        if (flushTimer != null || pending.isEmpty) return
        val generation = flushGeneration
        flushTimer =
            scope.launch {
                services.sleep(limits.flushAfter)
                events.send(FlushDue(generation))
            }
    }

    // One write for the batch, finished even when the caller is cancelled: what a check learned is not thrown away.
    private suspend fun flush() {
        flushTimer?.cancel()
        flushTimer = null
        flushGeneration++
        val batch = pending.take() ?: return
        withContext(NonCancellable) {
            val checkedAt = services.clock.now().toEpochMilliseconds()
            if (batch.observations.isNotEmpty()) {
                when (val applied = services.library.applyObservations(batch.observations, checkedAt)) {
                    is Outcome.Success -> {
                        arrivals += applied.value.arrivals
                        updated += applied.value.arrivals.size
                    }

                    is Outcome.Failure -> {
                        logWriteFailure(applied.error.message)
                    }
                }
            }
            if (batch.failed.isNotEmpty()) {
                val marked = services.library.markChecked(batch.failed, checkedAt)
                if (marked is Outcome.Failure) logWriteFailure(marked.error.message)
            }
        }
        publish()
    }

    private fun logWriteFailure(reason: String) {
        services.errorLog.record("Library update could not save a batch of results: $reason", LogLevel.Error)
    }

    private fun publish() {
        progress.value =
            LibraryUpdateProgress(
                running = true,
                total = plan.total,
                done = settled,
                failed = failed,
                updated = updated,
                skipped = plan.skippedUpFront + unreachable,
            )
    }
}
