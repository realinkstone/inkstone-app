package moe.boundless.data.backup.format

import moe.boundless.core.model.library.LibraryEntry

/**
 * A library record as the file holds it: the [entry] the restore merges and the `linkedSources` array exactly as read, so
 * the merge slice can store it without a format change (backup question 6). Restore drops what the file says about
 * covers a reader chose and downloads, which have no home here.
 */
public data class BackupLibraryRecord(
    val entry: LibraryEntry,
    /** The record's `linkedSources` array as compact JSON text, or null when the record had none or an empty list. */
    val linkedSourcesJson: String? = null,
)
