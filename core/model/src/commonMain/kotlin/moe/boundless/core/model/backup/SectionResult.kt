package moe.boundless.core.model.backup

/** How one section of a restore ended. The counts are zero for every kind but [Done]. */
public sealed interface SectionResult {
    /** Records the section added. */
    public val added: Int get() = 0

    /** Records the section changed. */
    public val updated: Int get() = 0

    /** Records that could not be read or applied and were skipped. */
    public val failedRecords: Int get() = 0

    /** Why the first skipped record was skipped, or null when none was. */
    public val firstProblem: String? get() = null

    /** What the section left out or did differently, in sentences for the result sheet. */
    public val notes: List<String> get() = emptyList()

    /** The section ran to its end. Some records may still have been skipped. */
    public data class Done(
        override val added: Int = 0,
        override val updated: Int = 0,
        override val failedRecords: Int = 0,
        override val firstProblem: String? = null,
        override val notes: List<String> = emptyList(),
    ) : SectionResult

    /** The section was not selected, is not in the file or cannot be applied by this build. */
    public data class Skipped(
        override val notes: List<String> = emptyList(),
    ) : SectionResult

    /**
     * The section failed as a whole and rolled back. [message] is the text of the `AppError` that ended it, safe to show as
     * written. This module cannot see `AppError`, so the text travels instead.
     */
    public data class Failed(
        val message: String,
    ) : SectionResult {
        override val firstProblem: String get() = message
    }

    /** The restore was cancelled before the section finished, so nothing of it was kept. */
    public data object Cancelled : SectionResult
}
