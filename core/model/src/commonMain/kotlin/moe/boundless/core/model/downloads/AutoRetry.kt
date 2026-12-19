package moe.boundless.core.model.downloads

/** Why a chapter download failed, in the one way the queue acts on: whether trying again later can help. [storedName] is stored. */
public enum class DownloadFailureKind(
    public val storedName: String,
) {
    /** No response, a timeout, a 408, a 429 or a 5xx: the server or the link may be fine later. */
    Network("network"),

    /** A refusal that will not change, an empty or unreadable body, or a problem with the chapter or the disk itself. */
    Permanent("permanent"),
    ;

    public companion object {
        /** The kind stored as [name], or null for a failure from before kinds were kept and for a name this build does not know. */
        public fun of(name: String?): DownloadFailureKind? = entries.firstOrNull { it.storedName == name }
    }
}

/** What a failed chapter keeps about its failure, written in one step with the failure so a relaunch still knows what to do. */
public data class DownloadFailure(
    val kind: DownloadFailureKind,
    /** The automatic retry that is waiting, or the retries spent when the chapter gave up. 0 when none was made. */
    val attemptCount: Int = 0,
    /** When the waiting automatic retry is due, or null when none waits. */
    val nextRetryAtEpochMillis: Long? = null,
)

/** What the queue does next with a chapter that failed in a way trying again can fix. */
public sealed interface AutoRetryPlan {
    /** Try again as automatic retry number [attempt] (1 is the first) at [atEpochMillis]. */
    public data class Wait(
        val attempt: Int,
        val atEpochMillis: Long,
    ) : AutoRetryPlan

    /** Every automatic retry is spent after [attempts] of them, so the chapter stays failed. */
    public data class GiveUp(
        val attempts: Int,
    ) : AutoRetryPlan
}
