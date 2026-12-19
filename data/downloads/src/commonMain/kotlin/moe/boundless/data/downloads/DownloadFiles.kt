package moe.boundless.data.downloads

import moe.boundless.core.model.ChapterRef
import okio.Path

/** What the orphan sweep did. */
public data class OrphanSweep(
    val folders: Int,
    val bytesFreed: Long,
)

/**
 * The files of saved chapters, below one downloads folder: `source/title/chapter/0.img`, each segment made safe by
 * `DownloadPaths`. A page is written to `<n>.img.part` and renamed once whole, so a page that exists without the suffix is
 * complete and a retry only fetches what is missing. Blocking: call it on the io dispatcher.
 */
public interface DownloadFiles {
    /** The downloads folder. */
    public val root: Path

    /** The folder of [chapter]. */
    public fun chapterDir(chapter: ChapterRef): Path

    /** The final file of page [index] of [chapter]. */
    public fun pageFile(
        chapter: ChapterRef,
        index: Int,
    ): Path

    /** The temporary file page [index] is written to before it is renamed to [pageFile]. */
    public fun partFile(
        chapter: ChapterRef,
        index: Int,
    ): Path

    /** Creates the folder of [chapter] and returns it. */
    public fun prepare(chapter: ChapterRef): Path

    /** The indices below [total] that have no non empty page file yet. */
    public fun missingPages(
        chapter: ChapterRef,
        total: Int,
    ): List<Int>

    /** The bytes of the part file of page [index], for a page that has to be put back in order before it is kept. */
    public fun readPart(
        chapter: ChapterRef,
        index: Int,
    ): ByteArray

    /** Replaces the part file of page [index] with [bytes]. */
    public fun writePart(
        chapter: ChapterRef,
        index: Int,
        bytes: ByteArray,
    )

    /** Renames the part file of page [index] to its final name. */
    public fun commit(
        chapter: ChapterRef,
        index: Int,
    )

    /** The bytes of the finished page files of [chapter], part files left out. */
    public fun byteSize(chapter: ChapterRef): Long

    /** The paths of pages 0 until [pageCount] in order, or null when any is missing or empty. */
    public fun pagePaths(
        chapter: ChapterRef,
        pageCount: Int,
    ): List<Path>?

    /** Saves the [text] of a novel chapter: written to a part file and renamed once whole, so a half written chapter is never read. */
    public fun writeText(
        chapter: ChapterRef,
        text: String,
    )

    /** The saved text of a novel chapter, or null when there is none or it is empty. */
    public fun readText(chapter: ChapterRef): String?

    /** Deletes the folder of [chapter]. A folder that is not there is fine. */
    public fun deleteChapter(chapter: ChapterRef)

    /** Deletes the whole downloads folder. */
    public fun deleteAll()

    /**
     * Deletes every chapter folder whose relative path is not in [keep] (a set of `DownloadPaths.relativeFolder` values),
     * and any empty title or source folder left behind.
     */
    public fun sweepOrphans(keep: Set<String>): OrphanSweep
}
