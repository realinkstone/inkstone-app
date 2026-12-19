package moe.boundless.feature.library.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.UpdateSchedule
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.traced
import moe.boundless.data.content.current
import moe.boundless.data.library.LibraryUpdateRunner

/**
 * The one use case behind every library update check (design section 11, ADR 0014). It decides whether a check may start,
 * sorts the library into one lane per source and hands the rest to an [UpdateRun]. One check runs at a time: a second caller
 * joins it and gets its report. It never throws; a check that does not start is a success whose report says why.
 */
internal class DefaultLibraryUpdateRunner(
    private val services: UpdateServices,
) : LibraryUpdateRunner {
    private val mutableProgress = MutableStateFlow(LibraryUpdateProgress.Idle)
    override val progress: StateFlow<LibraryUpdateProgress> = mutableProgress.asStateFlow()

    /** The caps this runner works under. */
    internal val limits: UpdateLimits get() = services.limits

    private val gate = Mutex()
    private var running: CompletableDeferred<Outcome<LibraryUpdateReport>?>? = null

    override suspend fun run(request: LibraryUpdateRequest): Outcome<LibraryUpdateReport> {
        while (true) {
            val mine = CompletableDeferred<Outcome<LibraryUpdateReport>?>()
            val existing =
                gate.withLock {
                    val current = running
                    if (current == null) running = mine
                    current
                }
            if (existing == null) return own(request, mine)
            // Null means the check we joined was cancelled with its caller, so this caller starts the check itself.
            existing.await()?.let { return it }
        }
    }

    private suspend fun own(
        request: LibraryUpdateRequest,
        mine: CompletableDeferred<Outcome<LibraryUpdateReport>?>,
    ): Outcome<LibraryUpdateReport> {
        var result: Outcome<LibraryUpdateReport>? = null
        try {
            result = check(request)
            return result
        } finally {
            withContext(NonCancellable) { gate.withLock { running = null } }
            mine.complete(result)
        }
    }

    private suspend fun check(request: LibraryUpdateRequest): Outcome<LibraryUpdateReport> =
        services.tracer.traced(TraceNames.LIBRARY_UPDATE) {
            try {
                withContext(services.dispatchers.default) { prepare(request) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                services.errorLog.record("The library update check stopped: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                Outcome.Failure(AppError.Source(CHECK_STOPPED))
            } finally {
                mutableProgress.value = LibraryUpdateProgress.Idle
            }
        }

    private suspend fun prepare(request: LibraryUpdateRequest): Outcome<LibraryUpdateReport> {
        val startedAt = services.clock.now()
        val now = startedAt.toEpochMilliseconds()
        val settings = services.preferences.settings.first()
        val lastCheck = services.statusStore.status.first()
        val reason = UpdateSchedule.reasonNotToRun(request.trigger, settings, request.conditions, lastCheck?.atEpochMillis, now)
        if (reason != null) return Outcome.Success(notRun(request.trigger, reason))

        mutableProgress.value = LibraryUpdateProgress(running = true)
        val candidates =
            when (val read = services.library.updateCandidates()) {
                is Outcome.Success -> read.value
                is Outcome.Failure -> return read
            }
        if (candidates.isEmpty()) return Outcome.Success(notRun(request.trigger, NotRunReason.EmptyLibrary))

        val sources =
            services.installed.installed
                .first()
                .associateBy { it.id }
        val content = services.content.current()
        val rules = if (request.trigger == UpdateTrigger.Background) backgroundRules(settings, now) else null
        // A title of Local Files never gains chapters on its own, so it is not checked.
        val plan =
            UpdatePartition(sources, content, rules).plan(
                candidates.filter {
                    sources[it.series.sourceId]?.let { source -> source.browsable } !=
                        false
                },
            )
        val report = UpdateRun(services, request, settings, plan, sources, content, startedAt, mutableProgress).execute()
        tellNewChapters(report)
        return Outcome.Success(report)
    }

    private suspend fun tellNewChapters(report: LibraryUpdateReport) = services.tellNewChapters(report.arrivals)

    // Only the shelves' flags are read, and only for a check that applies them.
    private suspend fun backgroundRules(
        settings: LibraryUpdateSettings,
        now: Long,
    ): BackgroundRules {
        val shelves = services.categories.summaries.first()
        return BackgroundRules(settings, shelves.associate { it.category.id to it.category.trackUpdates }, now)
    }

    private fun notRun(
        trigger: UpdateTrigger,
        reason: NotRunReason,
    ): LibraryUpdateReport =
        LibraryUpdateReport(
            trigger = trigger,
            checked = 0,
            skipped = 0,
            updated = 0,
            failed = 0,
            skippedMissing = 0,
            skippedDisabled = 0,
            skippedUnreachable = 0,
            durationMs = 0L,
            sources = emptyMap(),
            arrivals = emptyList(),
            notification = null,
            notRun = reason,
        )

    private companion object {
        const val CHECK_STOPPED: String = "The update check stopped before it finished. Try again."
    }
}

/** Tells the sink which titles gained chapters. A failure here must not turn a finished check into a failed one: the results are saved already. */
internal suspend fun UpdateServices.tellNewChapters(arrivals: List<NewChapterArrival>) {
    if (arrivals.isEmpty()) return
    try {
        newChapters.arrived(arrivals)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (
        @Suppress("TooGenericExceptionCaught") failure: Exception,
    ) {
        errorLog.record("Auto-download of new chapters stopped: ${failure.message.orEmpty()}".trim(), LogLevel.Warning)
    }
}
