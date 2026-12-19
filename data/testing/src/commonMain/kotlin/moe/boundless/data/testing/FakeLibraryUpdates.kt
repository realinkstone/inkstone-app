package moe.boundless.data.testing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore

/** A report with every count zero, for a fake that does not care. */
public fun emptyUpdateReport(trigger: UpdateTrigger = UpdateTrigger.Manual): LibraryUpdateReport =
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
    )

/**
 * A [LibraryUpdateRunner] that records the requests it gets and answers with [report]. With [hold] set it waits on [gate],
 * so a test can look at the running state and a second caller; the first call is recorded before it waits.
 */
public class FakeLibraryUpdateRunner(
    /** What each check reports. A test sets it before the check runs. */
    public var report: LibraryUpdateReport = emptyUpdateReport(),
) : LibraryUpdateRunner {
    private val state = MutableStateFlow(LibraryUpdateProgress.Idle)
    override val progress: StateFlow<LibraryUpdateProgress> = state

    /** The requests in the order they came. */
    public val requests: MutableList<LibraryUpdateRequest> = mutableListOf()

    /** When true, [run] waits for [gate] to complete before it answers. */
    public var hold: Boolean = false

    /** Completed by a test to release a held run. */
    public val gate: CompletableDeferred<Unit> = CompletableDeferred()

    /** What the next run fails with, or null to succeed. */
    public var failWith: moe.boundless.core.common.AppError? = null

    /** Sets the progress a screen shows. */
    public fun setProgress(progress: LibraryUpdateProgress) {
        state.value = progress
    }

    override suspend fun run(request: LibraryUpdateRequest): Outcome<LibraryUpdateReport> {
        requests += request
        state.value = LibraryUpdateProgress(running = true)
        if (hold) gate.await()
        state.value = LibraryUpdateProgress.Idle
        failWith?.let { return Outcome.Failure(it) }
        return Outcome.Success(report.copy(trigger = request.trigger))
    }
}

/** A [LibraryUpdateStatusStore] in memory. */
public class FakeLibraryUpdateStatusStore(
    initial: LibraryUpdateStatus? = null,
) : LibraryUpdateStatusStore {
    private val state = MutableStateFlow(initial)
    override val status: Flow<LibraryUpdateStatus?> = state

    override suspend fun record(status: LibraryUpdateStatus): Outcome<Unit> {
        state.value = status
        return Outcome.Success(Unit)
    }
}
