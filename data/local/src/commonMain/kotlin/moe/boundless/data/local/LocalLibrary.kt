package moe.boundless.data.local

import kotlinx.coroutines.flow.Flow

/** The titles and chapters the reader imported, as the database keeps them. The files are [LocalFiles]'. */
public interface LocalLibrary {
    /** Every title, newest first, re-emitted on every change. */
    public fun observeSeries(): Flow<List<ImportedSeries>>

    public suspend fun series(id: String): ImportedSeries?

    public suspend fun allSeries(): List<ImportedSeries>

    /** The chapters of a title in reading order. */
    public suspend fun chapters(seriesId: String): List<ImportedChapter>

    public suspend fun chapter(
        seriesId: String,
        chapterId: String,
    ): ImportedChapter?

    /** The highest chapter number of a title, or 0 when it has none. */
    public suspend fun maxNumber(seriesId: String): Double

    /** How many chapters each title has (a title with none is not in the map), re-emitted on every change. */
    public fun observeChapterCounts(): Flow<Map<String, Int>>

    /** The chapter counts as they are now. */
    public suspend fun chapterCounts(): Map<String, Int>

    /** Whether any title was imported: the sources list shows Local Files only then. */
    public fun observeHasTitles(): Flow<Boolean>

    /** The bytes every imported chapter takes. */
    public suspend fun totalBytes(): Long

    public suspend fun addSeries(series: ImportedSeries)

    public suspend fun addChapter(chapter: ImportedChapter)

    public suspend fun updateDetails(
        id: String,
        title: String,
        author: String?,
        summary: String?,
    )

    public suspend fun updateCover(
        id: String,
        coverFile: String?,
        checkVersion: Int?,
    )

    public suspend fun renameChapter(
        seriesId: String,
        chapterId: String,
        title: String,
    )

    public suspend fun setPageCount(
        seriesId: String,
        chapterId: String,
        pageCount: Int,
    )

    // ---- titles that come from a watched folder

    /** The titles a watched folder brought. */
    public suspend fun seriesForFolder(folderId: String): List<ImportedSeries>

    /** The chapters a watched folder brought. */
    public suspend fun chaptersForFolder(folderId: String): List<ImportedChapter>

    /** How many titles and chapters each watched folder brought, re-emitted on every change. */
    public fun observeFolderSummaries(): Flow<Map<String, FolderSummary>>

    /** Records that a scan found a chapter's file gone from its folder ([missing]) or back. */
    public suspend fun setSourceMissing(
        seriesId: String,
        chapterId: String,
        missing: Boolean,
    )

    /** A chapter whose file moved inside its folder: matched by [sourceKey] from now on, and no longer missing. */
    public suspend fun moveChapterSource(
        seriesId: String,
        chapterId: String,
        sourceKey: String,
        fingerprint: String,
        fileName: String?,
    )

    /** A chapter whose file changed and was imported again: its description is replaced, its id and number are kept. */
    public suspend fun replaceChapter(chapter: ImportedChapter)

    /** Ties a title to the watched folder and the folder inside it that it came from. */
    public suspend fun setSeriesFolder(
        seriesId: String,
        folderId: String,
        dirKey: String,
    )

    /** Lets go of a removed folder's titles and chapters without deleting them. */
    public suspend fun detachFolder(folderId: String)

    /** Takes back the titles an earlier life of the folder left behind: the same folder added again keeps its title ids. */
    public suspend fun adoptFolderOrphans(folderId: String)

    /** Removes the title and its chapters. The files are the caller's to remove. */
    public suspend fun removeSeries(id: String)

    public suspend fun removeChapter(
        seriesId: String,
        chapterId: String,
    )
}

/** What one watched folder brought. */
public data class FolderSummary(
    val titles: Int,
    val chapters: Int,
    /** Chapters whose file is gone from the folder. */
    val missing: Int,
)
