package moe.boundless.data.backup.format

/** A completed download as a file lists it: metadata only, no page bytes. Restore queues them again. */
public data class BackupDownload(
    val extensionId: String,
    val mangaId: String,
    val chapterId: String,
    /** When the download finished. Flutter always writes a time; one that is missing or unreadable reads as 0. */
    val downloadedAtEpochMillis: Long = 0L,
)
