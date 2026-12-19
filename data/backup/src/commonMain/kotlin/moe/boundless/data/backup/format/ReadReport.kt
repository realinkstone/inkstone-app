package moe.boundless.data.backup.format

import moe.boundless.core.common.AppError

/** What a pass over one payload key skipped: [count] records and the [firstProblem] met. */
public data class SkippedRecords(
    val section: String,
    val count: Int,
    val firstProblem: String,
)

/**
 * What the passes of a [BackupReader] could not read. A record that cannot be read is skipped and counted under its
 * payload key (see [PayloadKeys]) with the first reason, and never aborts the pass (backup 6.6). A pass that cannot go on
 * (the stream broke after the inventory pass had read it whole) ends and leaves a [failure] for its key. Each pass resets
 * the counts of its own key, so reading a section twice does not double them. A lazy sequence fills this in as it is
 * consumed, so read it after the last element. Not thread safe: one pass per key at a time.
 */
public class ReadReport {
    private val skippedBySection = LinkedHashMap<String, Int>()
    private val firstProblems = LinkedHashMap<String, String>()
    private val failures = LinkedHashMap<String, AppError>()

    /** How many records of [section] were skipped. */
    public fun skipped(section: String): Int = skippedBySection[section] ?: 0

    /** The reason the first skipped record of [section] could not be read, or null when none was skipped. */
    public fun firstProblem(section: String): String? = firstProblems[section]

    /** Why the pass over [section] ended early, or null when it ran to its end. */
    public fun failure(section: String): AppError? = failures[section]

    /** Every key with skipped records, in the order they were first skipped. */
    public val skippedRecords: List<SkippedRecords>
        get() = skippedBySection.map { (section, count) -> SkippedRecords(section, count, firstProblems.getValue(section)) }

    /** How many records were skipped in all. */
    public val totalSkipped: Int get() = skippedBySection.values.sum()

    internal fun begin(section: String) {
        skippedBySection.remove(section)
        firstProblems.remove(section)
        failures.remove(section)
    }

    internal fun skip(
        section: String,
        reason: String,
    ) {
        skippedBySection[section] = skipped(section) + 1
        if (section !in firstProblems) firstProblems[section] = reason
    }

    internal fun fail(
        section: String,
        error: AppError,
    ) {
        failures[section] = error
    }
}
