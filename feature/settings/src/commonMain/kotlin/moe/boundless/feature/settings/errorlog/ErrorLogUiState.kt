package moe.boundless.feature.settings.errorlog

import moe.boundless.core.common.UserMessage
import moe.boundless.core.diagnostics.ErrorEntry
import moe.boundless.core.diagnostics.JournalLimits

/** What a built report is for. */
public enum class ReportPurpose {
    /** The system share sheet. */
    Share,

    /** The clipboard. Not `Copy`, which Swift would read as NSObject's `copy()`. */
    Clipboard,
}

/** A report the view is to hand over: share or copy [text], then send `ReportHandled(id)`. */
public data class ReportRequest(
    val id: Long,
    val purpose: ReportPurpose,
    val text: String,
)

/** Everything the Error Log page shows. */
public data class ErrorLogUiState(
    val isLoaded: Boolean = false,
    /** Newest first. */
    val entries: List<ErrorEntry> = emptyList(),
    /** The entries whose whole message is open; the others show a few lines. */
    val expandedIds: Set<Long> = emptySet(),
    /** Clear is waiting for the reader's confirmation. */
    val confirmingClear: Boolean = false,
    val keptDays: Int = JournalLimits.RETENTION_DAYS,
    val report: ReportRequest? = null,
    val message: UserMessage? = null,
)

/** What the reader can do on the Error Log page. */
public sealed interface ErrorLogEvent {
    /** Opens or closes the whole message of an entry. */
    public data class ToggleExpanded(
        val id: Long,
    ) : ErrorLogEvent

    /** Builds the report for [purpose]; it arrives in the state as a [ReportRequest]. */
    public data class BuildReport(
        val purpose: ReportPurpose,
    ) : ErrorLogEvent

    /** The view shared or copied the report with this id, or [succeeded] is false when the system would not take it. */
    public data class ReportHandled(
        val id: Long,
        val succeeded: Boolean = true,
    ) : ErrorLogEvent

    /** Asks whether to clear the log. */
    public data object AskClear : ErrorLogEvent

    /** Closes the question without clearing. */
    public data object DismissClear : ErrorLogEvent

    /** Clears every entry. */
    public data object ConfirmClear : ErrorLogEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : ErrorLogEvent
}
