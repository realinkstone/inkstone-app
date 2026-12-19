package moe.boundless.core.model.backup

/** The end of a restore: one [SectionResult] per section it covered, in the order they ran, and the notes of the file. */
public data class RestoreSummary(
    val results: Map<BackupSectionId, SectionResult>,
    /** What a foreign converter left out, in sentences. */
    val notes: List<String> = emptyList(),
) {
    /** Records added over all sections. */
    val totalAdded: Int get() = results.values.sumOf { it.added }

    /** Records changed over all sections. */
    val totalUpdated: Int get() = results.values.sumOf { it.updated }

    /** Records skipped over all sections. */
    val totalFailedRecords: Int get() = results.values.sumOf { it.failedRecords }

    /** The sections that failed as a whole. */
    val failedSections: List<BackupSectionId> get() = results.filterValues { it is SectionResult.Failed }.keys.toList()

    /** Whether the restore was cancelled before every section finished. */
    val wasCancelled: Boolean get() = results.values.any { it is SectionResult.Cancelled }

    /** Whether every section ran to its end and no record was skipped. */
    val isClean: Boolean
        get() = results.values.all { it.failedRecords == 0 && (it is SectionResult.Done || it is SectionResult.Skipped) }
}
