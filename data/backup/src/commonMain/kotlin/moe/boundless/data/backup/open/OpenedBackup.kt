package moe.boundless.data.backup.open

import moe.boundless.core.model.backup.BackupHeader
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.format.BackupInventory
import moe.boundless.data.backup.format.BackupReader

/**
 * A backup file the opener understood: where it came from, its envelope, what it holds and a reader for each pass. A foreign
 * file has already been converted to the canonical payload, so every consumer reads the same thing. Closing it deletes the
 * temporary files the opener made. Not thread safe.
 */
public class OpenedBackup internal constructor(
    /** The app and format the file came from. */
    public val origin: BackupOrigin,
    /** The envelope: version, when it was written and what a converted file came from. */
    public val header: BackupHeader,
    /** What a foreign converter left out, one sentence each. Empty for a file of this app. */
    public val notes: List<String>,
    /** One skipping pass over the file: which sections hold records and how many. */
    public val inventory: BackupInventory,
    private val readerFactory: () -> BackupReader,
    private val cleanup: () -> Unit,
) : AutoCloseable {
    private val readers = ArrayList<BackupReader>()

    /** A reader whose passes start at the beginning of the payload. Each reader keeps its own skipped record counts. */
    public fun reader(): BackupReader = readerFactory().also(readers::add)

    /** Closes every reader handed out and deletes the temporary files. Safe to call more than once. */
    override fun close() {
        for (reader in readers) reader.close()
        readers.clear()
        cleanup()
    }
}

/** What opening a file gave. */
public sealed interface OpenResult {
    /** The file is a backup and [backup] reads it. */
    public data class Opened(
        val backup: OpenedBackup,
    ) : OpenResult

    /** The file is an encrypted backup and no password was given. Ask for one and open again. */
    public data object PasswordRequired : OpenResult
}
