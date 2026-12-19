package moe.boundless.kmp.updates

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.TitleNotification
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.testing.emptyUpdateReport

/** A [WorkScheduler] that keeps what it is asked, and can be told to fail the next call. */
internal class RecordingScheduler : WorkScheduler {
    val actions: MutableList<ScheduleAction> = mutableListOf()

    /** When set, the next call throws it once and records nothing. */
    var failNext: Exception? = null

    override fun apply(action: ScheduleAction) {
        failNext?.let {
            failNext = null
            throw it
        }
        actions += action
    }
}

/** A runner whose [run] throws [failure], for the paths the real runner promises never to take. */
internal class ThrowingRunner(
    private val failure: Throwable,
) : LibraryUpdateRunner {
    override val progress: StateFlow<LibraryUpdateProgress> = MutableStateFlow(LibraryUpdateProgress.Idle)

    override suspend fun run(request: LibraryUpdateRequest): Outcome<LibraryUpdateReport> = throw failure
}

/** The action that registers the check every [minutes] minutes. */
internal fun register(
    minutes: Long,
    unmetered: Boolean = false,
): ScheduleAction =
    ScheduleAction.Register(
        WorkSpec(uniqueName = "library-update", repeatMinutes = minutes, requiresUnmetered = unmetered, policy = WorkPolicy.Update),
    )

/** A report that carries [notification] and the counts given, every other count zero. */
internal fun reportWith(
    notification: NewChaptersNotification? = null,
    checked: Int = 0,
    failed: Int = 0,
): LibraryUpdateReport = emptyUpdateReport().copy(notification = notification, checked = checked, failed = failed)

/** A grouped summary of two titles. */
internal fun groupedSummary(secret: Boolean = false): NewChaptersNotification.Grouped =
    NewChaptersNotification.Grouped(
        title = "New Chapters",
        summary = "3 new chapters across 2 titles.",
        lines = listOf("Alpha +2", "Beta +1"),
        secret = secret,
    )

/** One per title banner for the title with [key]. */
internal fun banner(
    key: String,
    secret: Boolean = false,
): TitleNotification = TitleNotification(key = key, title = "Title $key", body = "2 new chapters.", secret = secret)
