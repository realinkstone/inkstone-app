package moe.boundless.data.library.backup.library

import moe.boundless.core.model.library.LibraryEntry

/** One page of an export: up to [LibraryBackup.PAGE_SIZE] titles in primary key order, each with its shelf ids. */
public data class BackupLibraryPage(
    /** The titles of the page, each with the ids of its shelves in [LibraryEntry.categoryIds]. */
    val entries: List<LibraryEntry>,
)
