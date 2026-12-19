package moe.boundless.core.model.backup

/** What a running restore reports, in order: each section starts, advances, finishes, then the whole ends. */
public sealed interface RestoreProgress {
    /** A section began and has [total] records to go through. */
    public data class SectionStarted(
        val id: BackupSectionId,
        val total: Int,
    ) : RestoreProgress

    /** [done] records of the section are through. Sent at most every 100 ms. */
    public data class SectionProgress(
        val id: BackupSectionId,
        val done: Int,
    ) : RestoreProgress

    /** A section ended with [result]. */
    public data class SectionFinished(
        val id: BackupSectionId,
        val result: SectionResult,
    ) : RestoreProgress

    /** Every section has ended. */
    public data class Finished(
        val summary: RestoreSummary,
    ) : RestoreProgress
}
