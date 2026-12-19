package moe.boundless.data.reader.backup

import moe.boundless.core.model.backup.SectionPreview

/** What [NovelMarksBackup.merge] did. Every mark of the file is counted once. */
public data class NovelMarksMerge(
    /** Marks inserted. */
    val added: Int,
    /** Marks replaced by a version of the file with a larger update time. */
    val updated: Int,
    /** Marks already here with the same or a newer update time, and marks repeated in the file: kept as they are. */
    val kept: Int,
    /** Marks with no id or no title, and marks that do not fit in a title that is already full, which were skipped. */
    val unreadable: Int,
) {
    /** The counts as a preview shows them, which a preview of the same state equals. */
    public fun asPreview(): SectionPreview = SectionPreview(toAdd = added, toUpdate = updated, unchanged = kept, unreadable = unreadable)
}
