package moe.boundless.feature.library.update

import kotlinx.coroutines.delay
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Clock
import kotlin.time.Duration

/** Everything one check reads or writes, in one place so the run takes a single argument. */
internal class UpdateServices(
    val library: LibraryRepository,
    val categories: CategoryRepository,
    val installed: InstalledSourceRepository,
    val runtime: SourceRuntime,
    val lanes: RateLaneStatuses,
    val preferences: LibraryUpdatePreferences,
    val content: ContentAccess,
    val libraryContent: LibraryContentPreferences,
    val statusStore: LibraryUpdateStatusStore,
    val tracer: Tracer,
    val errorLog: ErrorLog,
    val clock: Clock,
    val dispatchers: DispatcherProvider,
    /** Where the titles that gained chapters are told to, for Auto-Download New Chapters. */
    val newChapters: NewChapterSink = NoNewChapterSink,
    val limits: UpdateLimits = UpdateLimits(),
    /** Waits for [Duration]. The clock and this are the two things a test replaces to drive a check through time. */
    val sleep: suspend (Duration) -> Unit = { delay(it) },
)
