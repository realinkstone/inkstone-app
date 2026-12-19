package moe.boundless.data.library.backup.history

import moe.boundless.core.model.backup.SectionPreview

/**
 * What [HistoryBackup.merge] did. Every history row of the file is counted once: it is [historyAdded], [historyDropped] (it did
 * not make the cap), [historyUpdated], [historyUnchanged] or part of [unreadable]. A replaced local row that the cap then
 * pushed out stays counted as updated; its time went to the bank.
 */
public data class HistoryMerge(
    /** Rows inserted and still in the table after the cap. */
    val historyAdded: Int,
    /** Rows here that the file had a strictly newer version of. */
    val historyUpdated: Int,
    /** Rows here that the file did not beat. */
    val historyUnchanged: Int,
    /** Records of rows of the file that did not make the cap: not stored and not banked. */
    val historyDropped: Int,
    /** Chapters newly marked read. */
    val readMarksAdded: Int,
    /** Chapters of the file that were already marked read. */
    val readMarksUnchanged: Int,
    /** Imported chapter numbers newly stored. */
    val numbersAdded: Int,
    /** Imported chapter numbers already stored. */
    val numbersUnchanged: Int,
    /** History rows with no chapter id and read chapters with no id, which were skipped. */
    val unreadable: Int,
) {
    /**
     * The counts as a preview shows them, which a preview of the same state equals. Dropped rows count as unchanged, and the
     * marks and numbers already here are not counted at all, so a big mark list does not drown the history rows.
     */
    public fun asPreview(): SectionPreview =
        SectionPreview(
            toAdd = historyAdded,
            toUpdate = historyUpdated,
            unchanged = historyUnchanged + historyDropped,
            unreadable = unreadable,
            secondaryToAdd = readMarksAdded + numbersAdded,
        )
}
