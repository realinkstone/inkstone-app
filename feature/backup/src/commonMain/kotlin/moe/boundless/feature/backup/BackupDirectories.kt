package moe.boundless.feature.backup

import okio.Path

/** The two folders backups use, bound by each platform module. */
public data class BackupDirectories(
    /** Scratch space for files being built or opened; safe to clear. */
    val cache: Path,
    /** Where automatic backups are kept. */
    val snapshots: Path,
)
