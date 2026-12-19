package moe.boundless.data.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.duplicates.DuplicateCandidate
import moe.boundless.core.model.library.duplicates.DuplicateMergeRequest
import moe.boundless.core.model.library.duplicates.MergeReceipt
import moe.boundless.core.model.library.duplicates.MergeSummary
import moe.boundless.data.library.DuplicateMerger

/** A [DuplicateMerger] over a list of titles: a merge drops the merged titles from it and an undo brings them back. */
public class FakeDuplicateMerger(
    titles: List<DuplicateCandidate> = emptyList(),
) : DuplicateMerger {
    private var current: List<DuplicateCandidate> = titles
    private var before: List<DuplicateCandidate>? = null
    private var summary: MergeSummary? = null

    /** The requests each [merge] was given, in order. */
    public val requests: MutableList<List<DuplicateMergeRequest>> = mutableListOf()

    /** A refusal every call answers with, or null to answer normally. */
    public var failure: AppError? = null

    /** The source ids each [candidates] call was given. */
    public val installedSeen: MutableList<Set<String>> = mutableListOf()

    override suspend fun candidates(installedSourceIds: Set<String>): Outcome<List<DuplicateCandidate>> {
        installedSeen += installedSourceIds
        return failure?.let { Outcome.Failure(it) } ?: Outcome.Success(current)
    }

    override suspend fun merge(requests: List<DuplicateMergeRequest>): Outcome<MergeReceipt> {
        failure?.let { return Outcome.Failure(it) }
        this.requests += requests
        val gone = requests.flatMap { it.losers }.toSet()
        before = current
        current = current.filter { it.series !in gone }
        summary = MergeSummary(requests.size, gone.size, 1_000L)
        return Outcome.Success(MergeReceipt(groups = requests.size, titles = gone.size, shelves = 0))
    }

    override suspend fun lastMerge(): Outcome<MergeSummary?> = failure?.let { Outcome.Failure(it) } ?: Outcome.Success(summary)

    override suspend fun undo(): Outcome<Int> {
        failure?.let { return Outcome.Failure(it) }
        val back = before ?: return Outcome.Success(0)
        val restored = back.size - current.size
        current = back
        before = null
        summary = null
        return Outcome.Success(restored)
    }
}
