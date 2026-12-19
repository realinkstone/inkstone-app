package moe.boundless.core.model.backup

import moe.boundless.core.model.backup.BackupSectionId.History
import moe.boundless.core.model.backup.BackupSectionId.LibraryAndCategories

/** The section sets an export is asked for. */
public object BackupSets {
    /** Every section: the 13 checkboxes of the export dialog and Other Settings, which has none and is always written. */
    public val Full: Set<BackupSectionId> = BackupSectionId.entries.toSet()

    /**
     * The iCloud snapshot: library, categories and history, with the user authored stores filed under the library section
     * (the chapter stars). No preferences.
     */
    public val IcloudSnapshot: Set<BackupSectionId> = setOf(LibraryAndCategories, History)
}
