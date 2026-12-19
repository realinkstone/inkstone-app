package moe.boundless.core.model.backup

import moe.boundless.core.model.library.Category

/** A shelf as a backup file holds it: the [category] and the members in the order the reader arranged them. */
public data class BackupCategory(
    /** The shelf as read. Its id is the file's, which the restore keeps only when it is uuid shaped and unused. */
    val category: Category,
    /** `extensionId:mangaId` keys of the members, in order. Used only for a shelf the restore creates. */
    val manualOrder: List<String> = emptyList(),
    /** A shelf the Flutter app had deleted. A restore drops it. */
    val deleted: Boolean = false,
)
