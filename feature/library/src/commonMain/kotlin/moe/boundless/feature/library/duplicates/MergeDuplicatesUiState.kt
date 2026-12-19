package moe.boundless.feature.library.duplicates

import moe.boundless.core.model.library.duplicates.MergeReceipt
import moe.boundless.core.model.library.duplicates.MergeSummary

/** Where the Merge Duplicates page is. */
public enum class MergeDuplicatesPhase {
    /** The library is being compared. */
    Scanning,

    /** The groups are listed; [MergeDuplicatesUiState.groups] may be empty, which reads as nothing to merge. */
    Ready,

    /** The chosen groups are merging. */
    Merging,

    /** The library could not be read or written; [MergeDuplicatesUiState.error] says why. */
    Failed,
}

/** One saved title in a group, with what the reader needs to tell it from its copies. */
public data class MergeDuplicateTitle(
    val key: String,
    val title: String,
    val sourceLabel: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val readCount: Int,
    val local: Boolean,
    /** Whether the reader still wants this title merged. Always true for a keeper. */
    val included: Boolean,
)

/** One book held more than once: the title kept, and the titles that would go into it. */
public data class MergeDuplicateGroup(
    val keeper: MergeDuplicateTitle,
    val others: List<MergeDuplicateTitle>,
    /** Whether the group is merged at all. */
    val included: Boolean,
) {
    public val key: String get() = keeper.key

    /** The titles this group would merge: none when the group is off. */
    public val merging: Int get() = if (included) others.count { it.included } else 0
}

/** Everything the Merge Duplicates page shows. */
public data class MergeDuplicatesUiState(
    val phase: MergeDuplicatesPhase = MergeDuplicatesPhase.Scanning,
    val groups: List<MergeDuplicateGroup> = emptyList(),
    /** The merge an undo would put back, or null. */
    val undoable: MergeSummary? = null,
    /** What the merge that just ran did; cleared by the next action. */
    val merged: MergeReceipt? = null,
    /** How many titles the undo that just ran brought back; cleared by the next action. */
    val restored: Int? = null,
    val error: String? = null,
) {
    /** Groups that have something to merge. */
    public val groupsToMerge: Int get() = groups.count { it.merging > 0 }

    /** Titles that will no longer show on their own. */
    public val titlesToMerge: Int get() = groups.sumOf { it.merging }

    public val isBusy: Boolean get() = phase == MergeDuplicatesPhase.Scanning || phase == MergeDuplicatesPhase.Merging
}

/** What the reader can do on the Merge Duplicates page. */
public sealed interface MergeDuplicatesEvent {
    /** Merges every group that is on. */
    public data object Merge : MergeDuplicatesEvent

    /** Puts back the newest merge. */
    public data object Undo : MergeDuplicatesEvent

    /** Compares the library again. */
    public data object Rescan : MergeDuplicatesEvent

    /** Turns one group on or off. */
    public data class ToggleGroup(
        val key: String,
    ) : MergeDuplicatesEvent

    /** Keeps one title of a group out of the merge, or puts it back in. */
    public data class ToggleTitle(
        val key: String,
    ) : MergeDuplicatesEvent

    /** Turns every group on or off. */
    public data class SetAll(
        val included: Boolean,
    ) : MergeDuplicatesEvent
}
