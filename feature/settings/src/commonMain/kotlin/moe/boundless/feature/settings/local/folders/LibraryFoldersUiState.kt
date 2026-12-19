package moe.boundless.feature.settings.local.folders

import moe.boundless.core.common.UserMessage

/** How the platform keeps its access to a folder. */
public enum class FolderPickKind {
    /** An Android tree address with a persisted grant. */
    Tree,

    /** An Apple security scoped bookmark. */
    Bookmark,

    /** A plain path. */
    Path,
}

/** What a platform picker hands back for a folder the reader chose. */
public data class FolderPick(
    val name: String,
    val kind: FolderPickKind,
    val uri: String,
    val bookmark: String?,
    /** The tree document id on Android, the canonical path elsewhere: what makes two picks the same folder. */
    val identityKey: String,
    val displayPath: String,
)

/** Whether a folder can be read right now. */
public enum class FolderHealth {
    Ok,

    /** Access was revoked: the reader has to pick the folder again. */
    NeedsReauth,

    /** The folder is gone: moved, or its drive is not connected. */
    Missing,

    /** It exists but could not be listed. */
    Unreadable,
}

/** Where a running scan is. */
public enum class FolderScanStep {
    Opening,
    Listing,
    Importing,
    Finishing,
}

public data class FolderScanUi(
    val step: FolderScanStep,
    val done: Int,
    val total: Int,
    val name: String?,
) {
    /** The share done while importing, or null while the total is not known. */
    public val fraction: Float? get() = if (step == FolderScanStep.Importing && total > 0) done.toFloat() / total else null
}

/** What the last scan did. */
public data class FolderReportUi(
    val added: Int,
    val updated: Int,
    val missing: Int,
    val restored: Int,
    val failed: Int,
    /** One line per file that failed, capped. */
    val messages: List<String>,
    val atEpochMillis: Long,
)

/** One watched folder as the list shows it. */
public data class FolderRow(
    val id: String,
    val name: String,
    val displayPath: String,
    val identityKey: String,
    val health: FolderHealth,
    val lastError: String?,
    val titles: Int,
    val chapters: Int,
    /** Chapters whose file is gone from the folder. */
    val missingChapters: Int,
    val lastScanAtEpochMillis: Long?,
    /** Set while the folder is being scanned. */
    val scan: FolderScanUi?,
    val autoScan: Boolean,
    val report: FolderReportUi?,
    /** Titles the reader deleted by hand, which a scan does not bring back. */
    val ignoredTitles: Int,
) {
    /** How many files the last scan could not import. */
    public val failedFiles: Int get() = report?.failed ?: 0
}

/** Everything the Library Folders section shows. */
public data class LibraryFoldersUiState(
    val isLoaded: Boolean = false,
    /** False on a device that cannot watch folders: the section is left out. */
    val supported: Boolean = false,
    val folders: List<FolderRow> = emptyList(),
    val message: UserMessage? = null,
) {
    public val scanningAny: Boolean get() = folders.any { it.scan != null }
}

/** What the reader can do in the Library Folders section. */
public sealed interface LibraryFoldersEvent {
    /** A folder was picked: it is listed and scanned. */
    public data class Add(
        val pick: FolderPick,
    ) : LibraryFoldersEvent

    /** A folder was picked again to replace a lost or revoked one. */
    public data class Reconnect(
        val folderId: String,
        val pick: FolderPick,
    ) : LibraryFoldersEvent

    public data class Rescan(
        val folderId: String,
    ) : LibraryFoldersEvent

    public data object RescanAll : LibraryFoldersEvent

    public data class SetAutoScan(
        val folderId: String,
        val on: Boolean,
    ) : LibraryFoldersEvent

    /** Stops watching. The reader's own files are never touched; the imported titles are deleted with it when [deleteCopies]. */
    public data class Remove(
        val folderId: String,
        val deleteCopies: Boolean,
    ) : LibraryFoldersEvent

    /** Deletes the chapters whose file is gone from the folder, and their copies. */
    public data class RemoveMissing(
        val folderId: String,
    ) : LibraryFoldersEvent

    /** Brings back the titles the reader deleted by hand, by scanning again. */
    public data class RestoreIgnored(
        val folderId: String,
    ) : LibraryFoldersEvent

    public data class MessageShown(
        val id: Long,
    ) : LibraryFoldersEvent
}
