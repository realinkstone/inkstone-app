package moe.boundless.feature.downloads.engine

import moe.boundless.core.model.downloads.DownloadGate
import moe.boundless.core.model.downloads.DownloadWait

/** What the engine tells the screens beyond the records: why the queue is paused or held, and which chapters are moving. */
public data class DownloadEngineState(
    /** Why the queue paused itself, shown as a banner until the reader resumes. */
    val pauseNotice: String? = null,
    /** The strongest reason queued chapters are waiting for Wi-Fi, or [DownloadGate.Allow]. */
    val held: DownloadGate = DownloadGate.Allow,
    /** Why each held chapter waits, by record key. */
    val waits: Map<String, DownloadWait> = emptyMap(),
    /** The record keys transferring now. */
    val active: Set<String> = emptySet(),
    /** Download on Cellular This Session is on. */
    val cellularThisSession: Boolean = false,
    /** A title waits out Delay Between Chapters before its next chapter starts. */
    val cooling: Boolean = false,
) {
    /** The queue is still going: a chapter transfers or a title waits out its delay, so the process must be kept for it. */
    val busy: Boolean get() = active.isNotEmpty() || cooling
}

/** What Verify Downloads found. */
public data class VerifyResult(
    val verified: Int,
    val missing: Int,
)

/** What Download All Missing queued. */
public data class DownloadAllResult(
    val queuedChapters: Int,
    val queuedTitles: Int,
    val failedTitles: Int,
    val skippedTitles: Int,
)
