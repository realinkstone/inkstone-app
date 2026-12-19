package moe.boundless.feature.downloads.engine

import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadWait

/** What the queue is doing, for a card that outlives the app's own screen: a Live Activity on an iPhone. */
public enum class TransferPhase {
    /** A chapter is transferring. */
    Running,

    /** Chapters are held until the device is on Wi-Fi. */
    WaitingForWifi,

    /** Chapters are held until the reader approves mobile data. */
    WaitingForApproval,
}

/**
 * The chapter at the head of the queue and how much is left behind it. [fraction] is 0 to 1, or -1 while the page count is not known yet.
 * [active] chapters are transferring now and [waiting] more are queued behind the one shown.
 */
public data class TransferSummary(
    val title: String,
    val detail: String,
    val fraction: Double,
    val active: Int,
    val waiting: Int,
    val phase: TransferPhase,
    /** True when [title] and [detail] are generic because the series may not be named outside the app ([TransferPrivacy]). */
    val generic: Boolean = false,
)

/** Reads the engine and the queue into a [TransferSummary], or null when nothing is moving or held for a reason that will pass. */
public object TransferSummaries {
    public fun of(
        state: DownloadEngineState,
        queue: List<DownloadRecord>,
        privacy: TransferPrivacy = TransferPrivacy.Open,
    ): TransferSummary? {
        val queued = queue.filter { it.status == DownloadStatus.Queued }
        val head = queue.firstOrNull { it.status == DownloadStatus.Downloading }
        if (head != null) {
            val hidden = privacy.hides(head)
            return TransferSummary(
                title = if (hidden) TransferPrivacy.GENERIC_TITLE else head.mangaTitle,
                detail = if (hidden) "" else head.chapterLabel,
                fraction = head.progress?.toDouble()?.coerceIn(0.0, 1.0) ?: UNKNOWN,
                active = state.active.size.coerceAtLeast(1),
                waiting = queued.size,
                phase = TransferPhase.Running,
                generic = hidden,
            )
        }
        // Nothing is moving; chapters held for Wi-Fi or for approval are worth a card, since they go on by themselves once it comes.
        val held = queued.firstOrNull { it.key in state.waits } ?: return null
        val phase =
            when (state.waits[held.key]) {
                DownloadWait.CellularApproval -> TransferPhase.WaitingForApproval
                else -> TransferPhase.WaitingForWifi
            }
        val hidden = privacy.hides(held)
        return TransferSummary(
            title = if (hidden) TransferPrivacy.GENERIC_TITLE else held.mangaTitle,
            detail = if (hidden) "" else held.chapterLabel,
            fraction = UNKNOWN,
            active = 0,
            waiting = queued.size - 1,
            phase = phase,
            generic = hidden,
        )
    }

    private const val UNKNOWN = -1.0
}
