package moe.boundless.feature.settings.local

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef

/** A file the platform copied for the import: the name to show and where the copy is. The importer deletes the copy when it is done. */
public data class PickedPath(
    val name: String,
    val path: String,
)

/** One imported title as the list shows it. */
public data class LocalTitleRow(
    val id: String,
    val title: String,
    val author: String?,
    val isNovel: Boolean,
    val chapterCount: Int,
    /** The `file://` address of the cover, or null when the title has none. */
    val coverUrl: String?,
)

/** Where an import is. */
public sealed interface ImportPhase {
    public data object Idle : ImportPhase

    /** Files were picked and the reader is choosing where they go. */
    public data class Choosing(
        val fileNames: List<String>,
        /** A title for the files, to start from. */
        val suggestedTitle: String,
        /** The titles the files could be added to: the ones of the same medium. Empty when the files are of both. */
        val existing: List<LocalTitleRow>,
        /** True when the names are the chapters of one picked folder, not files the reader picked one by one. */
        val isFolder: Boolean = false,
        /**
         * Two or more books (EPUB, MOBI) were picked: each becomes a title of its own, named by the book, so there is no name to type.
         * Adding the files to a title the reader has still puts them all in it.
         */
        val separateBooks: Boolean = false,
    ) : ImportPhase

    public data class Running(
        val done: Int,
        val total: Int,
    ) : ImportPhase

    /** The import is over: how many went in and what was left out. */
    public data class Finished(
        /** The one title the files went into, or null when nothing went in or books picked together became several titles. */
        val seriesId: String?,
        val imported: Int,
        val skipped: List<SkippedRow>,
        /** The sentence to show when nothing could be imported. */
        val failure: String?,
        /** How many titles the files made or joined. */
        val titles: Int = if (seriesId != null) 1 else 0,
    ) : ImportPhase
}

/** A file the import left out. */
public data class SkippedRow(
    val name: String,
    val reason: String,
)

/** Everything the Local Files page shows. */
public data class LocalFilesUiState(
    val isLoaded: Boolean = false,
    val titles: List<LocalTitleRow> = emptyList(),
    /** What the imported chapters take on this device, in bytes. */
    val totalBytes: Long = 0,
    val phase: ImportPhase = ImportPhase.Idle,
    val deleting: LocalTitleRow? = null,
    val renaming: LocalTitleRow? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<SeriesRef>? = null,
)

/** What the reader can do on the Local Files page. */
public sealed interface LocalFilesEvent {
    /** The platform copied the files the reader picked. */
    public data class FilesPicked(
        val files: List<PickedPath>,
    ) : LocalFilesEvent

    /**
     * The platform made a folder the importer can read: [path] is where it is, and [temporary] says the importer may delete it when
     * it is done (a copy made for this import) or must leave it (the reader's own folder).
     */
    public data class FolderPicked(
        val name: String,
        val path: String,
        val temporary: Boolean = true,
    ) : LocalFilesEvent

    /** Imports the picked files as a new title named [title]. */
    public data class ImportAsNew(
        val title: String,
    ) : LocalFilesEvent

    /** Imports the picked files into the title [seriesId]. */
    public data class ImportInto(
        val seriesId: String,
    ) : LocalFilesEvent

    /** Drops the picked files without importing them. */
    public data object DismissChoice : LocalFilesEvent

    /** Closes the result of an import. */
    public data object DismissResult : LocalFilesEvent

    /** Opens the title. */
    public data class Open(
        val seriesId: String,
    ) : LocalFilesEvent

    public data class AskDelete(
        val seriesId: String,
    ) : LocalFilesEvent

    public data object ConfirmDelete : LocalFilesEvent

    public data object DismissDelete : LocalFilesEvent

    public data class AskRename(
        val seriesId: String,
    ) : LocalFilesEvent

    public data class Rename(
        val title: String,
    ) : LocalFilesEvent

    public data object DismissRename : LocalFilesEvent

    public data class MessageShown(
        val id: Long,
    ) : LocalFilesEvent

    public data class NavHandled(
        val id: Long,
    ) : LocalFilesEvent
}
