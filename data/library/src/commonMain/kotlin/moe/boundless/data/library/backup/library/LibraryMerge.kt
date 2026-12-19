package moe.boundless.data.library.backup.library

import moe.boundless.core.model.backup.SectionPreview

/**
 * What [LibraryBackup.merge] did. Every record of the file is counted once: a title is [titlesAdded], [titlesUpdated] (it
 * gained a shelf), [titlesUnchanged] or [unreadable]. A shelf the file lists is either matched, created ([categoriesAdded]),
 * dropped (deleted in the file) or [unreadable] (no name).
 */
public data class LibraryMerge(
    /** Titles inserted. */
    val titlesAdded: Int,
    /** Titles that were here and gained at least one shelf. */
    val titlesUpdated: Int,
    /** Titles that were here and gained nothing. */
    val titlesUnchanged: Int,
    /** Shelves created. */
    val categoriesAdded: Int,
    /** Titles with no source or manga id and shelves with no name, which were skipped. */
    val unreadable: Int,
    /** The file's shelf id to the id of the shelf here, for every shelf that was matched or created. */
    val categoryRemap: Map<String, String>,
) {
    /** The counts as a preview shows them, which a preview of the same state equals. */
    public fun asPreview(): SectionPreview =
        SectionPreview(
            toAdd = titlesAdded,
            toUpdate = titlesUpdated,
            unchanged = titlesUnchanged,
            unreadable = unreadable,
            secondaryToAdd = categoriesAdded,
        )
}
