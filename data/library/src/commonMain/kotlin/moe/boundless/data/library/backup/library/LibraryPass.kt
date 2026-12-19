package moe.boundless.data.library.backup.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import moe.boundless.core.model.library.LibraryEntry

/** The counts of one walk over the file's library: one of the four per record, so they add up to [records]. */
internal class LibraryTally(
    val added: Int,
    val updated: Int,
    val unchanged: Int,
    val unreadable: Int,
) {
    val records: Int get() = added + updated + unchanged + unreadable
}

/**
 * The walk a preview and a merge share: every record is judged by [rules], handed to the caller to apply, and counted. The
 * caller's [checkpoint] runs at the start, every [LibraryBackup.CHECKPOINT] records and at the end, with how many were done.
 */
internal class LibraryPass(
    private val rules: TitleRules,
    private val checkpoint: (done: Int) -> Unit,
) {
    fun run(
        library: Sequence<LibraryEntry>,
        apply: (LibraryEntry, TitleVerdict) -> Unit,
    ): LibraryTally {
        var added = 0
        var updated = 0
        var unchanged = 0
        var unreadable = 0
        var done = 0
        checkpoint(done)
        for (entry in library) {
            val verdict = rules.judge(entry)
            apply(entry, verdict)
            when (verdict) {
                is TitleVerdict.Add -> added++
                is TitleVerdict.Gain -> updated++
                TitleVerdict.Keep -> unchanged++
                TitleVerdict.Unreadable -> unreadable++
            }
            done++
            if (done % LibraryBackup.CHECKPOINT == 0) checkpoint(done)
        }
        checkpoint(done)
        return LibraryTally(added, updated, unchanged, unreadable)
    }
}

/**
 * Whether the work should stop. A blocking transaction cannot suspend, so it asks here: the caller's [job] and its own
 * [isActive] answer, and a stop throws the `CancellationException` that rolls the transaction back.
 */
internal class StopCheck(
    private val job: Job?,
    private val isActive: () -> Boolean,
) {
    fun ensureActive() {
        if (job?.isActive == false || !isActive()) throw CancellationException(CANCELLED)
    }

    private companion object {
        const val CANCELLED: String = "The library backup was cancelled."
    }
}
