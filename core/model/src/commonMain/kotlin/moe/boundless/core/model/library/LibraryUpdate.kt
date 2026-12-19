package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import kotlin.time.Duration

/** What started an update check. Only [Background] applies the skip rules of the Library Updates settings. */
public enum class UpdateTrigger {
    /** WorkManager or a background app refresh. Cut short by a deadline and by power saving. */
    Background,

    /** A few seconds after the app starts, when the last check is older than the interval. */
    Launch,

    /** The reader asked: pull to refresh, Check for Updates, Update All. */
    Manual,
}

/** What kind of connection the device has. Wi-Fi includes ethernet: the Flutter `NetworkClass` told cellular from the rest. */
public enum class NetworkKind {
    None,
    Cellular,
    Wifi,
}

/** What the device is doing when a check wants to start. The platform fills it in. */
public data class DeviceConditions(
    /** Android Battery Saver or iOS Low Power Mode. A background or launch check does nothing while it is on. */
    val powerSaving: Boolean = false,
    val network: NetworkKind = NetworkKind.Wifi,
    /** The connection is metered (a data plan, a hotspot). Android reports it; iOS reports Low Data Mode here. */
    val metered: Boolean = false,
)

/** The ask of one check. */
public data class LibraryUpdateRequest(
    val trigger: UpdateTrigger,
    val conditions: DeviceConditions = DeviceConditions(),
    /** How long the check may run before it stops picking up titles, or null for no limit. */
    val budget: Duration? = null,
)

/** Why a title was not asked this time. */
public enum class UpdateSkipReason {
    /** It will be asked. */
    None,
    SourceMissing,
    SourceDisabled,
    CompletedTitle,
    NeverOpened,
    NotExpectedYet,
    CategoryExcluded,
}

/** The few columns a check reads for every saved title, so it never loads whole entries. */
public data class UpdateCandidate(
    val series: SeriesRef,
    val title: String,
    val contentRating: ContentRating?,
    val status: MangaStatus,
    val knownChapterCount: Int?,
    /** The reader has read a chapter of it or opened one. */
    val hasBeenOpened: Boolean,
    val nextExpectedAtEpochMillis: Long?,
    val categoryIds: List<String>,
    val lastCheckedAtEpochMillis: Long,
    /**
     * This device keeps the title's chapter list. A saved title without one is asked once whatever the skip rules say, because that
     * list is what opens the title with no connection.
     */
    val hasChapterList: Boolean = true,
)

/** Live progress of the running check, for the Library header. */
public data class LibraryUpdateProgress(
    val running: Boolean = false,
    /** Titles to ask. */
    val total: Int = 0,
    /** Titles settled so far: answered, failed or cut by a breaker. */
    val done: Int = 0,
    val failed: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
) {
    /** The progress of a check that is not running. */
    public companion object {
        /** Nothing runs. */
        public val Idle: LibraryUpdateProgress = LibraryUpdateProgress()
    }
}

/** One source's share of a check. */
public data class SourceSweepStat(
    val checked: Int,
    val failed: Int,
    val elapsedMs: Long,
    /** The breaker cut the rest of its titles. */
    val tripped: Boolean,
)

/** The grouped or per title notification a check asks the platform to post. */
public sealed interface NewChaptersNotification {
    /** One banner for each title. [items] holds at most five. */
    public data class PerTitle(
        val items: List<TitleNotification>,
    ) : NewChaptersNotification

    /** One summary for the whole check. [lines] is empty when no title may be named. */
    public data class Grouped(
        val title: String,
        val summary: String,
        val lines: List<String>,
        /** Android lock screen visibility: secret. */
        val secret: Boolean,
    ) : NewChaptersNotification
}

/** One per title banner. [key] is the title's library key, so a later check updates its own banner. */
public data class TitleNotification(
    val key: String,
    val title: String,
    val body: String,
    val secret: Boolean,
)

/** What one check did, and what the platform should tell the reader. */
public data class LibraryUpdateReport(
    val trigger: UpdateTrigger,
    val checked: Int,
    val skipped: Int,
    val updated: Int,
    val failed: Int,
    val skippedMissing: Int,
    val skippedDisabled: Int,
    val skippedUnreachable: Int,
    val durationMs: Long,
    val sources: Map<String, SourceSweepStat>,
    val arrivals: List<NewChapterArrival>,
    /** Null when notifications are off, nothing arrived, or the check did not run in the background. */
    val notification: NewChaptersNotification?,
    /** Set when the check did not start: power saving, a connection the settings refuse, or a check that is not due. */
    val notRun: NotRunReason? = null,
)

/** Why a check did nothing. */
public enum class NotRunReason {
    PowerSaving,
    NoConnection,
    WifiOnly,
    UnmeteredOnly,
    AutoCheckOff,
    NotDue,
    EmptyLibrary,
}

/** The record of the last check that the Library Updates settings page shows. Device local. */
public data class LibraryUpdateStatus(
    val atEpochMillis: Long,
    val trigger: UpdateTrigger,
    val checked: Int,
    val skipped: Int,
    val updated: Int,
    val failed: Int,
    val skippedMissing: Int,
    val skippedDisabled: Int,
    val skippedUnreachable: Int,
    val durationMs: Long?,
    val sources: Map<String, SourceSweepStat>,
)
