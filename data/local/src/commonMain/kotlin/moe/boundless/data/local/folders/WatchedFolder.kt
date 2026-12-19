package moe.boundless.data.local.folders

/** How a library folder's access is kept: an Android tree with a persisted grant, an Apple security scoped bookmark, or a plain path. */
public enum class FolderKind {
    Tree,
    Bookmark,
    Path,
    ;

    /** The name stored in the database. */
    public val stored: String get() = name.lowercase()

    public companion object {
        public fun ofStored(name: String?): FolderKind = entries.firstOrNull { it.stored == name } ?: Path
    }
}

/** Whether a folder can be read right now, and if not why. */
public enum class FolderState {
    Ok,

    /** The grant was revoked or lost: the reader has to pick the folder again. */
    NeedsReauth,

    /** The folder is gone: moved, or its drive is not connected. */
    Missing,

    /** It exists but could not be listed. */
    Unreadable,
    ;

    public val stored: String get() = name.lowercase()

    public companion object {
        public fun ofStored(name: String?): FolderState = entries.firstOrNull { it.stored == name } ?: Ok
    }
}

/** How the last scan of a folder ended. */
public enum class FolderScanStatus {
    Ok,

    /** Some files failed, the listing was cut short, or the scan was cancelled. */
    Partial,
    Failed,
    ;

    public val stored: String get() = name.lowercase()

    public companion object {
        public fun ofStored(name: String?): FolderScanStatus? = entries.firstOrNull { it.stored == name }
    }
}

/** A file whose last import failed, keyed by its path in the folder: it is not tried again until it changes. */
public data class SkippedEntry(
    val fingerprint: String,
    val reason: String,
    val failCount: Int = 1,
)

/** What a scan did. */
public data class FolderScanReport(
    val added: Int = 0,
    val updated: Int = 0,
    val missing: Int = 0,
    val restored: Int = 0,
    val failed: Int = 0,
    /** One line per failed file, capped. */
    val messages: List<String> = emptyList(),
    val atEpochMillis: Long,
)

/** A folder the app keeps in step with the imported titles. */
public data class WatchedFolder(
    val id: String,
    val name: String,
    val kind: FolderKind,
    /** The tree address on Android, the last known path elsewhere. */
    val uri: String,
    /** Base64 security scoped bookmark, Apple only. */
    val bookmark: String?,
    /** The tree document id on Android, the canonical path elsewhere: what makes two picks the same folder. */
    val identityKey: String,
    val displayPath: String,
    val addedAtEpochMillis: Long,
    val lastScanAtEpochMillis: Long? = null,
    val lastScanStatus: FolderScanStatus? = null,
    val state: FolderState = FolderState.Ok,
    val lastError: String? = null,
    val autoScan: Boolean = true,
    /** Titles the reader deleted by hand, which a rescan must not bring back. */
    val ignoredSeriesIds: List<String> = emptyList(),
    val skipped: Map<String, SkippedEntry> = emptyMap(),
    val lastReport: FolderScanReport? = null,
)

/** What a platform picker hands back for a newly chosen folder. */
public data class FolderGrant(
    val name: String,
    val kind: FolderKind,
    val uri: String,
    val bookmark: String? = null,
    val identityKey: String,
    val displayPath: String,
)

/** Why a folder could not be opened or read. */
public enum class FolderAccessError {
    Revoked,
    NotFound,
    Io,
}

public class FolderAccessException(
    public val error: FolderAccessError,
    message: String,
) : Exception(message)
